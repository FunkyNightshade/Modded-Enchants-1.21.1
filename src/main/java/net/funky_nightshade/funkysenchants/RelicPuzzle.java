package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A relic's beam puzzle: a square grid of tiles (3x3 with one beam on a common relic, 4x4 with two on an epic one, 5x5
 * with three on a legendary one),
 * rolled fresh each time the relic is opened. Each source (locked, beaming out along its path) beams out one side, through tubes, toward a target; every other
 * tile, targets included, turns a quarter when clicked. Each target asks for one gem, and only lights up for a beam of that gem; it's solved
 * once every beam lights a target of its own. Cells count left to right, top to bottom. Sides are 0 north, 1 east,
 * 2 south, 3 west.
 * <p>
 * A tile's rotation means: for a straight tube, the axis (even north-south, odd east-west); for a bend, the first of the
 * two neighbouring sides it joins (0 joins north and east); for a double bend, the same for its top bend (the other
 * joins the opposite two sides); for the crossing, which tube lies on top (even north-south); for a source, the side it
 * beams out of; for a target, the side it takes the beam in from.
 */
public record RelicPuzzle(List<Integer> types, List<Integer> rotations, List<Integer> gems) {
    public static final int STRAIGHT = 0;
    public static final int BEND = 1;
    public static final int SOURCE = 2;
    public static final int TARGET = 3;
    /** Two right-angled bends in one tile, one passing over the other: joins all four sides in two pairs. */
    public static final int DOUBLE_BEND = 4;
    /** Two straight tubes, one over the other: joins north to south and east to west. */
    public static final int CROSS = 5;
    /** The fewest tubes each beam has to pass through between its source and its target. */
    public static final int MIN_TUBES = 3;
    /** The longest a generated path gets, in cells (source and target included). */
    private static final int MAX_PATH = 9;

    // The gems a source can hold, and so the gem a target can ask for (0 for none)
    public static final int NO_GEM = 0;
    public static final int DIAMOND = 1;
    public static final int AMETHYST = 2;
    public static final int EMERALD = 3;
    private static final int[] GEM_COLORS = {-1, 0xFF4AEDD9, 0xFFB283F2, 0xFF41F384};

