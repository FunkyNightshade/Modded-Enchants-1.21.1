package net.funky_nightshade.moddedenchants;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Natural spawning only reaches the merchant in the dark (see the biome modifier). Daylight spawns
 * run on their own timer, because the natural spawner's attempts in daylight would be far too
 * frequent for a merchant that passes its light check.
 */
public final class SkeletonMerchantSpawner {
    private static final int CHECK_INTERVAL_TICKS = 1200;
    private static final float SPAWN_CHANCE = 0.05F;
    // Inside 32 blocks, the merchant can't randomly despawn before the player reaches it
    private static final int MIN_DISTANCE = 24;
    private static final int MAX_DISTANCE = 32;

    SkeletonMerchantSpawner() {}

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || level.getGameTime() % CHECK_INTERVAL_TICKS != 0 || !level.isDay()
                || level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;

        for (Player player : level.players()) {
            if (!player.isSpectator() && level.random.nextFloat() < SPAWN_CHANCE) {
                trySpawnNear(level, player);
            }
        }
    }

    static boolean trySpawnNear(ServerLevel level, Player player) {
        float angle = level.random.nextFloat() * Mth.TWO_PI;
        int distance = Mth.randomBetweenInclusive(level.random, MIN_DISTANCE, MAX_DISTANCE);
        BlockPos column = BlockPos.containing(
                player.getX() + Mth.cos(angle) * distance, 0, player.getZ() + Mth.sin(angle) * distance);
        if (!level.hasChunkAt(column)) return false;

        BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        EntityType<SkeletonMerchant> type = ModdedEnchants.SKELETON_MERCHANT.get();
        if (!level.canSeeSky(pos) || !SpawnPlacements.isSpawnPositionOk(type, level, pos)
                || !level.noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) {
            return false;
        }
        return type.spawn(level, pos, MobSpawnType.NATURAL) != null;
    }
}
