package net.funky_nightshade.moddedenchants;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Silverfish essence's ability: sniffs out an ore within 6 blocks, the most common kind in range, through walls, and sends a trail of
 * particles from the player to it in the ore's color. The trail runs several times with a short pause between runs,
 * each one setting off fresh from where the player is. Only one ore is found per sniff. Only the sniffer sees it.
 */
public final class SilverfishSniff {
    private static final int RADIUS = 6;
    /** How far the head of the trail moves each tick, in blocks. */
    private static final double TRAIL_SPEED = 0.25;
    /** Particles per block along the trail. */
    private static final double TRAIL_DENSITY = 4.0;
    /** How many times the trail runs out to the ore. */
    private static final int RUNS = 3;
    /** The pause after each run reaches the ore before the next one starts. */
    private static final int RUN_INTERVAL_TICKS = 5;
    private static final int SPARKLE_INTERVAL = 4;
    /**
     * How far ahead along the player's view the trail's curve is pulled, as a share of the straight distance to the
     * ore. Higher makes a wider, gentler arc.
     */
    private static final double ARC_PULL = 0.8;
    private static final double MIN_ARC_PULL = 2.5;
    /** Samples taken along the curve when spacing out its particles. */
    private static final int CURVE_SAMPLES = 120;
    /**
     * How the trail is steered through air: its second control point is tried at every offset up to this many steps
     * either way on each axis from the plain arc's, each step this many blocks.
     */
    private static final int STEER_STEPS = 2;
    private static final double STEER_STEP = 2.0;
    /** The cost of a trail particle inside a solid block, against one in the open. */
    private static final double BLOCKED_COST = 1.0;
    private static final double LENGTH_COST = 0.1;

    private static final Map<UUID, Trail> TRAILS = new HashMap<>();

    private static final class Trail {
        final ServerLevel level;
        /** The current run's curve, from where the player was when it started, evenly spaced. */
        List<Vec3> points;
        final Vec3 to;
        final DustParticleOptions particle;
        /** How far along the curve the current run has got, in points. */
        int drawn;
        /** Ticks since the current run reached the ore. */
        int paused;
        /** Runs finished so far. */
        int runs;

        Trail(ServerLevel level, List<Vec3> points, Vec3 to, int color) {
            this.level = level;
            this.points = points;
            this.to = to;
            this.particle = new DustParticleOptions(Vec3.fromRGB24(color).toVector3f(), 1.0F);
        }
    }

    SilverfishSniff() {}