    /** The colour of a gem's beam (and of a target asking for it), or -1 for no gem. */
    public static int gemColor(int gem) {
        return gem > 0 && gem < GEM_COLORS.length ? GEM_COLORS[gem] : -1;
    }

    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};

    public static final Codec<RelicPuzzle> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.listOf().fieldOf("types").forGetter(RelicPuzzle::types),
            Codec.INT.listOf().fieldOf("rotations").forGetter(RelicPuzzle::rotations),
            // Optional so a relic saved before targets asked for gems still loads (it rolls a new puzzle anyway)
            Codec.INT.listOf().optionalFieldOf("gems", List.of()).forGetter(RelicPuzzle::gems)
    ).apply(i, RelicPuzzle::new));
    public static final StreamCodec<ByteBuf, RelicPuzzle> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    /** The grid's width (and height), going by how many tiles there are. */
    public static int sizeOf(List<Integer> types) {
        return (int) Math.round(Math.sqrt(types.size()));
    }

    public int size() {
        return sizeOf(types);
    }

    public int beams() {
        return sources(types).size();
    }

    /** The source cells, in order: the first one's gem goes in the first gem slot. */
    public static List<Integer> sources(List<Integer> types) {
        List<Integer> cells = new ArrayList<>();
        for (int cell = 0; cell < types.size(); cell++) if (types.get(cell) == SOURCE) cells.add(cell);
        return cells;
    }

    /** Whether a tile of this type and rotation has a tube reaching this side. */
    public static boolean opens(int type, int rotation, int side) {
        return switch (type) {
            case STRAIGHT -> side % 2 == rotation % 2;
            case BEND -> side == rotation || side == (rotation + 1) % 4;
            case DOUBLE_BEND, CROSS -> true;
            default -> side == rotation;
        };
    }

    /** The side a beam coming in at {@code in} leaves by, or -1 if it can't go on (or stops, at a source or target). */
    public static int exit(int type, int rotation, int in) {
        return switch (type) {
            case STRAIGHT, CROSS -> opens(type, rotation, in) ? (in + 2) % 4 : -1;
            case BEND -> in == rotation ? (rotation + 1) % 4 : in == (rotation + 1) % 4 ? rotation : -1;
            // Each side's partner is its neighbour on the same bend
            case DOUBLE_BEND -> (in - rotation + 4) % 2 == 0 ? (in + 1) % 4 : (in + 3) % 4;
            default -> -1;
        };
    }

    // ---------------------------------------------------------------- the beams

    /**
     * One tile a beam crosses: it comes in at {@code in} (-1 for its source, where it starts in the middle) and leaves
     * at {@code out} (-1 for a target, where it ends in the middle).
     */
    public record Segment(int cell, int in, int out) {}

    /**
     * A beam's path through the grid, the target it reached (-1 if none), and the beam it ran head-on into, the two
     * cancelling out on the edge between their last tiles (-1 if none; see {@link #collide}).
     */
    public record Beam(List<Segment> segments, int target, int met) {
        public Beam(List<Segment> segments, int target) {
            this(segments, target, -1);
        }

        public boolean reached() {
            return target >= 0;
        }
    }

    /**
     * Beams that run into each other head-on, crossing the same edge between two tiles from opposite sides, cancel
     * out: both stop on that edge, and neither goes on to a target. They're taken to travel a tile a step from their
     * sources together, so of the edges they'd both cross they meet at the one they'd reach soonest together; the
     * earliest meeting is settled first, as it cuts off what came after. Only beams carrying a gem ({@code beamGems},
     * in source order) take part: a source without one sends nothing out. Beams crossing over or under one another
     * don't meet. {@code size} is the grid's width.
     */
    public static List<Beam> collide(List<Beam> traced, List<Integer> beamGems, int size) {
        return collide(traced, beamGems, size, -1);
    }

    /**
     * As {@link #collide(List, List, int)}, but where a pair of beams meet along a stretch, on an edge of {@code prefer}
     * (the tile just turned, say) if any edge of it is on that stretch. Where they meet makes no odds to whether it's
     * solved, only to where it's drawn.
     */
    public static List<Beam> collide(List<Beam> traced, List<Integer> beamGems, int size, int prefer) {
        List<Beam> beams = new ArrayList<>(traced);
        while (true) {
            int bestA = -1, bestB = -1, bestI = -1, bestJ = -1, bestTime = Integer.MAX_VALUE;
            for (int a = 0; a < beams.size(); a++) {
                if (a >= beamGems.size() || beamGems.get(a) == NO_GEM || beams.get(a).met() >= 0) continue;
                for (int b = a + 1; b < beams.size(); b++) {
                    if (b >= beamGems.size() || beamGems.get(b) == NO_GEM || beams.get(b).met() >= 0) continue;
                    List<Segment> sa = beams.get(a).segments(), sb = beams.get(b).segments();
                    // This pair's soonest meeting, and its soonest on an edge of the preferred tile
                    int pairI = -1, pairJ = -1, pairTime = Integer.MAX_VALUE, preferI = -1, preferJ = -1, preferTime = Integer.MAX_VALUE;
                    for (int i = 0; i < sa.size(); i++) {
                        Segment x = sa.get(i);
                        if (x.out() < 0) continue;
                        int nx = x.cell() % size + DX[x.out()], ny = x.cell() / size + DY[x.out()];
                        if (nx < 0 || ny < 0 || nx >= size || ny >= size) continue;
                        int across = ny * size + nx;
                        for (int j = 0; j < sb.size(); j++) {
                            Segment y = sb.get(j);
                            // Out of the tile across that edge, back toward this one: head-on at the edge
                            boolean headOn = y.cell() == across && y.out() == (x.out() + 2) % 4;
                            int time = Math.max(i, j);
                            if (!headOn) continue;
                            if (time < pairTime) {
                                pairTime = time;
                                pairI = i;
                                pairJ = j;
                            }
                            if ((x.cell() == prefer || across == prefer) && time < preferTime) {
                                preferTime = time;
                                preferI = i;
                                preferJ = j;
                            }
                        }
                    }
                    if (pairI >= 0 && pairTime < bestTime) {
                        bestTime = pairTime;
                        bestA = a;
                        bestB = b;
                        bestI = preferI >= 0 ? preferI : pairI;
                        bestJ = preferI >= 0 ? preferJ : pairJ;
                    }
                }
            }
            if (bestA < 0) return beams;
            beams.set(bestA, cutOff(beams.get(bestA), bestI, bestB));
            beams.set(bestB, cutOff(beams.get(bestB), bestJ, bestA));
        }
    }

    /**
     * The beam stopped at the far edge of its {@code index}th tile (its last segment still leaving by that side, so it
     * reaches the edge), where it met beam {@code met}.
     */
    private static Beam cutOff(Beam beam, int index, int met) {
        return new Beam(new ArrayList<>(beam.segments().subList(0, index + 1)), -1, met);
    }

    /**
     * Follows the beam out of this source. It goes on through every tube open to the side it comes in from, and stops
     * at the edge of a tile that isn't (or at the edge of the grid).
     */
    public static Beam trace(List<Integer> types, List<Integer> rotations, int source) {
        int size = sizeOf(types);
        List<Segment> segments = new ArrayList<>();
        int cell = source;
        int dir = rotations.get(cell);
        segments.add(new Segment(cell, -1, dir));
        // A 4-way tile can be passed twice (once each way), so the cap is a little over the cell count
        for (int step = 0; step < types.size() * 2; step++) {
            int x = cell % size + DX[dir];
            int y = cell / size + DY[dir];
            if (x < 0 || y < 0 || x >= size || y >= size) break;
            int next = y * size + x;
            int in = (dir + 2) % 4;
            int type = types.get(next);
            int rotation = rotations.get(next);
            if (type == TARGET) {
                if (rotation != in) break;
                segments.add(new Segment(next, in, -1));
                return new Beam(segments, next);
            }
            int out = exit(type, rotation, in);
            if (out < 0) break;
            segments.add(new Segment(next, in, out));
            cell = next;
            dir = out;
        }
        return new Beam(segments, -1);
    }

    /** Every beam, one per source in order. */
    public static List<Beam> traceAll(List<Integer> types, List<Integer> rotations) {
        List<Beam> beams = new ArrayList<>();
        for (int source : sources(types)) beams.add(trace(types, rotations, source));
        return beams;
    }

    /** The gem this cell asks for (only targets ask for one). */
    public int gem(int cell) {
        return cell < gems.size() ? gems.get(cell) : NO_GEM;
    }

    /** Whether this beam, carrying this gem, lights its target: it reached one that asks for that gem. */
    public boolean lights(Beam beam, int gem) {
        return gem != NO_GEM && beam.reached() && gem(beam.target()) == gem;
    }

    /** Solved: every beam lights a target, each its own. {@code beamGems} are the gems in the sources, in order. */
    public boolean solved(List<Beam> beams, List<Integer> beamGems) {
        Set<Integer> targets = new HashSet<>();
        for (int i = 0; i < beams.size(); i++) {
            Beam beam = beams.get(i);
            if (!lights(beam, beamGems.get(i)) || !targets.add(beam.target())) return false;
        }
        return !beams.isEmpty();
    }

    // ---------------------------------------------------------------- generating one

    /**
     * A new puzzle on a {@code size} by {@code size} grid with this many beams (one or two): winding paths, each through
     * at least {@link #MIN_TUBES} tubes from a source to a target. A second path only meets the first where one crosses
     * the other (over or under) or where both turn (two bends in one tile). Cells left over get spare tubes, each target
     * asks for a gem of its own picking (repeats allowed), and every tile is turned at random, never into a layout where a beam already reaches a
     * target.
     */
    public static RelicPuzzle generate(RandomSource random, int size, int beams) {
        int cells = size * size;
        // Bigger grids get longer paths, so the beams wind across them
        int longest = Math.min(cells, size >= 5 ? MAX_PATH + 3 : MAX_PATH);
        List<List<Integer>> paths = new ArrayList<>();
        while (paths.size() < beams) {
            paths.clear();
            paths.add(randomPath(random, size, randomLength(random, longest), List.of()));
            boolean failed = false;
            while (paths.size() < beams && !failed) {
                List<Integer> next = null;
                for (int attempt = 0; attempt < 20 && next == null; attempt++) {
                    next = randomPath(random, size, randomLength(random, longest), paths);
                }
                if (next == null) failed = true;
                else paths.add(next);
            }
        }

        Integer[] types = new Integer[cells];
        Integer[] rotations = new Integer[cells];
        for (List<Integer> path : paths) lay(path, size, types, rotations);
        for (int cell = 0; cell < cells; cell++) {
            if (types[cell] == null) {
                int roll = random.nextInt(10);
                types[cell] = roll < 4 ? STRAIGHT : roll < 8 ? BEND : roll == 8 ? DOUBLE_BEND : CROSS;
            }
        }

        // Each target asks for any gem, picked on its own: two or more can ask for the same one
        Integer[] gems = new Integer[cells];
        for (int cell = 0; cell < cells; cell++) gems[cell] = types[cell] == TARGET ? DIAMOND + random.nextInt(3) : NO_GEM;

        List<Integer> typeList = List.of(types);
        // Sources stay beaming along their paths (they're locked); everything else, targets included, is scrambled
        for (int cell = 0; cell < cells; cell++) if (types[cell] != SOURCE) rotations[cell] = random.nextInt(4);
        // Never handed out with a beam already at a target: keep turning that beam's tiles until it isn't
        while (true) {
            List<Beam> traced = traceAll(typeList, List.of(rotations));
            int reached = -1;
            for (int i = 0; i < traced.size() && reached < 0; i++) if (traced.get(i).reached()) reached = i;
            if (reached < 0) break;
            // traceAll goes by source cell order, which may not be the order the paths were made in
            int source = sources(typeList).get(reached);
            List<Integer> path = paths.stream().filter(p -> p.get(0) == source).findFirst().orElse(paths.get(0));
            // Any of its tiles but the locked source at the start
            int cell = path.get(1 + random.nextInt(path.size() - 1));
            rotations[cell] = (rotations[cell] + 1 + random.nextInt(3)) % 4;
        }
        return new RelicPuzzle(typeList, List.of(rotations), List.of(gems));
    }

    /** A path length (in cells) from the shortest allowed up to {@code longest}. */
    private static int randomLength(RandomSource random, int longest) {
        int shortest = MIN_TUBES + 2;
        return shortest + random.nextInt(Math.max(1, longest - shortest + 1));
    }

    /** Puts a path's tiles in, turned the way that carries the beam: where it meets another path, a 4-way tile. */
    private static void lay(List<Integer> path, int size, Integer[] types, Integer[] rotations) {
        int last = path.size() - 1;
        types[path.get(0)] = SOURCE;
        rotations[path.get(0)] = direction(path.get(0), path.get(1), size);
        types[path.get(last)] = TARGET;
        rotations[path.get(last)] = direction(path.get(last), path.get(last - 1), size);
        for (int i = 1; i < last; i++) {
            int cell = path.get(i);
            int in = direction(cell, path.get(i - 1), size);
            int out = direction(cell, path.get(i + 1), size);
            boolean straight = (in + 2) % 4 == out;
            int bend = (in + 1) % 4 == out ? in : out;
            if (types[cell] == null) {
                types[cell] = straight ? STRAIGHT : BEND;
            } else {
                // The other path already runs through here, on the other two sides
                types[cell] = straight ? CROSS : DOUBLE_BEND;
            }
            rotations[cell] = straight ? in % 2 : bend;
        }
    }

    /** The side of {@code from} that {@code to} (a neighbouring cell) is on. */
    private static int direction(int from, int to, int size) {
        int dx = to % size - from % size;
        int dy = to / size - from / size;
        for (int side = 0; side < 4; side++) {
            if (DX[side] == dx && DY[side] == dy) return side;
        }
        throw new IllegalArgumentException("cells " + from + " and " + to + " aren't neighbours");
    }

    /**
     * A random path of exactly {@code length} cells through neighbouring cells, never crossing itself. With
     * {@code others} given, it may only share another path's tube cells (ones no third path shares already), and only
     * by passing through on the two sides that path doesn't use; or null if none was found. With no other paths, it
     * tries until it finds one.
     */
    private static List<Integer> randomPath(RandomSource random, int size, int length, List<List<Integer>> others) {
        for (int attempt = 0; attempt < 50; attempt++) {
            int start = random.nextInt(size * size);
            if (others.stream().anyMatch(o -> o.contains(start))) continue;
            List<Integer> path = new ArrayList<>();
            path.add(start);
            if (extend(path, size, length, others, -1, random)) return path;
        }
        return others.isEmpty() ? randomPath(random, size, Math.max(MIN_TUBES + 2, length - 1), others) : null;
    }

    /** @param forced the side the path has to leave its last cell by (crossing another path), or -1 for any */
    private static boolean extend(List<Integer> path, int size, int length, List<List<Integer>> others, int forced,
                                  RandomSource random) {
        if (path.size() == length) return forced < 0;
        int cell = path.get(path.size() - 1);
        List<Integer> sides = new ArrayList<>(forced >= 0 ? List.of(forced) : List.of(0, 1, 2, 3));
        Collections.shuffle(sides, new java.util.Random(random.nextLong()));
        for (int side : sides) {
            int x = cell % size + DX[side];
            int y = cell / size + DY[side];
            if (x < 0 || y < 0 || x >= size || y >= size) continue;
            int next = y * size + x;
            if (path.contains(next)) continue;
            int nextForced = -1;
            List<Integer> other = null;
            int owners = 0;
            for (List<Integer> o : others) {
                if (o.contains(next)) {
                    other = o;
                    owners++;
                }
            }
            // A cell two paths already cross through has no free sides left
            if (owners > 1) continue;
            int shared = other == null ? -1 : other.indexOf(next);
            if (shared >= 0) {
                // Only through the other path's tubes (not its ends), never ending there, and only on its free sides
                if (shared == 0 || shared == other.size() - 1 || path.size() + 1 == length) continue;
                int otherIn = direction(next, other.get(shared - 1), size);
                int otherOut = direction(next, other.get(shared + 1), size);
                int in = (side + 2) % 4;
                if (in == otherIn || in == otherOut) continue;
                // Out by the one side left (the four sides add up to 6)
                nextForced = 6 - otherIn - otherOut - in;
            }
            path.add(next);
            if (extend(path, size, length, others, nextForced, random)) return true;
            path.remove(path.size() - 1);
        }
        return false;
    }
}
