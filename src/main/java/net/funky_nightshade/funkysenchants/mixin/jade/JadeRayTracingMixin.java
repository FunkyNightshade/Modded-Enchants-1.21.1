package net.funky_nightshade.funkysenchants.mixin.jade;

import net.funky_nightshade.funkysenchants.AllayClickClient;
import net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity;
import net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Jade (optional; this config only applies when it's installed): looking at a mod infuser's floating allay or vex
 * counts as looking at the infuser, and looking at a tainted transmuter's skull, wherever it's flown off to, counts as
 * looking at the transmuter, so their tooltips show. Neither is a real entity, so Jade's own ray trace passes straight
 * through them, and with nothing behind them finds no target at all.
 */
@Pseudo
@Mixin(targets = "snownee.jade.overlay.RayTracing", remap = false)
public abstract class JadeRayTracingMixin {
    @Shadow
    private HitResult target;

    @Inject(method = "fire", at = @At("TAIL"), require = 0)
    private void funkysenchants$targetInfuserCreature(CallbackInfo callback) {
        BlockPos pos = AllayClickClient.aimedInfuser();
        if (pos != null) {
            Vec3 at = Vec3.atLowerCornerOf(pos).add(ModInfuserEntity.home());
            target = new BlockHitResult(at, Direction.UP, pos, false);
            return;
        }
        TaintedTransmuterEntity transmuter = funkysenchants$aimedTransmuterSkull();
        if (transmuter != null) {
            target = new BlockHitResult(transmuter.headCenter(), Direction.UP, transmuter.getBlockPos(), false);
        }
    }

    /**
     * The tainted transmuter whose skull the player is aiming at, nearer than whatever block or entity they'd
     * otherwise be looking at, or null.
     */
    @Unique
    @Nullable
    private static TaintedTransmuterEntity funkysenchants$aimedTransmuterSkull() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) return null;
        double reach = player.blockInteractionRange();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(reach));
        double nearest = minecraft.hitResult != null && minecraft.hitResult.getType() != HitResult.Type.MISS
                ? minecraft.hitResult.getLocation().distanceToSqr(eye) : reach * reach;

        TaintedTransmuterEntity found = null;
        // The skull flies off its cage to fetch things, so every transmuter in the chunks that far around is checked
        double range = reach + TaintedTransmuterEntity.FETCH_RANGE + 2.0;
        int minChunkX = SectionPos.blockToSectionCoord(eye.x - range);
        int maxChunkX = SectionPos.blockToSectionCoord(eye.x + range);
        int minChunkZ = SectionPos.blockToSectionCoord(eye.z - range);
        int maxChunkZ = SectionPos.blockToSectionCoord(eye.z + range);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof TaintedTransmuterEntity transmuter)) continue;
                    Vec3 head = transmuter.headCenter();
                    AABB box = new AABB(head, head).inflate(TaintedTransmuterEntity.HEAD_HALF_SIZE);
                    Optional<Vec3> hit = box.contains(eye) ? Optional.of(eye) : box.clip(eye, end);
                    if (hit.isEmpty()) continue;
                    double distance = hit.get().distanceToSqr(eye);
                    if (distance < nearest) {
                        nearest = distance;
                        found = transmuter;
                    }
                }
            }
        }
        return found;
    }
}
