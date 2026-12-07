package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Draws Lightning Aspect chains as small versions of the vanilla lightning bolt: jagged, layered, additive glowing
 * quads that flicker into a new shape every couple of ticks before fading out. Each struck target puffs a little
 * black smoke.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class LightningAspectClient {
    private static final int LIFETIME_TICKS = 8;
    private static final int FADE_TICKS = 3;
    /** The bolt reshapes this often, like vanilla lightning's flashes. */
    private static final int FLICKER_TICKS = 2;
    /** Vanilla lightning's colour. */
    private static final float RED = 0.45F, GREEN = 0.45F, BLUE = 0.5F, ALPHA = 0.3F;
    private static final int LAYERS = 4;
    private static final float BASE_HALF_WIDTH = 0.012F;
    private static final float LAYER_HALF_WIDTH = 0.018F;
    /** Kinks per block of bolt, and how far each can stray sideways. */
    private static final float KINKS_PER_BLOCK = 3.0F;
    private static final float MAX_JAG = 0.22F;
    private static final float FORK_CHANCE = 0.35F;

    /** Arcs drawn around each target the lightning ends on, and how far out from its body they curve. */
    private static final int ARCS_PER_TARGET = 3;
    private static final float ARC_GAP = 0.15F;
    private static final int ARC_POINTS = 5;

    private record Strike(ClientLevel level, List<Vec3> segments, List<Vec3> arcs, long startTime, long seed) {}

    private static final List<Strike> strikes = new ArrayList<>();

    private LightningAspectClient() {}

    static void start(LightningAspectPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        strikes.add(new Strike(level, payload.segments(), payload.arcs(), level.getGameTime(),
                level.random.nextLong()));

        RandomSource random = level.random;
        for (Vec3 target : payload.targets()) {
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.SMOKE,
                        target.x + (random.nextDouble() - 0.5) * 0.5,
                        target.y + (random.nextDouble() - 0.5) * 0.5,
                        target.z + (random.nextDouble() - 0.5) * 0.5,
                        (random.nextDouble() - 0.5) * 0.04, 0.03 + random.nextDouble() * 0.03,
                        (random.nextDouble() - 0.5) * 0.04);
            }
            level.addParticle(ParticleTypes.LARGE_SMOKE, target.x, target.y, target.z, 0.0, 0.04, 0.0);
        }
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || strikes.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack poseStack = event.getPoseStack();

        boolean drew = false;
        Iterator<Strike> iterator = strikes.iterator();
        while (iterator.hasNext()) {
            Strike strike = iterator.next();
            if (level == null || strike.level() != level) {
                iterator.remove();
                continue;
            }
            long elapsed = level.getGameTime() - strike.startTime();
            float age = elapsed + partialTick;
            if (elapsed < 0 || age >= LIFETIME_TICKS) {
                iterator.remove();
                continue;
            }

            float fade = Mth.clamp((LIFETIME_TICKS - age) / FADE_TICKS, 0.0F, 1.0F);
            RandomSource random = RandomSource.create(strike.seed() + elapsed / FLICKER_TICKS);
            poseStack.pushPose();
            poseStack.translate(-camera.x, -camera.y, -camera.z);
            Matrix4f pose = poseStack.last().pose();
            VertexConsumer consumer = buffers.getBuffer(RenderType.lightning());
            List<Vec3> segments = strike.segments();
            for (int i = 0; i + 1 < segments.size(); i += 2) {
                drawBolt(consumer, pose, random, segments.get(i), segments.get(i + 1), fade, true);
            }
            List<Vec3> arcs = strike.arcs();
            for (int i = 0; i + 1 < arcs.size(); i += 2) {
                drawArcs(consumer, pose, random, arcs.get(i), arcs.get(i + 1), fade);
            }
            poseStack.popPose();
            drew = true;
        }
        if (drew) buffers.endBatch(RenderType.lightning());
    }

    private static void drawBolt(VertexConsumer consumer, Matrix4f pose, RandomSource random,
                                 Vec3 from, Vec3 to, float fade, boolean mayFork) {
        Vec3 direction = to.subtract(from);
        double length = direction.length();
        if (length < 1.0E-4) return;
        Vec3 axis = direction.scale(1.0 / length);
        Vec3 side = axis.cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0E-6) side = axis.cross(new Vec3(1.0, 0.0, 0.0));
        side = side.normalize();
        Vec3 up = axis.cross(side).normalize();

        int kinks = Math.max(2, Mth.ceil(length * KINKS_PER_BLOCK));
        float jag = (float) Math.min(MAX_JAG, length * 0.12);
        Vec3[] points = new Vec3[kinks + 1];
        points[0] = from;
        points[kinks] = to;
        for (int k = 1; k < kinks; k++) {
            points[k] = from.add(direction.scale((double) k / kinks))
                    .add(side.scale((random.nextFloat() * 2.0F - 1.0F) * jag))
                    .add(up.scale((random.nextFloat() * 2.0F - 1.0F) * jag));
        }

        for (int layer = 0; layer < LAYERS; layer++) {
            float halfWidth = BASE_HALF_WIDTH + LAYER_HALF_WIDTH * layer;
            for (int k = 0; k < kinks; k++) {
                drawPrism(consumer, pose, points[k], points[k + 1], side, up, halfWidth, ALPHA * fade);
            }
        }

        // A short stray fork off one of the kinks, like the side branches of a real bolt
        if (mayFork && kinks > 2 && random.nextFloat() < FORK_CHANCE) {
            Vec3 start = points[1 + random.nextInt(kinks - 1)];
            Vec3 forkEnd = start.add(axis.scale(length * 0.2))
                    .add(side.scale((random.nextFloat() * 2.0F - 1.0F) * 0.5))
                    .add(up.scale((random.nextFloat() * 2.0F - 1.0F) * 0.5));
            drawBolt(consumer, pose, random, start, forkEnd, fade * 0.7F, false);
        }
    }

    /**
     * Crackling arcs that curl around a target's body: each sweeps part of the way round at a slant, just
     * outside its hitbox, and takes a new path whenever the bolt flickers.
     */
    private static void drawArcs(VertexConsumer consumer, Matrix4f pose, RandomSource random,
                                 Vec3 center, Vec3 halfSize, float fade) {
        double radius = halfSize.x + ARC_GAP;
        double halfHeight = halfSize.y + ARC_GAP * 0.5;
        for (int a = 0; a < ARCS_PER_TARGET; a++) {
            double startAngle = random.nextDouble() * Mth.TWO_PI;
            double sweep = (Math.PI / 3.0 + random.nextDouble() * Math.PI / 2.0) * (random.nextBoolean() ? 1 : -1);
            double startY = (random.nextDouble() * 2.0 - 1.0) * halfHeight;
            double endY = (random.nextDouble() * 2.0 - 1.0) * halfHeight;
            Vec3 previous = null;
            for (int p = 0; p <= ARC_POINTS; p++) {
                double t = (double) p / ARC_POINTS;
                double angle = startAngle + sweep * t;
                double r = radius * (1.0 + (random.nextDouble() - 0.5) * 0.3);
                Vec3 point = center.add(Math.cos(angle) * r, Mth.lerp(t, startY, endY), Math.sin(angle) * r);
                if (previous != null) drawBolt(consumer, pose, random, previous, point, fade, false);
                previous = point;
            }
        }
    }

    /** A square tube around one straight piece of the bolt, wound both ways so it shows from any side. */
    private static void drawPrism(VertexConsumer consumer, Matrix4f pose, Vec3 from, Vec3 to,
                                  Vec3 side, Vec3 up, float halfWidth, float alpha) {
        float[][] corners = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int c = 0; c < 4; c++) {
            float[] a = corners[c];
            float[] b = corners[(c + 1) % 4];
            Vec3 a0 = offset(from, side, up, a, halfWidth);
            Vec3 b0 = offset(from, side, up, b, halfWidth);
            Vec3 b1 = offset(to, side, up, b, halfWidth);
            Vec3 a1 = offset(to, side, up, a, halfWidth);
            quad(consumer, pose, a0, b0, b1, a1, alpha);
            quad(consumer, pose, a1, b1, b0, a0, alpha);
        }
    }

    private static Vec3 offset(Vec3 point, Vec3 side, Vec3 up, float[] corner, float halfWidth) {
        return point.add(side.scale(corner[0] * halfWidth)).add(up.scale(corner[1] * halfWidth));
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float alpha) {
        vertex(consumer, pose, a, alpha);
        vertex(consumer, pose, b, alpha);
        vertex(consumer, pose, c, alpha);
        vertex(consumer, pose, d, alpha);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose, Vec3 point, float alpha) {
        consumer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(RED, GREEN, BLUE, alpha);
    }
}
