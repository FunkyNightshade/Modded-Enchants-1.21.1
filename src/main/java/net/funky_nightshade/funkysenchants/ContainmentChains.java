package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Containment's chains (client only): from the middle of a box, a chain shoots out to the creature it's catching over
 * {@link Containment#CHAIN_TICKS} ticks, then stays hooked on it as it's reeled in, until the box says they're drawn back.
 * Drawn as vanilla's chain block is, two crossed strips of its texture, one link pattern per block of length.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class ContainmentChains {
    private static final ResourceLocation CHAIN = ResourceLocation.withDefaultNamespace("textures/block/chain.png");
    /** Half the chain's width (vanilla's chain strips are 3 pixels wide). */
    private static final float HALF_WIDTH = 1.5F / 16.0F;
    private static final Set<ShulkerBoxBlockEntity> BOXES = Collections.newSetFromMap(new WeakHashMap<>());

    private ContainmentChains() {}

    /** The server says a box's chains set out for this creature, or are drawn back (-1). */
    static void onChain(BlockPos pos, int entityId) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof ShulkerBoxBlockEntity box) {
            box.triggerEvent(Containment.CHAIN_EVENT, entityId);
        }
    }

    /** A box whose chains just set out: drawn until they're drawn back. */
    public static void track(ShulkerBoxBlockEntity box) {
        BOXES.add(box);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || BOXES.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            BOXES.clear();
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poses = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(CHAIN));
        boolean drew = false;
        for (var it = BOXES.iterator(); it.hasNext(); ) {
            ShulkerBoxBlockEntity box = it.next();
            ShulkerBoxBehaviour.Lid lid = (ShulkerBoxBehaviour.Lid) box;
            if (box.isRemoved() || box.getLevel() != minecraft.level || lid.funkysenchants$chainTarget() < 0) {
                it.remove();
                continue;
            }
            Entity target = minecraft.level.getEntity(lid.funkysenchants$chainTarget());
            if (target == null || !(box.getBlockState().getBlock() instanceof ShulkerBoxBlock)) continue;
            // From the middle of the open box to the middle of the creature, following it as it's reeled in
            Vec3 from = Vec3.atCenterOf(box.getBlockPos());
            Vec3 to = target.getPosition(partialTick).add(0, target.getBbHeight() / 2, 0);
            double reach = Math.min(1.0, (minecraft.level.getGameTime() - lid.funkysenchants$chainStart() + partialTick)
                    / Containment.CHAIN_TICKS);
            if (reach <= 0) continue;
            Vec3 end = from.lerp(to, reach);
            int light = LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(from.lerp(end, 0.5)));
            poses.pushPose();
            poses.translate(-camera.x, -camera.y, -camera.z);
            drawChain(poses.last(), consumer, from, end, light);
            poses.popPose();
            drew = true;
        }
        if (drew) buffers.endBatch(RenderType.entityCutoutNoCull(CHAIN));
    }

    /** Two crossed strips along the chain, cut into block-long pieces so each shows the whole link pattern once. */
    private static void drawChain(PoseStack.Pose pose, VertexConsumer consumer, Vec3 from, Vec3 to, int light) {
        Vec3 along = to.subtract(from);
        double length = along.length();
        if (length < 1.0E-3) return;
        Vec3 direction = along.scale(1.0 / length);
        // Two sides at right angles to the chain, and to each other
        Vec3 helper = Math.abs(direction.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = direction.cross(helper).normalize().scale(HALF_WIDTH);
        Vec3 otherSide = direction.cross(side).normalize().scale(HALF_WIDTH);
        for (double start = 0; start < length; start += 1.0) {
            double piece = Math.min(1.0, length - start);
            Vec3 a = from.add(direction.scale(start));
            Vec3 b = from.add(direction.scale(start + piece));
            float v = (float) piece;
            strip(pose, consumer, a, b, side, 0.0F, 3.0F / 16.0F, v, light);
            strip(pose, consumer, a, b, otherSide, 3.0F / 16.0F, 6.0F / 16.0F, v, light);
        }
    }

    private static void strip(PoseStack.Pose pose, VertexConsumer consumer, Vec3 a, Vec3 b, Vec3 side,
                              float u0, float u1, float v, int light) {
        Vector3f normal = side.cross(b.subtract(a)).toVector3f().normalize();
        vertex(pose, consumer, a.subtract(side), u0, 0.0F, light, normal);
        vertex(pose, consumer, a.add(side), u1, 0.0F, light, normal);
        vertex(pose, consumer, b.add(side), u1, v, light, normal);
        vertex(pose, consumer, b.subtract(side), u0, v, light, normal);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer, Vec3 at, float u, float v, int light, Vector3f normal) {
        consumer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, normal.x, normal.y, normal.z);
    }
}
