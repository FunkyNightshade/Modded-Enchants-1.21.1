package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
import net.funky_nightshade.funkysenchants.mixin.ProjectileAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Seeking Deflection (shields): an arrow blocked with the shield has a 25% chance a level to be sent back at whoever
 * shot it. It's launched on the
 * arc that lands it on the shooter, worked out from the arrow's own flight physics (the way negative Loyalty lands its
 * thrower on the trident), then curves sideways toward them the way Homing does, so a shooter who moves is still
 * followed. The arrow becomes the blocker's: they get the credit for what it hits. Thrown tridents bounce off as normal,
 * so no one takes another's trident.
 */
public final class SeekingDeflectionEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "seeking_deflection"));

    /** Homing's turn: the same circle, so it curves the same way. */
    private static final double TURN_RADIUS = 108.0;
    private static final double MIN_HORIZONTAL_SPEED = 0.05;
    /** An arrow's flight: each tick it moves, then its speed is multiplied by this and gravity pulls it down. */
    private static final double ARROW_DRAG = 0.99;
    private static final int MIN_FLIGHT_TICKS = 4;
    private static final int MAX_FLIGHT_TICKS = 40;
    /** Longer flights fly higher and need less speed: used when the arc at the configured speed is too fast to send. */
    private static final int LONGEST_FLIGHT_TICKS = 80;
    /** Vanilla's motion packet cuts each axis off at 3.9 blocks per tick. */
    private static final double MAX_LAUNCH_SPEED = 3.8;

    /** Arrows on their way back: who they're after, and whether they've been launched yet. */
    private static final Map<AbstractArrow, Seeking> SEEKING = new WeakHashMap<>();

    private static final class Seeking {
        final LivingEntity target;
        boolean launched;

        Seeking(LivingEntity target) {
            this.target = target;
        }
    }

    SeekingDeflectionEffect() {}

    /** Whether this arrow is on its way back to its shooter (Homing and Spotter leave it alone). */
    public static boolean isSeeking(AbstractArrow arrow) {
        return SEEKING.containsKey(arrow);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onShieldBlock(LivingShieldBlockEvent event) {
        LivingEntity blocker = event.getEntity();
        if (!event.getBlocked() || blocker.level().isClientSide
                || !(event.getDamageSource().getDirectEntity() instanceof AbstractArrow arrow)
                || arrow instanceof ThrownTrident
                || !(arrow.getOwner() instanceof LivingEntity shooter) || shooter == blocker || !shooter.isAlive()
                || shooter.level() != blocker.level()) return;
        ItemStack shield = blocker.getUseItem();
        int level = ModdedGear.netLevel(shield, KEY);
        if (level <= 0) return;
        // 25% a level; the rest bounce off as normal
        if (blocker.getRandom().nextDouble() >= FunkysConfig.TUNING_SEEKING_DEFLECTION_CHANCE.get() * level) return;
        // Vanilla bounces it off weakly once this returns; the launch is next tick, from wherever that leaves it
        SEEKING.put(arrow, new Seeking(shooter));
        arrow.setOwner(blocker);
        ((ProjectileAccessor) arrow).funkysenchants$setLeftOwner(false);
    }

    // Before the tick, so the arrow flies along the new heading right away
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || arrow.level().isClientSide) return;
        Seeking seeking = SEEKING.get(arrow);
        if (seeking == null) return;
        LivingEntity target = seeking.target;
        if (((AbstractArrowAccessor) arrow).funkysenchants$isInGround() || !target.isAlive() || target.isRemoved()
                || target.level() != arrow.level()) {
            SEEKING.remove(arrow);
            return;
        }
        Vec3 aim = target.getBoundingBox().getCenter();
        if (!seeking.launched) {
            seeking.launched = true;
            arrow.setDeltaMovement(launchVelocity(arrow, aim.subtract(arrow.position())));
        } else {
            // Homing's curve: only the sideways motion turns, so the arc stays as it was launched
            Vec3 motion = arrow.getDeltaMovement();
            double horizontalSpeed = motion.horizontalDistance();
            if (horizontalSpeed < MIN_HORIZONTAL_SPEED) return;
            Vec3 heading = new Vec3(motion.x / horizontalSpeed, 0.0, motion.z / horizontalSpeed);
            Vec3 toTarget = new Vec3(aim.x - arrow.getX(), 0.0, aim.z - arrow.getZ());
            if (toTarget.lengthSqr() < 1.0E-6) return;
            Vec3 turned = HomingEffect.turnToward(heading, toTarget.normalize(), horizontalSpeed / TURN_RADIUS)
                    .scale(horizontalSpeed);
            arrow.setDeltaMovement(turned.x, motion.y, turned.z);
        }
        // Arrows are only synced once a second, so the client would otherwise keep drawing the old flight
        arrow.hurtMarked = true;
    }

    /**
     * The velocity that carries the arrow {@code offset} away, flying at about the configured speed: as many ticks as
     * that takes, with a longer, higher arc if the straight one would be too fast to send.
     */
    private static Vec3 launchVelocity(AbstractArrow arrow, Vec3 offset) {
        double speed = Math.max(0.1, FunkysConfig.TUNING_SEEKING_DEFLECTION_SPEED.get());
        int ticks = Mth.clamp((int) Math.round(offset.length() / speed), MIN_FLIGHT_TICKS, MAX_FLIGHT_TICKS);
        Vec3 velocity = velocityOver(arrow, offset, ticks);
        while (tooFast(velocity) && ticks < LONGEST_FLIGHT_TICKS) velocity = velocityOver(arrow, offset, ++ticks);
        return new Vec3(Mth.clamp(velocity.x, -MAX_LAUNCH_SPEED, MAX_LAUNCH_SPEED),
                Mth.clamp(velocity.y, -MAX_LAUNCH_SPEED, MAX_LAUNCH_SPEED),
                Mth.clamp(velocity.z, -MAX_LAUNCH_SPEED, MAX_LAUNCH_SPEED));
    }

    private static boolean tooFast(Vec3 velocity) {
        return Math.abs(velocity.x) > MAX_LAUNCH_SPEED || Math.abs(velocity.y) > MAX_LAUNCH_SPEED
                || Math.abs(velocity.z) > MAX_LAUNCH_SPEED;
    }

    /**
     * The velocity that carries the arrow {@code offset} away in exactly {@code ticks} ticks of its own flight: each
     * tick it moves by its velocity, which is then slowed by {@link #ARROW_DRAG} and pulled down by gravity. Both are
     * linear in the starting speed, so stepping the flight once gives the answer.
     */
    private static Vec3 velocityOver(AbstractArrow arrow, Vec3 offset, int ticks) {
        double gravity = arrow.getGravity();
        double reach = 0;     // distance covered per unit of starting speed
        double fallen = 0;    // distance gravity pulls it down over the flight
        double scale = 1, fallSpeed = 0;
        for (int i = 0; i < ticks; i++) {
            reach += scale;
            fallen += fallSpeed;
            scale *= ARROW_DRAG;
            fallSpeed = fallSpeed * ARROW_DRAG + gravity;
        }
        return new Vec3(offset.x / reach, (offset.y + fallen) / reach, offset.z / reach);
    }
}
