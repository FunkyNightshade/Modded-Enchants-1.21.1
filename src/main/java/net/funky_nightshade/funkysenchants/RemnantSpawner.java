package net.funky_nightshade.funkysenchants;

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
 * Natural spawning only reaches the remnant in the dark (see the biome modifier), and only as often as the config
 * lets it (see {@link #checkNightSpawn}). Daylight spawns
 * run on their own timer, because the natural spawner's attempts in daylight would be far too
 * frequent for a remnant that passes its light check.
 */
public final class RemnantSpawner {
    // Inside 32 blocks, the remnant can't randomly despawn before the player reaches it
    private static final int MIN_DISTANCE = 24;
    private static final int MAX_DISTANCE = 32;

    RemnantSpawner() {}

    /** The normal monster spawner's rules, plus the config's night switch and chance for natural spawns. */
    static boolean checkNightSpawn(EntityType<? extends net.minecraft.world.entity.monster.Monster> type,
                                   net.minecraft.world.level.ServerLevelAccessor level, MobSpawnType spawnType,
                                   BlockPos pos, net.minecraft.util.RandomSource random) {
        if ((spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION)
                && random.nextFloat() >= FunkysConfig.REMNANT_NIGHT_SPAWN_CHANCE.get()) return false;
        return net.minecraft.world.entity.monster.Monster.checkMonsterSpawnRules(type, level, spawnType, pos, random);
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || level.getGameTime() % Math.max(1, FunkysConfig.REMNANT_DAY_SPAWN_INTERVAL.get()) != 0 || !level.isDay()
                || level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;

        for (Player player : level.players()) {
            if (!player.isSpectator() && level.random.nextFloat() < FunkysConfig.REMNANT_DAY_SPAWN_CHANCE.get()) {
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
        EntityType<Remnant> type = FunkysEnchants.REMNANT.get();
        if (!level.canSeeSky(pos) || !SpawnPlacements.isSpawnPositionOk(type, level, pos)
                || !level.noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) {
            return false;
        }
        return type.spawn(level, pos, MobSpawnType.NATURAL) != null;
    }
}
