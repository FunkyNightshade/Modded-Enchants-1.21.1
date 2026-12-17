package net.funky_nightshade.funkysenchants;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Pillager;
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
import java.util.List;

/**
 * Spawns pillagers in outpost basements while a player is down there. Vanilla spawning hardly ever reaches them: it
 * picks a random height in the whole column, and the hallways are a thin slice of it, and it never spawns within 24
 * blocks of a player, which covers most of a basement. This spawner picks spots inside the basement's own pieces.
 * Vanilla's rules for where a pillager may spawn still apply: a solid floor, room to stand, block light 8 or less.
 */
final class OutpostBasementSpawner {
    private static final int CHECK_INTERVAL = 20;      // ticks between checks
    private static final float ATTEMPT_CHANCE = 0.2F;  // per player per check: about one try every 5 seconds
    // How many may be in a basement at once: each hallway piece (and the entrance) adds one, each big room adds
    // three, caps add none, within these bounds
    private static final int PER_HALLWAY = 1, PER_ROOM = 3;
    private static final List<String> ROOMS = List.of("prison", "storage", "workshop", "miniboss");
    private static final int MIN_PILLAGERS = 2, MAX_PILLAGERS = 16;
    private static final double MIN_PLAYER_DISTANCE = 12;
    private static final double MAX_PIECE_DISTANCE = 48;
    private static final int TRIES = 10;

    OutpostBasementSpawner() {}

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % CHECK_INTERVAL != 0) return;
        ServerLevel level = event.getServer().overworld();
        if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        Structure outpost = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(BuiltinStructures.PILLAGER_OUTPOST);
        if (outpost == null) return;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || level.random.nextFloat() >= ATTEMPT_CHANCE) continue;
            trySpawn(level, player, outpost);
        }
    }

    private static boolean isBasementPiece(StructurePiece piece) {
        if (!(piece instanceof PoolElementStructurePiece pool)) return false;
        String element = pool.getElement().toString();
        return element.contains(FunkysEnchants.MODID + ":pillager_outpost/hallway/")
                || element.contains(FunkysEnchants.MODID + ":pillager_outpost/basement_entrance");
    }

    private static void trySpawn(ServerLevel level, ServerPlayer player, Structure outpost) {
        BlockPos at = player.blockPosition();
        StructureStart start = level.structureManager().getStructureWithPieceAt(at, outpost);
        if (!start.isValid()) return;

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

        int pillagers = level.getEntitiesOfClass(Pillager.class, AABB.of(start.getBoundingBox()),
                p -> basement.stream().anyMatch(b -> b.isInside(p.blockPosition()))).size();
        int limit = Math.clamp(counted, MIN_PILLAGERS, MAX_PILLAGERS);
        if (pillagers >= limit) return;

        List<BoundingBox> near = basement.stream()
                .filter(b -> b.getCenter().distSqr(at) <= MAX_PIECE_DISTANCE * MAX_PIECE_DISTANCE).toList();
        if (near.isEmpty()) return;

        RandomSource random = level.random;
        for (int i = 0; i < TRIES; i++) {
            BoundingBox box = near.get(random.nextInt(near.size()));
            BlockPos pos = new BlockPos(
                    random.nextIntBetweenInclusive(box.minX(), box.maxX()),
                    random.nextIntBetweenInclusive(box.minY(), box.maxY()),
                    random.nextIntBetweenInclusive(box.minZ(), box.maxZ()));
            // Drop to the floor
            while (pos.getY() > box.minY() && level.getBlockState(pos.below()).isAir()) pos = pos.below();
            if (spawnAt(level, pos)) return;
        }
    }

    private static boolean spawnAt(ServerLevel level, BlockPos pos) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        if (level.getNearestPlayer(x, y, z, MIN_PLAYER_DISTANCE, false) != null) return false;
        EntityType<Pillager> type = EntityType.PILLAGER;
        if (!net.minecraft.world.entity.SpawnPlacements.isSpawnPositionOk(type, level, pos)) return false;
        if (!net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(type, level, MobSpawnType.NATURAL, pos, level.random)) return false;
        if (!level.noCollision(type.getSpawnAABB(x, y, z))) return false;

        Pillager pillager = type.create(level);
        if (pillager == null) return false;
        pillager.moveTo(x, y, z, level.random.nextFloat() * 360F, 0F);
        if (!EventHooks.checkSpawnPosition(pillager, level, MobSpawnType.NATURAL)) { pillager.discard(); return false; }
        EventHooks.finalizeMobSpawn(pillager, level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null);
        level.addFreshEntityWithPassengers(pillager);
        return true;
    }
}