    /** Finds the nearest ore and starts its trail. Always uses up the sniff, even with no ore in range. */
    static boolean sniff(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SILVERFISH_AMBIENT,
                SoundSource.PLAYERS, 1.0F, 1.0F);
        BlockPos ore = findNearestOre(level, center);
        if (ore != null) {
            Vec3 to = Vec3.atCenterOf(ore);
            TRAILS.put(player.getUUID(),
                    new Trail(level, curveFrom(player, to), to, oreColor(level.getBlockState(ore))));
        }
        return true;
    }

    /** The trail's curve from where the player is now, setting off the way they're looking. */
    private static List<Vec3> curveFrom(ServerPlayer player, Vec3 to) {
        Vec3 look = player.getViewVector(1.0F);
        // Just in front of and below the eyes, so it's in view without blocking it
        Vec3 from = player.getEyePosition().add(look.scale(0.6)).subtract(0.0, 0.25, 0.0);
        return curve(player.serverLevel(), from, look, to);
    }

    /**
     * A curve that leaves the player heading the way they're looking, then bends round towards the ore, steering
     * through open air where it can so it isn't hidden inside walls. It's a cubic Bézier: the first control point sits
     * ahead along the view, so the trail always sets off that way, and the second is picked from a spread of
     * candidates around a plain arc as the one whose path runs through the fewest solid blocks, with a small cost for
     * length so it doesn't wander far for nothing.
     */
    private static List<Vec3> curve(ServerLevel level, Vec3 from, Vec3 look, Vec3 to) {
        double distance = from.distanceTo(to);
        double pull = Math.max(MIN_ARC_PULL, distance * ARC_PULL);
        // The plain arc, a quadratic pulled ahead along the view, written as a cubic so it can be bent from there
        Vec3 arcControl = from.add(look.scale(pull));
        Vec3 baseSecond = to.add(arcControl.subtract(to).scale(2.0 / 3.0));
        Vec3 first = from.add(arcControl.subtract(from).scale(2.0 / 3.0));

        List<Vec3> best = null;
        double bestCost = Double.MAX_VALUE;
        for (int dx = -STEER_STEPS; dx <= STEER_STEPS; dx++) {
            for (int dy = -STEER_STEPS; dy <= STEER_STEPS; dy++) {
                for (int dz = -STEER_STEPS; dz <= STEER_STEPS; dz++) {
                    Vec3 second = baseSecond.add(dx * STEER_STEP, dy * STEER_STEP, dz * STEER_STEP);
                    List<Vec3> points = cubic(from, first, second, to);
                    double cost = cost(level, points);
                    // Ties go to the least bent, so open ground keeps the plain arc
                    cost += (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)) * 0.001;
                    if (cost < bestCost) {
                        bestCost = cost;
                        best = points;
                    }
                }
            }
        }
        return best;
    }

    /** Solid blocks the path passes through, plus a little for every point so shorter paths win otherwise. */
    private static double cost(ServerLevel level, List<Vec3> points) {
        double cost = 0.0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Vec3 point : points) {
            pos.set(point.x, point.y, point.z);
            cost += level.getBlockState(pos).canOcclude() ? BLOCKED_COST : LENGTH_COST;
        }
        return cost;
    }

    /** Points spaced evenly along a cubic Bézier, so the trail moves at a steady speed however it bends. */
    private static List<Vec3> cubic(Vec3 from, Vec3 first, Vec3 second, Vec3 to) {
        double spacing = 1.0 / TRAIL_DENSITY;
        List<Vec3> points = new ArrayList<>();
        points.add(from);
        Vec3 previous = from;
        double sinceLast = 0.0;
        for (int i = 1; i <= CURVE_SAMPLES; i++) {
            double t = (double) i / CURVE_SAMPLES;
            double u = 1.0 - t;
            Vec3 point = from.scale(u * u * u).add(first.scale(3.0 * u * u * t))
                    .add(second.scale(3.0 * u * t * t)).add(to.scale(t * t * t));
            sinceLast += point.distanceTo(previous);
            previous = point;
            if (sinceLast >= spacing) {
                points.add(point);
                sinceLast = 0.0;
            }
        }
        if (!points.get(points.size() - 1).equals(to)) points.add(to);
        return points;
    }

    /**
     * The ore to sniff out: the most common, least valuable kind in range, and the nearest of that kind. Rarer ores are
     * only found when nothing more common is around.
     */
    @Nullable
    private static BlockPos findNearestOre(ServerLevel level, Vec3 center) {
        BlockPos origin = BlockPos.containing(center);
        BlockPos best = null;
        int bestRank = Integer.MAX_VALUE;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-RADIUS, -RADIUS, -RADIUS),
                origin.offset(RADIUS, RADIUS, RADIUS))) {
            double distance = Vec3.atCenterOf(pos).distanceToSqr(center);
            if (distance > RADIUS * RADIUS) continue;
            BlockState state = level.getBlockState(pos);
            if (!state.is(Tags.Blocks.ORES)) continue;
            int rank = oreRank(state);
            if (rank > bestRank || rank == bestRank && distance >= bestDistance) continue;
            best = pos.immutable();
            bestRank = rank;
            bestDistance = distance;
        }
        return best;
    }

    /** Ores from most to least preferred, each with its trail color, picked to match the ore itself. */
    private static final List<Map.Entry<TagKey<Block>, Integer>> ORES = List.of(
            Map.entry(Tags.Blocks.ORES_COAL, 0x1A1A1A),
            Map.entry(Tags.Blocks.ORES_COPPER, 0xE0723C),
            Map.entry(Tags.Blocks.ORES_IRON, 0xD8AF93),
            Map.entry(Tags.Blocks.ORES_REDSTONE, 0xFF1A1A),
            Map.entry(Tags.Blocks.ORES_LAPIS, 0x1F4FD8),
            Map.entry(Tags.Blocks.ORES_QUARTZ, 0xF2EDE6),
            Map.entry(Tags.Blocks.ORES_GOLD, 0xFCEE4B),
            Map.entry(Tags.Blocks.ORES_DIAMOND, 0x4AEDD9),
            Map.entry(Tags.Blocks.ORES_EMERALD, 0x17DD62),
            Map.entry(Tags.Blocks.ORES_NETHERITE_SCRAP, 0x6B4A3F));
    /** Other mods' ores, which come after every vanilla one. */
    private static final int OTHER_ORE_COLOR = 0xB0B0B0;

    private static int oreRank(BlockState state) {
        for (int i = 0; i < ORES.size(); i++) {
            if (state.is(ORES.get(i).getKey())) return i;
        }
        return ORES.size();
    }

    private static int oreColor(BlockState state) {
        int rank = oreRank(state);
        return rank < ORES.size() ? ORES.get(rank).getValue() : OTHER_ORE_COLOR;
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Trail trail = TRAILS.get(player.getUUID());
        if (trail == null) return;
        if (!player.isAlive() || player.serverLevel() != trail.level) {
            TRAILS.remove(player.getUUID());
            return;
        }

        // The trail runs out to the ore along the same path each time
        if (trail.drawn < trail.points.size()) {
            int step = Math.max(1, (int) Math.round(TRAIL_SPEED * TRAIL_DENSITY));
            int end = Math.min(trail.points.size(), trail.drawn + step);
            for (int i = trail.drawn; i < end; i++) spawn(player, trail, trail.points.get(i), 1, 0.02);
            trail.drawn = end;
            return;
        }

        // Arrived: the ore sparkles through the pause before the next run
        sparkle(player, trail);
        if (++trail.paused < RUN_INTERVAL_TICKS) return;
        if (++trail.runs >= RUNS) {
            TRAILS.remove(player.getUUID());
            return;
        }
        // Each run sets off fresh from where the player is now and the way they're looking
        trail.points = curveFrom(player, trail.to);
        trail.drawn = 0;
        trail.paused = 0;
    }

    /** The ore sparkles once the trail has reached it. */
    private static void sparkle(ServerPlayer player, Trail trail) {
        if (player.level().getGameTime() % SPARKLE_INTERVAL == 0) spawn(player, trail, trail.to, 6, 0.35);
    }

    private static void spawn(ServerPlayer player, Trail trail, Vec3 at, int count, double spread) {
        trail.level.sendParticles(player, trail.particle, true, at.x, at.y, at.z, count, spread, spread, spread, 0.0);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        TRAILS.remove(event.getEntity().getUUID());
    }
}
