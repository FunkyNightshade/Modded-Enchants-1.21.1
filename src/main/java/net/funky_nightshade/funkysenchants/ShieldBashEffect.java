package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Shield Bash (shields): raise the shield twice in quick succession to be thrust forward 2 blocks a level, on a low, flat
 * arc (one push, as negative Loyalty flings its thrower). The shield can be held up through the dash, blocking as
 * normal; when the dash ends it's lowered, as a piglin brute's axe knocks it down but silently and for half the
 * wait (2.5 seconds) before it can be raised again. It leaves a trail of dust from the block it pushed off from, as a
 * breeze's jump does. With the shield held up, the first creature the dash runs into is
 * knocked back and the dash ends there; with it let go, the dash passes them by. That impact braces the player: for
 * {@link #IMPACT_GUARD_TICKS} after it, any attack on them is blocked, from any side, as the raised shield would.
 */
public final class ShieldBashEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "shield_bash"));

    /** What's left of the dash's speed once it ends, so it eases off rather than stopping dead. */
    private static final double END_SPEED_KEPT = 0.2;

    /** When each player last raised a shield, for spotting the double click. */
    private static final Map<Player, Long> LAST_RAISE = new WeakHashMap<>();
    private static final Map<Player, Dash> DASHES = new WeakHashMap<>();
    /** How long a bash's impact guards the player for, though the shield's knocked down. */
    private static final int IMPACT_GUARD_TICKS = 10;
    /** The game time each player's impact guard lasts until. */
    private static final Map<Player, Long> GUARDED_UNTIL = new WeakHashMap<>();

    private static final class Dash {
        final Vec3 direction;
        final double length;
        final net.minecraft.world.item.Item shield;
        /** How many ticks the arc takes to come down, and how many have gone. */
        int flightTicks;
        int ticks;
        /** Launched yet: done on the tick after the shield went up, when it's also knocked down. */
        boolean launched;
        /** The block it pushed off from, kicked up behind it as it goes (as a breeze's jump leaves a trail). */
        net.minecraft.world.level.block.state.BlockState trailBlock;

        Dash(Vec3 direction, double length, net.minecraft.world.item.Item shield) {
            this.direction = direction;
            this.length = length;
            this.shield = shield;
        }

        /** About how far it covers a tick, for looking ahead for something to run into. */
        double stride() {
            return flightTicks > 0 ? length / flightTicks : length;
        }
    }

    /** The flattest arc: never shorter than this many ticks in the air, so even a short dash leaves the ground. */
    private static final int MIN_FLIGHT_TICKS = 3;
    /** A few ticks' leeway past the arc's planned landing before the dash gives up waiting for it. */
    private static final int LANDING_GRACE_TICKS = 4;

    ShieldBashEffect() {}

    @SubscribeEvent
    public void onUseStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        ItemStack shield = event.getItem();
        if (!shield.canPerformAction(ItemAbilities.SHIELD_BLOCK)) return;
        int level = ModdedGear.netLevel(shield, KEY);
        if (level <= 0) return;
        long now = player.level().getGameTime();
        Long last = LAST_RAISE.put(player, now);
        if (last == null || now - last > FunkysConfig.TUNING_SHIELD_BASH_DOUBLE_CLICK_WINDOW.get()
                || DASHES.containsKey(player)) return;
        LAST_RAISE.remove(player);
        Vec3 look = player.getLookAngle();
        Vec3 direction = new Vec3(look.x, 0.0, look.z);
        if (direction.lengthSqr() < 1.0E-6) return; // looking straight up or down: nowhere to dash
        DASHES.put(player, new Dash(direction.normalize(), FunkysConfig.TUNING_SHIELD_BASH_DASH_LENGTH.get() * level,
                shield.getItem()));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BREEZE_WIND_CHARGE_BURST, player.getSoundSource(), 1.0F, 1.0F);
        player.gameEvent(GameEvent.ENTITY_ACTION);
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        Dash dash = DASHES.get(player);
        if (dash == null) return;
        if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isFallFlying()) {
            end(player, dash);
            return;
        }
        // The shield stays up through the dash (it blocks as normal); it's knocked down once the dash ends
        if (!dash.launched) {
            dash.launched = true;
            launch(player, dash);
            dash.trailBlock = player.getBlockStateOn();
            trail(player, dash);
            return;
        }
        dash.ticks++;
        trail(player, dash);
        // Only a shield held up bashes: with it let go, the dash carries on past whatever's in the way
        boolean shieldUp = player.isUsingItem() && player.getUseItem().is(dash.shield);
        LivingEntity struck = shieldUp ? firstInPath(player, dash.direction, dash.stride()) : null;
        if (struck != null) {
            shove(player, struck, dash.direction);
            // A bash strikes back as a blocked hit does: Ignition, Thorns
            ShieldRetaliationEffect.retaliate(player, player.getUseItem(), struck);
            // And may knock its weapon out of its hand, as a blocked hit can
            DisarmingEffect.tryDisarm(player, player.getUseItem(), struck);
            GUARDED_UNTIL.put(player, player.level().getGameTime() + IMPACT_GUARD_TICKS);
            stop(player, dash);
            return;
        }
        // Down again, into a wall, or well past when it should have landed
        if ((dash.ticks > 1 && player.onGround()) || player.horizontalCollision
                || dash.ticks > dash.flightTicks + LANDING_GRACE_TICKS) {
            end(player, dash);
        }
    }

    /**
     * Just after a bash lands, any attack is blocked as a raised shield blocks one, from whatever side it comes: hits,
     * projectiles and blasts, though not what no shield stops (the void, /kill) nor what isn't an attack (falling,
     * drowning, starving).
     */
    @SubscribeEvent
    public void onIncomingDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        Long until = GUARDED_UNTIL.get(player);
        if (until == null) return;
        if (player.level().getGameTime() > until) {
            GUARDED_UNTIL.remove(player);
            return;
        }
        net.minecraft.world.damagesource.DamageSource source = event.getSource();
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        boolean attack = source.getEntity() != null || source.getDirectEntity() != null
                || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)
                || source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE);
        if (!attack) return;
        event.setCanceled(true);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK,
                player.getSoundSource(), 1.0F, 0.8F + player.getRandom().nextFloat() * 0.4F);
    }

    /** A puff of the pushed-off block's dust where the player is now, so the dash leaves a trail behind it. */
    private static void trail(Player player, Dash dash) {
        if (dash.trailBlock == null || dash.trailBlock.isAir()
                || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                        net.minecraft.core.particles.ParticleTypes.BLOCK, dash.trailBlock),
                player.getX(), player.getY() + 0.1, player.getZ(), 4, 0.2, 0.05, 0.2, 0.0);
    }

    /** The dash is over: the shield comes down, with its sound and wait. */
    private static void end(Player player, Dash dash) {
        DASHES.remove(player);
        lowerShield(player, dash.shield);
    }

    /**
     * One push, as negative Loyalty flings its thrower: worked out from the player's own gravity and drag so the arc
     * lands {@link Dash#length} ahead at the height they left from, at about the configured speed. Being that quick
     * and short, the arc is a low skim rather than a jump.
     */
    private static void launch(Player player, Dash dash) {
        double speed = Math.max(0.1, FunkysConfig.TUNING_SHIELD_BASH_DASH_SPEED.get());
        dash.flightTicks = Math.max(MIN_FLIGHT_TICKS, (int) Math.round(dash.length / speed));
        Vec3 offset = dash.direction.scale(dash.length);
        Vec3 velocity = TaintedNegativeEffects.launchVelocity(player, offset, dash.flightTicks);
        player.setDeltaMovement(velocity);
        player.hurtMarked = true; // players move themselves: this sends the push to their client
    }

    /**
     * Lowered as a piglin brute's axe knocks it down (vanilla's disableShield), but without its shield-break sound
     * and for half the wait by default.
     */
    private static void lowerShield(Player player, net.minecraft.world.item.Item shield) {
        if (player.isUsingItem() && player.getUseItem().is(shield)) player.stopUsingItem();
        player.getCooldowns().addCooldown(shield, FunkysConfig.TUNING_SHIELD_BASH_SHIELD_COOLDOWN.get());
    }

    /** The nearest creature the player will run into this tick, if any. */
    private static LivingEntity firstInPath(Player player, Vec3 direction, double speed) {
        AABB sweep = player.getBoundingBox().expandTowards(direction.scale(speed)).inflate(0.2);
        List<LivingEntity> inPath = player.level().getEntitiesOfClass(LivingEntity.class, sweep,
                entity -> canShove(player, entity));
        LivingEntity nearest = null;
        for (LivingEntity entity : inPath) {
            if (nearest == null || player.distanceToSqr(entity) < player.distanceToSqr(nearest)) nearest = entity;
        }
        return nearest;
    }

    private static boolean canShove(Player player, Entity entity) {
        return entity != player && entity.isAlive() && entity.isPickable() && !entity.isSpectator()
                && !player.isAlliedTo(entity) && !player.isPassengerOfSameVehicle(entity)
                && !(entity instanceof OwnableEntity pet && pet.getOwner() == player)
                && !(entity instanceof Player other && (other.isCreative()));
    }

    private static void shove(Player player, LivingEntity target, Vec3 direction) {
        // knockback() pushes away from the direction it's given
        target.knockback(FunkysConfig.TUNING_SHIELD_BASH_KNOCKBACK.get(), -direction.x, -direction.z);
        target.hurtMarked = true;
        target.setLastHurtByMob(player);
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.PLAYER_ATTACK_KNOCKBACK, player.getSoundSource(), 1.0F, 1.0F);
    }

    /** Cut short by bashing a creature: the player bounces back off it, a little up and away. */
    private static void stop(Player player, Dash dash) {
        end(player, dash);
        double recoil = FunkysConfig.TUNING_SHIELD_BASH_RECOIL.get();
        if (recoil <= 0.0) {
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(dash.direction.x * END_SPEED_KEPT, motion.y, dash.direction.z * END_SPEED_KEPT);
        } else {
            player.setDeltaMovement(-dash.direction.x * recoil, Math.min(0.25, recoil * 0.6), -dash.direction.z * recoil);
        }
        player.hurtMarked = true;
    }
}
