package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Draws the chains of an Imprisoning Aspect hit, staked into the ground around the target and pulled taut to its
 * body, using the vanilla chain texture. Also holds the local player's camera inside the look cone while they're
 * the one chained (called from MouseHandlerMixin, right after the mouse turns them).
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class ImprisonmentClient {
    private static final ResourceLocation CHAIN_TEXTURE = ResourceLocation.withDefaultNamespace("textures/block/chain.png");
    private static final RenderType RENDER_TYPE = RenderType.entityCutoutNoCull(CHAIN_TEXTURE);
    /** The chain block's two crossed strips: 3 pixels wide each, side by side in the texture. */
    private static final float HALF_WIDTH = 1.5F / 16.0F;
    private static final float STRIP_U = 3.0F / 16.0F;
    /** How far out from the target's side the stakes go, plus up to {@link #STAKE_SPREAD} more. */
    private static final double STAKE_DISTANCE = 0.9;
    private static final double STAKE_SPREAD = 0.4;
    private static final int GROUND_SEARCH = 4;

    /** @param stakes where each chain is staked into the ground; @param holds where it grips the body, relative to the feet */
    private record Chained(ClientLevel level, long endTime, Vec3[] stakes, Vec3[] holds) {}

    private static final Map<Integer, Chained> chained = new HashMap<>();
    // The local player's own chains: the look they're held to
    private static float heldYaw, heldPitch;
    private static long localEndTime = -1;
    /** Whether the local player's look is being held (heldYaw and heldPitch set). */
    private static boolean holdingLook;

    private ImprisonmentClient() {}

    static void start(ImprisonmentPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        Entity entity = level.getEntity(payload.entityId());
        float width = entity != null ? entity.getBbWidth() : 0.6F;
        float height = entity != null ? entity.getBbHeight() : 1.8F;

        RandomSource random = RandomSource.create(payload.seed());
        int count = payload.chains();
        Vec3[] stakes = new Vec3[count];
        Vec3[] holds = new Vec3[count];
        double startAngle = random.nextDouble() * Mth.TWO_PI;
        for (int i = 0; i < count; i++) {
            double angle = startAngle + i * Mth.TWO_PI / count + (random.nextDouble() - 0.5) * 0.6;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double reach = width * 0.5 + STAKE_DISTANCE + random.nextDouble() * STAKE_SPREAD;
            double x = payload.x() + cos * reach, z = payload.z() + sin * reach;
            stakes[i] = new Vec3(x, groundY(level, x, payload.y(), z), z);
            holds[i] = new Vec3(cos * width * 0.35, height * (0.3 + random.nextDouble() * 0.3), sin * width * 0.35);
        }
        long endTime = level.getGameTime() + payload.ticks();
        chained.put(payload.entityId(), new Chained(level, endTime, stakes, holds));

        LocalPlayer player = minecraft.player;
        if (player != null && player.getId() == payload.entityId()) {
            heldYaw = player.getYRot();
            heldPitch = player.getXRot();
            localEndTime = endTime;
            holdingLook = true;
        }
    }

    /** The top of the first solid block at or below this height, so stakes sit on the ground even mid-jump. */
    private static double groundY(ClientLevel level, double x, double y, double z) {
        for (int down = 0; down <= GROUND_SEARCH; down++) {
            BlockPos pos = BlockPos.containing(x, y - down - 0.01, z);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) return pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return y;
    }

    /**
     * Pulls the local player's look back inside the cone, if they're chained: by a hit (whose chains start the hold
     * at the look they had then), or by the effect alone (a command, say), which holds the look they had when it
     * first showed up here.
     */
    public static void holdLocalLook() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        boolean chainedNow = player != null && minecraft.level != null && !player.isDeadOrDying()
                && (player.hasEffect(FunkysEnchants.IMPRISONED) || minecraft.level.getGameTime() < localEndTime);
        if (!chainedNow) {
            holdingLook = false;
            return;
        }
        if (!holdingLook) {
            heldYaw = player.getYRot();
            heldPitch = player.getXRot();
            holdingLook = true;
        }
        float[] look = ImprisoningAspectEffect.clampLook(player.getYRot(), player.getXRot(), heldYaw, heldPitch);
        // Shift the previous rotation by the same amount, so the camera doesn't interpolate back out
        player.yRotO += look[0] - player.getYRot();
        player.xRotO += look[1] - player.getXRot();
        player.setYRot(look[0]);
        player.setXRot(look[1]);
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || chained.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack poseStack = event.getPoseStack();

        boolean drew = false;
        Iterator<Map.Entry<Integer, Chained>> iterator = chained.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Chained> entry = iterator.next();
            Chained chain = entry.getValue();
            Entity entity = level == null ? null : level.getEntity(entry.getKey());
            if (level == null || chain.level() != level || level.getGameTime() >= chain.endTime()
                    || !(entity instanceof LivingEntity living) || living.isDeadOrDying() || entity.isRemoved()) {
                // Gone the moment it dies, rather than left hanging off the death animation
                iterator.remove();
                continue;
            }

            Vec3 feet = entity.getPosition(partialTick);
            poseStack.pushPose();
            poseStack.translate(-camera.x, -camera.y, -camera.z);
            VertexConsumer consumer = buffers.getBuffer(RENDER_TYPE);
            for (int i = 0; i < chain.stakes().length; i++) {
                drawChain(consumer, poseStack.last(), level, chain.stakes()[i], feet.add(chain.holds()[i]));
            }
            poseStack.popPose();
            drew = true;
        }
        if (drew) buffers.endBatch(RENDER_TYPE);
    }

    /** A taut chain between two points: the chain block's two crossed strips, one block of texture per block. */
    private static void drawChain(VertexConsumer consumer, PoseStack.Pose pose, ClientLevel level, Vec3 from, Vec3 to) {
        Vec3 direction = to.subtract(from);
        double length = direction.length();
        if (length < 1.0E-3) return;
        Vec3 axis = direction.scale(1.0 / length);
        Vec3 side = axis.cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0E-6) side = new Vec3(1.0, 0.0, 0.0);
        side = side.normalize();
        Vec3 across = axis.cross(side).normalize();
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(from.add(to).scale(0.5)));

        for (double start = 0.0; start < length; start += 1.0) {
            double end = Math.min(start + 1.0, length);
            Vec3 a = from.add(axis.scale(start));
            Vec3 b = from.add(axis.scale(end));
            float v = (float) (end - start);
            strip(consumer, pose, a, b, side, across, 0.0F, v, light);
            strip(consumer, pose, a, b, across, side, STRIP_U, v, light);
        }
    }

    /** One flat strip of chain links, {@code width} wide along {@code widthAxis}, facing {@code normal}. */
    private static void strip(VertexConsumer consumer, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 widthAxis,
                              Vec3 normal, float u, float v, int light) {
        Vec3 offset = widthAxis.scale(HALF_WIDTH);
        vertex(consumer, pose, from.subtract(offset), u, v, light, normal);
        vertex(consumer, pose, from.add(offset), u + STRIP_U, v, light, normal);
        vertex(consumer, pose, to.add(offset), u + STRIP_U, 0.0F, light, normal);
        vertex(consumer, pose, to.subtract(offset), u, 0.0F, light, normal);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Vec3 point, float u, float v, int light,
                               Vec3 normal) {
        consumer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }
}
