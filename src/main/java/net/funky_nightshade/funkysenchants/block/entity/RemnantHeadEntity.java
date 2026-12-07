package net.funky_nightshade.funkysenchants.block.entity;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the client-side animation of the remnant head floating in the Tainted Transmuter's cage: it watches
 * the nearest player within {@link #WATCH_RANGE} blocks, and otherwise glances idly around, drawn to mobs, players
 * further off and workstations (the {@link #INTERESTING_BLOCKS} tag), and to long views rather than walls.
 */
public abstract class RemnantHeadEntity extends BlockEntity {
    public static final double WATCH_RANGE = 3.0;
    /** Height of the middle of the head above the bottom of the block. */
    public static final float HEAD_CENTER_Y = 0.5F + 0.25F + 0.1875F;

    /** Blocks the head likes to look at when idle; add to it with a datapack. */
    public static final TagKey<Block> INTERESTING_BLOCKS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "reroll_table_interests"));

    // Idle glances: how far the head looks around and how long it holds each look
    private static final float IDLE_MAX_PITCH = 20.0F * Mth.DEG_TO_RAD;
    // How far up or down it will crane to look at something interesting
    private static final float INTEREST_MAX_PITCH = 60.0F * Mth.DEG_TO_RAD;
    private static final int IDLE_MIN_HOLD_TICKS = 100;
    private static final int IDLE_MAX_HOLD_TICKS = 240;
    // Each new idle look is chosen from this many open glances, favouring the ones that can see furthest...
    private static final int IDLE_LOOK_CANDIDATES = 8;
    private static final float MAX_VIEW_DISTANCE = 16.0F;
    // ...alongside whatever interesting things it can see. A clear 16 block view weighs 256 and one 8 blocks out 64, so
    // a mob in sight is as tempting as the best open glance, while a workstation is only an occasional one.
    private static final double INTEREST_RANGE = 10.0;
    private static final float MOB_WEIGHT = 400.0F;
    private static final float BLOCK_WEIGHT = 30.0F;
    // Caps on how many of each are weighed at once, so a room full of chests doesn't drown out everything else
    private static final int MAX_MOB_CANDIDATES = 4;
    private static final int MAX_BLOCK_CANDIDATES = 4;
    // The head turns like a critically damped spring: it speeds up gently, slows as it nears where it's looking and
    // settles without overshooting. Stiffer (quicker) when watching a player than when idling.
    private static final float WATCH_STIFFNESS = 0.025F;
    private static final float IDLE_STIFFNESS = 0.005F;
    // Between the two while following a mob, so it can keep up with one that's walking about
    private static final float FOLLOW_STIFFNESS = 0.012F;
    // How often (in ticks) it checks for a mob moving about, and how fast one must be going to catch its eye
    // (blocks per tick; a cow ambling along does about 0.05)
    private static final int NOTICE_INTERVAL_TICKS = 5;
    private static final double NOTICE_MIN_SPEED = 0.03;
    // Chance per check that a moving mob catches its eye: at 4 checks a second, about 12 seconds on average
    private static final float NOTICE_CHANCE = 0.02F;
    // After watching a mob, moving mobs can't catch its eye again for this long (ticks)
    private static final int NOTICE_MIN_COOLDOWN_TICKS = 200;
    private static final int NOTICE_MAX_COOLDOWN_TICKS = 500;

    private final RandomSource random = RandomSource.create();

    public int time;
    public float yaw;
    public float oYaw;
    public float pitch;
    public float oPitch;
    private float targetYaw;
    private float targetPitch;
    private float yawSpeed;
    private float pitchSpeed;
    private int idleHoldTicks;
    // A mob or distant player the head is following with its eyes while idle
    @Nullable
    private Entity lookEntity;
    private int noticeCooldown;

    protected RemnantHeadEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        // Each table starts looking a different way
        targetYaw = yaw = oYaw = RandomSource.create(pos.asLong()).nextFloat() * Mth.TWO_PI - Mth.PI;
    }

    public static void animationTick(Level level, BlockPos pos, BlockState state, RemnantHeadEntity table) {
        table.oYaw = table.yaw;
        table.oPitch = table.pitch;
        table.time++;

        Vec3 eye = table.headCenter();
        Player player = level.getNearestPlayer(eye.x, eye.y, eye.z, WATCH_RANGE, false);
        float stiffness;
        float directed = table.directedLook(level, eye);
        if (directed > 0.0F) {
            // Something the head is busy with takes over from its usual looking about
            table.idleHoldTicks = 0;
            table.lookEntity = null;
            stiffness = directed;
        } else if (player != null) {
            table.lookAt(eye, player.getEyePosition(), Mth.HALF_PI);
            // Looks somewhere new as soon as the player leaves
            table.idleHoldTicks = 0;
            table.lookEntity = null;
            stiffness = WATCH_STIFFNESS;
        } else {
            if (table.noticeCooldown > 0) table.noticeCooldown--;
            // Loses interest early in a mob that has gone, wandered off or slipped out of sight
            if (table.lookEntity != null && !table.canStillSee(level, eye, table.lookEntity)) {
                table.lookEntity = null;
                table.idleHoldTicks = 0;
                table.startNoticeCooldown();
            }
            if (--table.idleHoldTicks <= 0) {
                // Done watching a mob: gets bored of them for a while
                if (table.lookEntity != null) table.startNoticeCooldown();
                table.pickIdleLook(level, eye);
                table.idleHoldTicks = Mth.nextInt(table.random, IDLE_MIN_HOLD_TICKS, IDLE_MAX_HOLD_TICKS);
            }
            // Now and then a mob moving about catches its eye mid-glance
            if (table.lookEntity == null && table.noticeCooldown == 0 && table.time % NOTICE_INTERVAL_TICKS == 0
                    && table.random.nextFloat() < NOTICE_CHANCE) {
                Entity mover = table.findMovingMob(level, eye);
                if (mover != null) {
                    table.lookEntity = mover;
                    table.idleHoldTicks = Mth.nextInt(table.random, IDLE_MIN_HOLD_TICKS, IDLE_MAX_HOLD_TICKS);
                }
            }
            // Follows a mob with its eyes for as long as it holds the look, turning quick enough to keep up
            if (table.lookEntity != null) {
                table.lookAt(eye, table.lookEntity.getEyePosition(), INTEREST_MAX_PITCH);
                stiffness = FOLLOW_STIFFNESS;
            } else {
                stiffness = IDLE_STIFFNESS;
            }
        }

        // Critical damping: as much drag as the spring can take without the head swinging past its target
        float damping = 2.0F * Mth.sqrt(stiffness);
        table.yawSpeed += wrap(table.targetYaw - table.yaw) * stiffness - table.yawSpeed * damping;
        table.pitchSpeed += (table.targetPitch - table.pitch) * stiffness - table.pitchSpeed * damping;
        table.yaw = wrap(table.yaw + table.yawSpeed);
        // Keeps the previous tick's yaw on the same side of the wrap, so the head doesn't spin round between ticks
        table.oYaw = table.yaw - wrap(table.yaw - table.oYaw);
        table.pitch += table.pitchSpeed;
    }

    /** The middle of the head where it floats at rest above the table. */
    public Vec3 headHome() {
        BlockPos pos = getBlockPos();
        return new Vec3(pos.getX() + 0.5, pos.getY() + headCenterY(), pos.getZ() + 0.5);
    }

    /** Height of the middle of the head above the bottom of the block, when it isn't bobbing or moving about. */
    public float headCenterY() {
        return HEAD_CENTER_Y;
    }

    /** The middle of the head right now; overridden by heads that leave the table. */
    public Vec3 headCenter() {
        return headHome();
    }

    /**
     * Lets a subclass point the head somewhere (with {@link #lookAt}) ahead of its usual looking about. Returns the
     * stiffness to turn with, or 0 to look about as normal.
     */
    protected float directedLook(Level level, Vec3 eye) {
        return 0.0F;
    }

    // Render hooks for heads that do more than look about
    /** Where the head has floated to, relative to {@link #headHome()}. */
    public Vec3 renderOffset(float partialTick) {
        return Vec3.ZERO;
    }

    /** Extra turn added to the head's yaw, in radians. */
    public float renderExtraYaw(float partialTick) {
        return 0.0F;
    }

    /** Extra tilt added to the head's pitch, in radians; negative tips the face forward and down. */
    public float renderExtraPitch(float partialTick) {
        return 0.0F;
    }

    /** How much of its gentle bobbing and swaying the head has, from 0 (held still) to 1 (as usual). */
    public float renderFloat(float partialTick) {
        return 1.0F;
    }

    /** Extra tilt of the head to one side or the other, in radians, about the way it's facing. */
    public float renderExtraRoll(float partialTick) {
        return 0.0F;
    }

    /** An item held in the head's mouth, or empty. */
    public ItemStack carriedItem() {
        return ItemStack.EMPTY;
    }

    /**
     * The head's skin; by default a skeleton's or a wither skeleton's, picked by where the block stands (as heads
     * were before remnants could have stray or bogged parts).
     */
    public net.funky_nightshade.funkysenchants.RemnantSkin skullSkin() {
        return net.minecraft.util.RandomSource.create(getBlockPos().asLong()).nextBoolean()
                ? net.funky_nightshade.funkysenchants.RemnantSkin.WITHER
                : net.funky_nightshade.funkysenchants.RemnantSkin.SKELETON;
    }

    /** The armor trim on the head's netherite helmet, if any. */
    @Nullable
    public net.minecraft.world.item.armortrim.ArmorTrim helmetTrim() {
        return null;
    }

    public AABB renderBounds() {
        return new AABB(getBlockPos()).expandTowards(0, 0.5, 0);
    }

    /** Keeps the head facing the way it already is, levelling it out, for when it shouldn't be looking about. */
    protected void holdLook() {
        targetYaw = yaw;
        targetPitch = 0.0F;
    }

    /** Turns the head to face {@code yaw} (radians, as {@link #lookAt} measures it), level. */
    protected void lookToward(float yaw) {
        targetYaw = yaw;
        targetPitch = 0.0F;
    }

    /** Points the head's target at {@code target}, craning no further up or down than {@code maxPitch}. */
    protected void lookAt(Vec3 eye, Vec3 target, float maxPitch) {
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        targetYaw = (float) Mth.atan2(-dx, -dz);
        targetPitch = Mth.clamp((float) Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)), -maxPitch, maxPitch);
    }

    /**
     * Picks somewhere new to look. The choices are a handful of open glances, weighted by the square of how far each
     * can see so that long views beat walls, plus any mobs, distant players and workstations in sight, each weighted
     * as an especially good view. One is then picked at random by weight, so the head favours interesting things
     * without being fixed on them.
     */
    private void pickIdleLook(Level level, Vec3 eye) {
        Picker picker = new Picker();
        for (int i = 0; i < IDLE_LOOK_CANDIDATES; i++) {
            // Mostly small glances to either side, with the odd look right round
            float glance = random.nextInt(4) == 0 ? Mth.PI : Mth.HALF_PI;
            float candidateYaw = yaw + (random.nextFloat() * 2.0F - 1.0F) * glance;
            float candidatePitch = (random.nextFloat() * 2.0F - 1.0F) * IDLE_MAX_PITCH;
            float distance = viewDistance(level, eye, candidateYaw, candidatePitch);
            // Never quite zero, so a head boxed in on every side still looks about
            picker.offer(distance * distance + 0.1F, () -> {
                targetYaw = candidateYaw;
                targetPitch = candidatePitch;
            });
        }

        // Bored of mobs while the notice cooldown runs
        if (noticeCooldown == 0) {
            List<Entity> mobs = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                    new AABB(eye, eye).inflate(INTEREST_RANGE), entity -> isInteresting(entity) && canSee(level, eye, entity)));
            for (Entity mob : pickSome(mobs, MAX_MOB_CANDIDATES)) {
                picker.offer(MOB_WEIGHT, () -> lookEntity = mob);
            }
        }

        for (BlockPos block : pickSome(interestingBlocks(level, eye), MAX_BLOCK_CANDIDATES)) {
            picker.offer(BLOCK_WEIGHT, () -> lookAt(eye, Vec3.atCenterOf(block), INTEREST_MAX_PITCH));
        }

        lookEntity = null;
        picker.apply();
    }

    private void startNoticeCooldown() {
        noticeCooldown = Mth.nextInt(random, NOTICE_MIN_COOLDOWN_TICKS, NOTICE_MAX_COOLDOWN_TICKS);
    }

    /** The nearest mob in sight that's moving about, or null if none are. */
    @Nullable
    private Entity findMovingMob(Level level, Vec3 eye) {
        Entity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(eye, eye).inflate(INTEREST_RANGE), RemnantHeadEntity::isMoving)) {
            double distance = mob.getEyePosition().distanceToSqr(eye);
            if (distance < nearestDistance && isInteresting(mob) && canSee(level, eye, mob)) {
                nearest = mob;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private static boolean isMoving(Entity entity) {
        double dx = entity.getX() - entity.xo, dz = entity.getZ() - entity.zo;
        return dx * dx + dz * dz >= NOTICE_MIN_SPEED * NOTICE_MIN_SPEED;
    }

    /** Mobs and players, but not armor stands and the like. (A player close enough to watch is handled before this.) */
    private static boolean isInteresting(Entity entity) {
        return entity.isAlive() && !entity.isSpectator() && (entity instanceof Mob || entity instanceof Player);
    }

    private boolean canStillSee(Level level, Vec3 eye, Entity entity) {
        return isInteresting(entity) && !entity.isRemoved() && entity.level() == level
                && entity.getEyePosition().distanceToSqr(eye) <= INTEREST_RANGE * INTEREST_RANGE * 1.5
                && canSee(level, eye, entity);
    }

    private static boolean canSee(Level level, Vec3 eye, Entity entity) {
        return clip(level, eye, entity.getEyePosition()).getType() == HitResult.Type.MISS;
    }

    /** The interesting blocks within range that the head has a clear line of sight to. */
    private List<BlockPos> interestingBlocks(Level level, Vec3 eye) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos center = getBlockPos();
        int range = Mth.ceil(INTEREST_RANGE);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -range, -range), center.offset(range, range, range))) {
            if (pos.equals(center) || !level.getBlockState(pos).is(INTERESTING_BLOCKS)) continue;
            Vec3 target = Vec3.atCenterOf(pos);
            if (target.distanceToSqr(eye) > INTEREST_RANGE * INTEREST_RANGE) continue;
            BlockHitResult hit = clip(level, eye, target);
            // Visible if nothing is in the way, or the first thing in the way is the block itself
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) found.add(pos.immutable());
        }
        return found;
    }

    /** Up to {@code max} of {@code options}, chosen at random. */
    private <T> List<T> pickSome(List<T> options, int max) {
        for (int i = options.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            T swap = options.get(i);
            options.set(i, options.get(j));
            options.set(j, swap);
        }
        return options.size() > max ? options.subList(0, max) : options;
    }

    /** How far the head can see in a direction before a block gets in the way, up to {@link #MAX_VIEW_DISTANCE}. */
    private static float viewDistance(Level level, Vec3 eye, float yaw, float pitch) {
        float cosPitch = Mth.cos(pitch);
        // The direction the face points: -Z when yaw and pitch are both zero
        Vec3 look = new Vec3(-Mth.sin(yaw) * cosPitch, Mth.sin(pitch), -Mth.cos(yaw) * cosPitch);
        BlockHitResult hit = clip(level, eye, eye.add(look.scale(MAX_VIEW_DISTANCE)));
        return hit.getType() == HitResult.Type.MISS ? MAX_VIEW_DISTANCE : (float) hit.getLocation().distanceTo(eye);
    }

    private static BlockHitResult clip(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
    }

    /** Weighted random choice that only keeps the winner: each option wins with chance weight / total so far. */
    private final class Picker {
        private float totalWeight;
        @Nullable
        private Runnable chosen;

        void offer(float weight, Runnable choice) {
            totalWeight += weight;
            if (random.nextFloat() * totalWeight < weight) chosen = choice;
        }

        void apply() {
            if (chosen != null) chosen.run();
        }
    }

    /** An angle in radians brought into -π..π. */
    private static float wrap(float angle) {
        return Mth.wrapDegrees(angle * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
    }
}
