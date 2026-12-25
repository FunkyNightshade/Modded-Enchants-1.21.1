package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
import net.funky_nightshade.funkysenchants.mixin.ThrownTridentAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;

/**
 * Curves arrows, thrown tridents, and fire charges and firework rockets from a Homing crossbow sideways toward the target closest to their line of flight, End Crystals included. They turn along a
 * circle instead of snapping on, so a target too close and too far off to the side stays out of reach. Gravity still
 * pulls them down as normal, so the shooter has to aim high enough to reach the target's height.
 */
public final class HomingEffect {
    public static final ResourceKey<Enchantment> HOMING_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "homing")
    );
    private static final double TURN_RADIUS = 108.0;
    private static final double MIN_COS_TO_TARGET = Math.cos(45.0 * Mth.DEG_TO_RAD);
    // Anything slower is mostly going straight up or down, or has lost its momentum and is just falling
    private static final double MIN_HORIZONTAL_SPEED = 0.5;

    HomingEffect() {}

    // Before the tick so the projectile moves along the new heading right away
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide
                || !(projectile.getOwner() instanceof Player owner)) return;
        Mode mode;
        if (projectile instanceof AbstractArrow arrow) {
            if (((AbstractArrowAccessor) arrow).funkysenchants$isInGround()
                    // A trident that already hit something drops to the ground
                    || arrow instanceof ThrownTrident trident && ((ThrownTridentAccessor) trident).funkysenchants$hasDealtDamage()
                    // An arrow sent back by Seeking Deflection steers itself
                    || SeekingDeflectionEffect.isSeeking(arrow)) return;
            mode = modeOf(arrow.getWeaponItem());
        } else {
            // A fire charge or firework rocket from a Homing crossbow (see BlazeChamberEffect)
            int shotMode = BlazeChamberEffect.homingMode(projectile);
            mode = shotMode > 0 ? Mode.POSITIVE : shotMode < 0 ? Mode.NEGATIVE : null;
        }
        if (mode == null) return;

        Vec3 motion = projectile.getDeltaMovement();
        double horizontalSpeed = motion.horizontalDistance();
        if (horizontalSpeed < MIN_HORIZONTAL_SPEED) return;

        Vec3 heading = new Vec3(motion.x / horizontalSpeed, 0.0, motion.z / horizontalSpeed);
        Entity target = findTarget(projectile, owner, heading, mode);
        if (target == null) return;

        Vec3 toTarget = horizontalOffset(projectile.position(), target.getBoundingBox().getCenter()).normalize();
        // Negative Homing veers away from everything except the shooter's own pets, which it curves into
        if (mode == Mode.NEGATIVE && !isOwnPet(target, owner)) toTarget = toTarget.scale(-1.0);
        double maxTurn = horizontalSpeed / TURN_RADIUS;
        Vec3 turned = turnToward(heading, toTarget, maxTurn).scale(horizontalSpeed);
        // Only the sideways motion changes, which leaves the arc from gravity exactly as it would've been
        projectile.setDeltaMovement(turned.x, motion.y, turned.z);
        // Arrows are only synced once a second, so the client would otherwise keep drawing it flying straight
        projectile.hurtMarked = true;
        // A fireball's acceleration follows its motion and a rocket shot from a crossbow keeps its speed, so both fly on
        // the new way
    }

    private static Vec3 horizontalOffset(Vec3 from, Vec3 to) {
        return new Vec3(to.x - from.x, 0.0, to.z - from.z);
    }

    /** Rotates {@code from} toward {@code to} around the vertical axis by up to {@code maxAngle} radians. */
    static Vec3 turnToward(Vec3 from, Vec3 to, double maxAngle) {
        double angle = Math.atan2(from.x * to.z - from.z * to.x, from.x * to.x + from.z * to.z);
        double turn = Mth.clamp(angle, -maxAngle, maxAngle);
        double cos = Math.cos(turn);
        double sin = Math.sin(turn);
        return new Vec3(from.x * cos - from.z * sin, 0.0, from.x * sin + from.z * cos);
    }

    /** @param heading the projectile's horizontal direction, since a target's height has no effect on the steering */
    @Nullable
    private static Entity findTarget(Projectile projectile, Player owner, Vec3 heading, Mode mode) {
        Vec3 position = projectile.position();
        Entity best = null;
        double bestCos = MIN_COS_TO_TARGET;
        for (Entity candidate : projectile.level().getEntitiesOfClass(Entity.class,
                projectile.getBoundingBox().inflate(FunkysConfig.TUNING_HOMING_SEARCH_RADIUS.get()), target -> isCandidate(target, owner, mode))) {
            Vec3 center = candidate.getBoundingBox().getCenter();
            if (center.subtract(position).lengthSqr() > FunkysConfig.TUNING_HOMING_SEARCH_RADIUS.get() * FunkysConfig.TUNING_HOMING_SEARCH_RADIUS.get()) continue;

            // normalize() turns a target directly above or below into a zero vector, which then fails the cone check
            double cos = heading.dot(horizontalOffset(position, center).normalize());
            if (cos <= bestCos) continue;
            if (projectile.level().clip(new ClipContext(position, center, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, projectile)).getType() != HitResult.Type.MISS) continue;

            best = candidate;
            bestCos = cos;
        }
        return best;
    }

    // End Crystals aren't living, but they're what a bow is for in the dragon fight
    private static boolean isCandidate(Entity target, Entity owner, Mode mode) {
        if (target instanceof EndCrystal crystal) return crystal.isAlive();
        return target instanceof LivingEntity living
                && (canTarget(living, owner) || mode == Mode.NEGATIVE && canTargetPet(living, owner));
    }

    static boolean canTarget(LivingEntity target, Entity owner) {
        return target != owner && target.isAlive() && !target.isInvisible() && !(target instanceof ArmorStand)
                // Also covers horses and llamas, which the allied checks below would miss
                && !(target instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID()))
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
                && !owner.isAlliedTo(target) && !target.isAlliedTo(owner)
                && !owner.isPassengerOfSameVehicle(target);
    }

    private static boolean isOwnPet(Entity target, Entity owner) {
        // Also covers horses and llamas, which aren't TamableAnimals
        return target instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID());
    }

    private static boolean canTargetPet(LivingEntity target, Entity owner) {
        return isOwnPet(target, owner) && target.isAlive() && !target.isInvisible()
                && !owner.isPassengerOfSameVehicle(target);
    }

    private enum Mode { POSITIVE, NEGATIVE }

    /** Positive and negative Homing cancel level for level. Dispensers fire arrows without a weapon. */
    @Nullable
    private static Mode modeOf(@Nullable ItemStack weapon) {
        if (weapon == null) return null;
        ModdedGear.HomingLevels levels = ModdedGear.homingLevels(weapon);
        if (levels.positiveLevel() > 0) return Mode.POSITIVE;
        if (levels.negativeLevel() > 0) return Mode.NEGATIVE;
        return null;
    }
}
