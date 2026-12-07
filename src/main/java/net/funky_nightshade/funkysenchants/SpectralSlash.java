package net.funky_nightshade.funkysenchants;

import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.entity.PartEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * An arc that spreads out from the swing and widens as it travels. Each point on the arc is its own ray, so a wall
 * stops only the part of the wave that reaches it. Hits each entity once, and ends when it runs out of range or
 * every ray is blocked. The entity itself just follows the middle ray.
 */
public class SpectralSlash extends Projectile {
    static final double BLOCKS_PER_TICK = 1.0;
    static final double SPAWN_DISTANCE = 1.0;
    private static final float MELEE_DAMAGE_FRACTION = 0.5F;

    // Synced because the client draws the arc itself and has to tilt it the same way the server's hits are
    private static final EntityDataAccessor<Float> TILT_RADIANS =
            SynchedEntityData.defineId(SpectralSlash.class, EntityDataSerializers.FLOAT);

    private static final int RAYS = 9;
    private static final float FAN_HALF_ANGLE_RADIANS = 14.5F * Mth.DEG_TO_RAD;
    // Wide enough that neighboring rays still overlap at 15 blocks, where they're about a block apart
    private static final double HIT_HALF_WIDTH = 0.7;
    private static final double HIT_HALF_HEIGHT = 0.8;
    private static final double PARTICLE_SPACING = 0.3;
    private static final double PARTICLE_SPEED_FRACTION = 0.4;

    private final Set<Integer> alreadyHit = new HashSet<>();
    private final boolean[] rayBlocked = new boolean[RAYS];
    private final Vec3[] rayDirections = new Vec3[RAYS];
    private Vec3 fanOrigin;
    private Vec3 fanForward;
    private Vec3 fanRight;
    private ItemStack weapon = ItemStack.EMPTY;
    private float meleeDamage;
    private int lifetimeTicks = 1;

    public SpectralSlash(EntityType<? extends SpectralSlash> type, Level level) {
        super(type, level);
    }

    /**
     * @param center the middle of the arc, which is {@link #SPAWN_DISTANCE} blocks in front of the owner's eyes
     * @param tiltRadians how far the arc is rolled around its direction of travel, where 0 is a level slash
     */
    SpectralSlash(Level level, LivingEntity owner, ItemStack weapon, float meleeDamage, double range,
                  Vec3 center, Vec3 direction, float tiltRadians, @Nullable Entity meleeTarget) {
        this(FunkysEnchants.SPECTRAL_SLASH.get(), level);
        setOwner(owner);
        entityData.set(TILT_RADIANS, tiltRadians);
        setPos(center.x, center.y - getBbHeight() / 2.0F, center.z);
        setDeltaMovement(direction.scale(BLOCKS_PER_TICK));
        this.lifetimeTicks = (int) Math.ceil((range - SPAWN_DISTANCE) / BLOCKS_PER_TICK);
        this.weapon = weapon.copy();
        this.meleeDamage = meleeDamage;
        // The swing already hit this target, so it shouldn't take the wave's damage too
        if (meleeTarget != null) alreadyHit.add(meleeTarget.getId());
    }

    ItemStack weapon() {
        return weapon;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(TILT_RADIANS, 0.0F);
    }

    @Override
    public void tick() {
        super.tick();
        // Set up here because the client's copy doesn't have its position or motion until after it's constructed
        if (fanOrigin == null) aimRays();

        double radiusBefore = SPAWN_DISTANCE + (tickCount - 1) * BLOCKS_PER_TICK;
        double radiusAfter = radiusBefore + BLOCKS_PER_TICK;
        for (int ray = 0; ray < RAYS; ray++) {
            if (!rayBlocked[ray]) advanceRay(ray, radiusBefore, radiusAfter);
        }
        Vec3 motion = getDeltaMovement();
        setPos(getX() + motion.x, getY() + motion.y, getZ() + motion.z);

        if (level().isClientSide) {
            spawnTrail(radiusAfter);
        } else if (tickCount >= lifetimeTicks || allRaysBlocked()) {
            discard();
        }
    }

    private void aimRays() {
        fanForward = getDeltaMovement().normalize();
        Vec3 right = fanForward.cross(new Vec3(0.0, 1.0, 0.0));
        // Looking straight up or down leaves no horizontal direction to take a cross product with
        right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
        Vec3 up = right.cross(fanForward);
        float tilt = entityData.get(TILT_RADIANS);
        fanRight = right.scale(Mth.cos(tilt)).add(up.scale(Mth.sin(tilt)));
        for (int ray = 0; ray < RAYS; ray++) {
            rayDirections[ray] = fanDirection((float) ray / (RAYS - 1));
        }
        fanOrigin = position().add(0.0, getBbHeight() / 2.0F, 0.0).subtract(fanForward.scale(SPAWN_DISTANCE));
    }

