package net.funky_nightshade.funkysenchants.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The tainted transmuter's skull's way of looking about when it has nothing to do, for anything else to use (the allay
 * infuser's allay): it watches the nearest player within {@link #WATCH_RANGE} blocks, and otherwise glances idly
 * around, drawn to mobs, players further off and workstations ({@link RemnantHeadEntity#INTERESTING_BLOCKS}), and to
 * long views rather than walls; now and then a mob moving about catches its eye. It turns like a critically damped
 * spring. Client side; the same numbers as RemnantHeadEntity.
 * <p>
 * Yaw and pitch are in radians, the face pointing -Z at a yaw and pitch of 0, pitch up being positive.
 */
public final class IdleGaze {
    public static final double WATCH_RANGE = 3.0;
    private static final float IDLE_MAX_PITCH = 20.0F * Mth.DEG_TO_RAD;
    private static final float INTEREST_MAX_PITCH = 60.0F * Mth.DEG_TO_RAD;
    private static final int IDLE_MIN_HOLD_TICKS = 100;
    private static final int IDLE_MAX_HOLD_TICKS = 240;
    private static final int IDLE_LOOK_CANDIDATES = 8;
    private static final float MAX_VIEW_DISTANCE = 16.0F;
    private static final double INTEREST_RANGE = 10.0;
    private static final float MOB_WEIGHT = 400.0F;
    private static final float BLOCK_WEIGHT = 30.0F;
    private static final int MAX_MOB_CANDIDATES = 4;
    private static final int MAX_BLOCK_CANDIDATES = 4;
    private static final float WATCH_STIFFNESS = 0.025F;
    private static final float IDLE_STIFFNESS = 0.005F;
    private static final float FOLLOW_STIFFNESS = 0.012F;
    private static final int NOTICE_INTERVAL_TICKS = 5;
    private static final double NOTICE_MIN_SPEED = 0.03;
    private static final float NOTICE_CHANCE = 0.02F;
    private static final int NOTICE_MIN_COOLDOWN_TICKS = 200;
    private static final int NOTICE_MAX_COOLDOWN_TICKS = 500;

    private final RandomSource random = RandomSource.create();
    public float yaw, pitch;
    private float targetYaw, targetPitch, yawSpeed, pitchSpeed;
    private int idleHoldTicks, noticeCooldown, time;
    @Nullable
    private Entity lookEntity;

    /** Picks up from wherever the face is pointing now (after something else has been turning it). */
    public void takeOver(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        yawSpeed = pitchSpeed = 0.0F;
        idleHoldTicks = 0;
        lookEntity = null;
    }

    /** One tick of looking about, from {@code eye}, around the block at {@code center}. */
    public void tick(Level level, Vec3 eye, BlockPos center) {
        time++;
        Player player = level.getNearestPlayer(eye.x, eye.y, eye.z, WATCH_RANGE, false);
        float stiffness;
        if (player != null) {
            lookAt(eye, player.getEyePosition(), Mth.HALF_PI);
            idleHoldTicks = 0;
            lookEntity = null;
            stiffness = WATCH_STIFFNESS;
        } else {
            if (noticeCooldown > 0) noticeCooldown--;
            if (lookEntity != null && !canStillSee(level, eye, lookEntity)) {
                lookEntity = null;
                idleHoldTicks = 0;
                startNoticeCooldown();
            }
            if (--idleHoldTicks <= 0) {
                if (lookEntity != null) startNoticeCooldown();
                pickIdleLook(level, eye, center);
                idleHoldTicks = Mth.nextInt(random, IDLE_MIN_HOLD_TICKS, IDLE_MAX_HOLD_TICKS);
            }
            if (lookEntity == null && noticeCooldown == 0 && time % NOTICE_INTERVAL_TICKS == 0
                    && random.nextFloat() < NOTICE_CHANCE) {
                Entity mover = findMovingMob(level, eye);
                if (mover != null) {
                    lookEntity = mover;
                    idleHoldTicks = Mth.nextInt(random, IDLE_MIN_HOLD_TICKS, IDLE_MAX_HOLD_TICKS);
                }
            }
            if (lookEntity != null) {
                lookAt(eye, lookEntity.getEyePosition(), INTEREST_MAX_PITCH);
                stiffness = FOLLOW_STIFFNESS;
            } else {
                stiffness = IDLE_STIFFNESS;
            }
        }
        float damping = 2.0F * Mth.sqrt(stiffness);
        yawSpeed += wrap(targetYaw - yaw) * stiffness - yawSpeed * damping;
        pitchSpeed += (targetPitch - pitch) * stiffness - pitchSpeed * damping;
        yaw = wrap(yaw + yawSpeed);
        pitch += pitchSpeed;
    }

    private void lookAt(Vec3 eye, Vec3 target, float maxPitch) {
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        targetYaw = (float) Mth.atan2(-dx, -dz);
        targetPitch = Mth.clamp((float) Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)), -maxPitch, maxPitch);
    }

    private void pickIdleLook(Level level, Vec3 eye, BlockPos center) {
        Picker picker = new Picker();
        for (int i = 0; i < IDLE_LOOK_CANDIDATES; i++) {
            float glance = random.nextInt(4) == 0 ? Mth.PI : Mth.HALF_PI;
            float candidateYaw = yaw + (random.nextFloat() * 2.0F - 1.0F) * glance;
            float candidatePitch = (random.nextFloat() * 2.0F - 1.0F) * IDLE_MAX_PITCH;
            float distance = viewDistance(level, eye, candidateYaw, candidatePitch);
            picker.offer(distance * distance + 0.1F, () -> {
                targetYaw = candidateYaw;
                targetPitch = candidatePitch;
            });
        }
        if (noticeCooldown == 0) {
            List<Entity> mobs = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                    new AABB(eye, eye).inflate(INTEREST_RANGE), entity -> isInteresting(entity) && canSee(level, eye, entity)));
            for (Entity mob : pickSome(mobs, MAX_MOB_CANDIDATES)) picker.offer(MOB_WEIGHT, () -> lookEntity = mob);
        }
        for (BlockPos block : pickSome(interestingBlocks(level, eye, center), MAX_BLOCK_CANDIDATES)) {
            picker.offer(BLOCK_WEIGHT, () -> lookAt(eye, Vec3.atCenterOf(block), INTEREST_MAX_PITCH));
        }
        lookEntity = null;
        picker.apply();
    }

    private void startNoticeCooldown() {
        noticeCooldown = Mth.nextInt(random, NOTICE_MIN_COOLDOWN_TICKS, NOTICE_MAX_COOLDOWN_TICKS);
    }

    @Nullable
    private Entity findMovingMob(Level level, Vec3 eye) {
        Entity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(eye, eye).inflate(INTEREST_RANGE), IdleGaze::isMoving)) {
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

    private List<BlockPos> interestingBlocks(Level level, Vec3 eye, BlockPos center) {
        List<BlockPos> found = new ArrayList<>();
        int range = Mth.ceil(INTEREST_RANGE);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -range, -range), center.offset(range, range, range))) {
            if (pos.equals(center) || !level.getBlockState(pos).is(RemnantHeadEntity.INTERESTING_BLOCKS)) continue;
            Vec3 target = Vec3.atCenterOf(pos);
            if (target.distanceToSqr(eye) > INTEREST_RANGE * INTEREST_RANGE) continue;
            BlockHitResult hit = clip(level, eye, target);
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) found.add(pos.immutable());
        }
        return found;
    }

    private <T> List<T> pickSome(List<T> options, int max) {
        for (int i = options.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            T swap = options.get(i);
            options.set(i, options.get(j));
            options.set(j, swap);
        }
        return options.size() > max ? options.subList(0, max) : options;
    }

    private static float viewDistance(Level level, Vec3 eye, float yaw, float pitch) {
        float cosPitch = Mth.cos(pitch);
        Vec3 look = new Vec3(-Mth.sin(yaw) * cosPitch, Mth.sin(pitch), -Mth.cos(yaw) * cosPitch);
        BlockHitResult hit = clip(level, eye, eye.add(look.scale(MAX_VIEW_DISTANCE)));
        return hit.getType() == HitResult.Type.MISS ? MAX_VIEW_DISTANCE : (float) hit.getLocation().distanceTo(eye);
    }

    private static BlockHitResult clip(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
    }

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

    private static float wrap(float angle) {
        return Mth.wrapDegrees(angle * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
    }
}
