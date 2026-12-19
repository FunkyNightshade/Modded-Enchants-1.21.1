package net.funky_nightshade.funkysenchants;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spawns pillagers (and now and then a vindicator) in outpost basements while a player is down there. Vanilla spawning
 * hardly ever reaches them: it picks a random height in the whole column, and the hallways are a thin slice of it, and
 * it never spawns within 24 blocks of a player, which covers most of a basement. This spawner picks spots inside the
 * basement's own pieces. Vanilla's rules for where a pillager may spawn still apply: a solid floor, room to stand,
 * block light 8 or less.
 * <p>
 * The first time a player goes down, the basement is filled to its limit at once (once per basement, saved with the
 * world). After that, a basement below its limit is replenished one illager at a time, each 25 to 35 seconds after it fell below the
 * limit or after the last one spawned, however many players are down there.
 */
final class OutpostBasementSpawner {
    private static final int CHECK_INTERVAL = 20;      // ticks between checks
    // Ticks from a basement falling below its limit (or its last spawn) to its next spawn: 25 to 35 seconds
    private static final int MIN_REPLENISH_TICKS = 25 * 20, MAX_REPLENISH_TICKS = 35 * 20;
    private static final float VINDICATOR_CHANCE = 0.10F;
    // How many may be in a basement at once: each hallway piece (and the entrance) adds one, each big room adds
    // two, caps add none, within these bounds
    private static final int PER_HALLWAY = 1, PER_ROOM = 2;
    private static final List<String> ROOMS = List.of("prison", "storage", "workshop", "miniboss");
    private static final int MIN_PILLAGERS = 2, MAX_PILLAGERS = 16;
    private static final double MIN_PLAYER_DISTANCE = 12;
    private static final double MAX_PIECE_DISTANCE = 48;
    private static final int TRIES = 10;

    /** Each basement waiting to be replenished (by its outpost's start chunk), and the game time it's due. */
    private final Map<Long, Long> replenishAt = new HashMap<>();

    OutpostBasementSpawner() {}

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % CHECK_INTERVAL != 0) return;
        ServerLevel level = event.getServer().overworld();
        if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        Structure outpost = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(BuiltinStructures.PILLAGER_OUTPOST);
        if (outpost == null) return;
        // Each basement once a check, however many players are in it
        Set<Long> checked = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            trySpawn(level, player, outpost, checked);
        }
        // A basement nobody is in any more starts its wait over when someone comes back
        replenishAt.keySet().retainAll(checked);
    }

    private static boolean isBasementPiece(StructurePiece piece) {
        if (!(piece instanceof PoolElementStructurePiece pool)) return false;
        String element = pool.getElement().toString();
        return element.contains(FunkysEnchants.MODID + ":pillager_outpost/hallway/")
                || element.contains(FunkysEnchants.MODID + ":pillager_outpost/basement_entrance");
    }

    private void trySpawn(ServerLevel level, ServerPlayer player, Structure outpost, Set<Long> checked) {
        BlockPos at = player.blockPosition();
        StructureStart start = level.structureManager().getStructureWithPieceAt(at, outpost);
        if (!start.isValid()) return;
        long key = start.getChunkPos().toLong();
        if (checked.contains(key)) return;

        List<BoundingBox> basement = new ArrayList<>();
        boolean playerInside = false;
        int counted = 0;
        for (StructurePiece piece : start.getPieces()) {
            if (!isBasementPiece(piece)) continue;
            BoundingBox box = piece.getBoundingBox();
            basement.add(box);
            String element = ((PoolElementStructurePiece) piece).getElement().toString();
            if (ROOMS.stream().anyMatch(r -> element.contains("/hallway/" + r + "]"))) counted += PER_ROOM;
            else if (!element.contains("/hallway/cap")) counted += PER_HALLWAY;
            if (box.isInside(at)) playerInside = true;
        }
        if (!playerInside) return;
        checked.add(key);

        int illagers = level.getEntitiesOfClass(AbstractIllager.class, AABB.of(start.getBoundingBox()),
                mob -> (mob instanceof Pillager || mob instanceof Vindicator)
                        && basement.stream().anyMatch(b -> b.isInside(mob.blockPosition()))).size();
        int limit = Math.clamp(counted, MIN_PILLAGERS, MAX_PILLAGERS);
        RandomSource random = level.random;

        // The first time anyone comes down, the basement is already fully manned, anywhere in it
        OutpostBasementData data = OutpostBasementData.get(level);
        if (!data.isGarrisoned(key)) {
            data.markGarrisoned(key);
            for (int tries = (limit - illagers) * TRIES; tries > 0 && illagers < limit; tries--) {
                if (spawnIn(level, basement.get(random.nextInt(basement.size())), random)) illagers++;
            }
            replenishAt.remove(key);
            return;
        }

        if (illagers >= limit) {
            replenishAt.remove(key);
            return;
        }
        // Below the limit: one more, 25 to 35 seconds from now
        long now = level.getGameTime();
        Long due = replenishAt.get(key);
        if (due == null) {
            replenishAt.put(key, now + level.random.nextIntBetweenInclusive(MIN_REPLENISH_TICKS, MAX_REPLENISH_TICKS));
            return;
        }
        if (now < due) return;

        List<BoundingBox> near = basement.stream()
                .filter(b -> b.getCenter().distSqr(at) <= MAX_PIECE_DISTANCE * MAX_PIECE_DISTANCE).toList();
        if (near.isEmpty()) return;

        for (int i = 0; i < TRIES; i++) {
            if (spawnIn(level, near.get(random.nextInt(near.size())), random)) {
                // The next one waits its own 25 to 35 seconds; a failed try is retried each check until one fits
                replenishAt.remove(key);
                return;
            }
        }
    }

    /** One try at a random spot in this piece, dropped to its floor. Skips spots in chunks that aren't loaded. */
    private static boolean spawnIn(ServerLevel level, BoundingBox box, RandomSource random) {
        BlockPos pos = new BlockPos(
                random.nextIntBetweenInclusive(box.minX(), box.maxX()),
                random.nextIntBetweenInclusive(box.minY(), box.maxY()),
                random.nextIntBetweenInclusive(box.minZ(), box.maxZ()));
        if (!level.isLoaded(pos)) return false;
        // Drop to the floor
        while (pos.getY() > box.minY() && level.getBlockState(pos.below()).isAir()) pos = pos.below();
        return spawnAt(level, pos);
    }

    private static boolean spawnAt(ServerLevel level, BlockPos pos) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        if (level.getNearestPlayer(x, y, z, MIN_PLAYER_DISTANCE, false) != null) return false;
        // Where a pillager may spawn, for either: vindicators have no natural spawning rules of their own
        if (!net.minecraft.world.entity.SpawnPlacements.isSpawnPositionOk(EntityType.PILLAGER, level, pos)) return false;
        if (!net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(EntityType.PILLAGER, level, MobSpawnType.NATURAL, pos, level.random)) return false;
        EntityType<? extends AbstractIllager> type = level.random.nextFloat() < VINDICATOR_CHANCE
                ? EntityType.VINDICATOR : EntityType.PILLAGER;
        if (!level.noCollision(type.getSpawnAABB(x, y, z))) return false;

        AbstractIllager illager = type.create(level);
        if (illager == null) return false;
        illager.moveTo(x, y, z, level.random.nextFloat() * 360F, 0F);
        if (!EventHooks.checkSpawnPosition(illager, level, MobSpawnType.NATURAL)) { illager.discard(); return false; }
        EventHooks.finalizeMobSpawn(illager, level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null);
        level.addFreshEntityWithPassengers(illager);
        return true;
    }
}
