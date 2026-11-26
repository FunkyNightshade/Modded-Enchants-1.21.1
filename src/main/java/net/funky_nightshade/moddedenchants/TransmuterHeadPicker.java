package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Lets the player aim at a Tainted Transmuter's floating skull as if it were the block: the crosshair over the head
 * targets the transmuter, so right-clicking the skull gives it lapis, potions, sugar, mods or a name tag just as
 * right-clicking the cage does, and its name shows. Run after the game picks what the crosshair is on (see
 * GameRendererMixin).
 */
public final class TransmuterHeadPicker {
    // Half the width of the skull in its netherite helmet: an 8 pixel head with the helmet a pixel out on every side
    private static final double HEAD_HALF_SIZE = 5.0 / 16.0;
    // How far the head can be from its block: it flies off to fetch items up to FETCH_RANGE away
    private static final double SEARCH_MARGIN = TaintedTransmuterEntity.FETCH_RANGE + 1.0;

    private TransmuterHeadPicker() {
    }

    public static void pick(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        Entity camera = minecraft.getCameraEntity();
        if (camera == null || minecraft.level == null || minecraft.player == null) return;

        double reach = minecraft.player.blockInteractionRange();
        Vec3 eye = camera.getEyePosition(partialTick);
        Vec3 end = eye.add(camera.getViewVector(partialTick).scale(reach));
        // Only a head nearer than whatever the crosshair is already on can take its place
        HitResult current = minecraft.hitResult;
        double best = current != null && current.getType() != HitResult.Type.MISS
                ? current.getLocation().distanceToSqr(eye) : reach * reach;

        TaintedTransmuterEntity found = null;
        Vec3 foundHit = null;
        double search = reach + SEARCH_MARGIN;
        int minX = SectionPos.blockToSectionCoord(eye.x - search), maxX = SectionPos.blockToSectionCoord(eye.x + search);
        int minZ = SectionPos.blockToSectionCoord(eye.z - search), maxZ = SectionPos.blockToSectionCoord(eye.z + search);
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                LevelChunk chunk = minecraft.level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof TaintedTransmuterEntity transmuter)) continue;
                    if (blockEntity.getBlockPos().distToCenterSqr(eye) > search * search) continue;
                    Vec3 head = Vec3.atLowerCornerOf(transmuter.getBlockPos())
                            .add(RemnantHeadRenderer.headPosition(transmuter, partialTick));
                    Optional<Vec3> hit = new AABB(head, head).inflate(HEAD_HALF_SIZE).clip(eye, end);
                    if (hit.isEmpty()) continue;
                    double distance = hit.get().distanceToSqr(eye);
                    if (distance < best) {
                        best = distance;
                        found = transmuter;
                        foundHit = hit.get();
                    }
                }
            }
        }
        if (found == null) return;

        // The server only accepts a click on a block at a spot inside that block, so the head's hit is pulled in
        // to it (it may have floated out to fetch something)
        BlockPos pos = found.getBlockPos();
        Vec3 location = new Vec3(Mth.clamp(foundHit.x, pos.getX(), pos.getX() + 1.0),
                Mth.clamp(foundHit.y, pos.getY(), pos.getY() + 1.0),
                Mth.clamp(foundHit.z, pos.getZ(), pos.getZ() + 1.0));
        Direction face = Direction.getNearest(eye.x - foundHit.x, eye.y - foundHit.y, eye.z - foundHit.z);
        minecraft.hitResult = new BlockHitResult(location, face, pos, false);
        minecraft.crosshairPickEntity = null;
    }
}
