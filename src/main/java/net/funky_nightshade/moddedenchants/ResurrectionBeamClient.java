package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A gold beacon beam that bursts up from a resurrected player, widening while it spins faster and faster,
 * then narrows away, as if they were beamed back into existence.
 */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class ResurrectionBeamClient {
    private static final int COLOR = 0xFFFFE27A;
    private static final int GROW_TICKS = 6;
    private static final int HOLD_TICKS = 3;
    private static final int SHRINK_TICKS = 6;
    private static final int TOTAL_TICKS = GROW_TICKS + HOLD_TICKS + SHRINK_TICKS;
    private static final float MAX_BEAM_RADIUS = 0.55F;
    private static final float MAX_GLOW_RADIUS = 0.8F;
    /** Extra spin in degrees is SPIN_ACCELERATION * age², so it keeps speeding up. */
    private static final float SPIN_ACCELERATION = 2.0F;
    /** The beam starts a little under the player's feet so it rises out of the ground. */
    private static final double BELOW_FEET = 0.5;
    private record Beam(ClientLevel level, double x, double y, double z, long startTime) {}

    private static final List<Beam> beams = new ArrayList<>();

    private ResurrectionBeamClient() {}

    /** {@code y} is the player's feet, as sent in {@link ResurrectionPayload}. */
    static void start(ClientLevel level, double x, double y, double z) {
        beams.add(new Beam(level, x, y - BELOW_FEET, z, level.getGameTime()));
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || beams.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack poseStack = event.getPoseStack();

        Iterator<Beam> iterator = beams.iterator();
        while (iterator.hasNext()) {
            Beam beam = iterator.next();
            if (level == null || beam.level() != level) {
                iterator.remove();
                continue;
            }
            long elapsed = level.getGameTime() - beam.startTime();
            float age = elapsed + partialTick;
            if (elapsed < 0 || age >= TOTAL_TICKS) {
                iterator.remove();
                continue;
            }

            float size = size(age);
            if (size <= 0.0F) continue;
            poseStack.pushPose();
            poseStack.translate(beam.x() - camera.x, beam.y() - camera.y, beam.z() - camera.z);
            poseStack.mulPose(Axis.YP.rotationDegrees(SPIN_ACCELERATION * age * age));
            // The vanilla renderer centres the beam on a block, so undo its half-block offset
            poseStack.translate(-0.5, 0.0, -0.5);
            BeaconRenderer.renderBeaconBeam(poseStack, buffers, BeaconRenderer.BEAM_LOCATION, partialTick, 1.0F,
                    level.getGameTime(), 0, BeaconRenderer.MAX_RENDER_Y, COLOR,
                    MAX_BEAM_RADIUS * size, MAX_GLOW_RADIUS * size);
            poseStack.popPose();
        }
        buffers.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, false));
        buffers.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, true));
    }

    /** 0..1 width: eases out while growing, holds, then eases in as it narrows away. */
    private static float size(float age) {
        if (age < GROW_TICKS) {
            float t = age / GROW_TICKS;
            return 1.0F - (1.0F - t) * (1.0F - t);
        }
        float shrinkAge = age - GROW_TICKS - HOLD_TICKS;
        if (shrinkAge <= 0.0F) return 1.0F;
        float t = Mth.clamp(shrinkAge / SHRINK_TICKS, 0.0F, 1.0F);
        return 1.0F - t * t;
    }
}