    /** @param across position across the fan, from 0 at one tip to 1 at the other */
    private Vec3 fanDirection(float across) {
        float angle = (2.0F * across - 1.0F) * FAN_HALF_ANGLE_RADIANS;
        return fanForward.scale(Mth.cos(angle)).add(fanRight.scale(Mth.sin(angle)));
    }

    private Vec3 rayPoint(int ray, double radius) {
        return fanOrigin.add(rayDirections[ray].scale(radius));
    }

    private void advanceRay(int ray, double radiusBefore, double radiusAfter) {
        Vec3 before = rayPoint(ray, radiusBefore);
        Vec3 after = rayPoint(ray, radiusAfter);
        // The outer rays start beside the player's head, so the first step checks from there to not skip a wall
        BlockHitResult blockHit = clipBlocks(tickCount == 1 ? fanOrigin : before, after);
        boolean blocked = blockHit.getType() != HitResult.Type.MISS;
        Vec3 end = blocked ? blockHit.getLocation() : after;

        if (level() instanceof ServerLevel serverLevel) {
            damageEntitiesIn(serverLevel, new AABB(before, end).inflate(HIT_HALF_WIDTH, HIT_HALF_HEIGHT, HIT_HALF_WIDTH), before);
        }
        if (blocked) rayBlocked[ray] = true;
    }

    private boolean allRaysBlocked() {
        for (boolean blocked : rayBlocked) {
            if (!blocked) return false;
        }
        return true;
    }

    private void spawnTrail(double radius) {
        // Spaced by distance rather than per ray, so the arc stays just as dense as it widens
        int particles = Mth.ceil(2.0 * FAN_HALF_ANGLE_RADIANS * radius / PARTICLE_SPACING);
        for (int i = 0; i <= particles; i++) {
            float across = (float) i / particles;
            if (rayBlocked[Math.round(across * (RAYS - 1))]) continue;

            Vec3 direction = fanDirection(across);
            // Scattered over the distance moved this tick, so the arc doesn't show up as separate lines
            Vec3 point = fanOrigin.add(direction.scale(radius - random.nextDouble() * BLOCKS_PER_TICK));
            Vec3 drift = direction.scale(PARTICLE_SPEED_FRACTION);
            level().addParticle(new SculkChargeParticleOptions(random.nextFloat() * Mth.TWO_PI),
                    point.x, point.y, point.z, drift.x, drift.y, drift.z);
        }
    }

    private void damageEntitiesIn(ServerLevel level, AABB area, Vec3 rayPosition) {
        if (!(getOwner() instanceof LivingEntity owner)) {
            Arrays.fill(rayBlocked, true);
            return;
        }
        // A projectile source keeps this out of melee-only effects, and lets shields and Projectile Protection work
        DamageSource source = damageSources().mobProjectile(this, owner);
        for (Entity entity : level.getEntities(this, area, this::canHitEntity)) {
            // The Ender Dragon is hit through its body parts, so it counts as one target however many parts are in reach
            Entity target = targetOf(entity);
            if (alreadyHit.contains(target.getId()) || owner.isAlliedTo(target) || target.isAlliedTo(owner)) continue;
            // The hit area is wider than the ray, so it can poke through walls. Another ray may still reach this entity.
            if (clipBlocks(rayPosition, entity.getBoundingBox().getCenter()).getType() != HitResult.Type.MISS) continue;

            alreadyHit.add(target.getId());
            float enchanted = EnchantmentHelper.modifyDamage(level, weapon, target, source, meleeDamage);
            // Hurting the part itself lets the dragon apply its own rule: full damage to the head, less to the body
            entity.hurt(source, enchanted * MELEE_DAMAGE_FRACTION);
        }
    }

    /** The entity actually taking the hit: the dragon for one of its parts, otherwise the entity itself. */
    private static Entity targetOf(Entity entity) {
        return entity instanceof PartEntity<?> part ? part.getParent() : entity;
    }

    private BlockHitResult clipBlocks(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        // The Ender Dragon itself can't be hit by projectiles, only its parts (head, body, wings and tail) can
        return targetOf(target) instanceof LivingEntity && targetOf(target) != getOwner() && super.canHitEntity(target);
    }

    // Water currents would otherwise add to the motion, and the wave has to keep a straight line and a fixed speed
    @Override
    public boolean isPushedByFluid() {
        return false;
    }
}
