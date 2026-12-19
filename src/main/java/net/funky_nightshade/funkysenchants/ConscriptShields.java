package net.funky_nightshade.funkysenchants;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.UUID;

/**
 * Conscripts block with a shield in their off hand, by vanilla's rules: it's raised like a player's (it only blocks
 * once it's been up for a quarter second, and only hits from the front), takes the same durability damage, and an axe
 * knocks it down for 5 seconds. They raise it when an arrow is coming at them, when a player or mob is aiming a bow or
 * crossbow at them, and when something that's after them comes into melee range, lowering it for a moment each time
 * they strike. A melee hit on the shield is answered: they lower it, strike back, and raise it again. An arrow on the
 * shield sends one with a melee weapon after the shooter. Conscripts that fight with a bow or crossbow never raise it:
 * drawing the bow needs their hands.
 */
public final class ConscriptShields {
    private static final String LOWERED_UNTIL = FunkysEnchants.MODID + ":shield_lowered_until";
    private static final String DISABLED_UNTIL = FunkysEnchants.MODID + ":shield_disabled_until";
    /** A counter-strike due: when, and at whom (an entity id, so only kept while loaded, which is all it needs). */
    private static final String RIPOSTE_AT = FunkysEnchants.MODID + ":riposte_at";
    private static final String RIPOSTE_TARGET = FunkysEnchants.MODID + ":riposte_target";
    /** The beat between lowering the shield and striking back. */
    private static final int RIPOSTE_DELAY = 3;
    /** How long a strike lowers the shield for. */
    private static final int STRIKE_TICKS = 6;
    /** How long an axe knocks it down for: a player's shield cooldown. */
    private static final int DISABLED_TICKS = 100;

    /** An arrow passing closer than this to its middle is coming at it. */
    private static final double ARROW_MISS = 1.5;
    /** How far off (as the cosine of the angle) a player's aim can be and still be aiming at it: about 8°. */
    private static final double AIM_COSINE = 0.99;

    ConscriptShields() {}

    /** Every tick, for a conscript: raises its shield against what's coming, or lowers it. */
    static void tick(Mob mob) {
        riposte(mob);
        boolean raised = mob.isUsingItem() && mob.getUsedItemHand() == InteractionHand.OFF_HAND && isShield(mob.getUseItem());
        Entity threat = canBlock(mob) ? threat(mob) : null;
        if (threat == null) {
            if (raised) mob.stopUsingItem();
            return;
        }
        // Only hits from the front are blocked: face what's coming
        mob.getLookControl().setLookAt(threat, 60.0F, 60.0F);
        if (!raised && !mob.isUsingItem()) mob.startUsingItem(InteractionHand.OFF_HAND);
    }

    /** Stops a mob that's no longer a conscript holding its shield up. */
    static void lower(Mob mob) {
        if (mob.isUsingItem() && isShield(mob.getUseItem())) mob.stopUsingItem();
    }

    private static boolean isShield(ItemStack stack) {
        return stack.canPerformAction(ItemAbilities.SHIELD_BLOCK);
    }

    private static boolean canBlock(Mob mob) {
        if (!FunkysConfig.TUNING_CONSCRIPTION_SHIELDS.get() || !isShield(mob.getOffhandItem())) return false;
        if (mob.getMainHandItem().getItem() instanceof ProjectileWeaponItem) return false;
        long now = mob.level().getGameTime();
        var data = mob.getPersistentData();
        return now >= data.getLong(LOWERED_UNTIL) && now >= data.getLong(DISABLED_UNTIL);
    }

    /** What it should block against: an arrow coming at it, then someone aiming at it, then who it's fighting up close. */
    @Nullable
    private static Entity threat(Mob mob) {
        UUID owner = ConscriptionEffect.owner(mob);
        Vec3 middle = mob.getBoundingBox().getCenter();

        Entity arrow = null;
        double soonest = Double.MAX_VALUE;
        for (AbstractArrow each : mob.level().getEntitiesOfClass(AbstractArrow.class, mob.getBoundingBox().inflate(FunkysConfig.TUNING_CONSCRIPTION_SHIELD_ARROW_RANGE.get()))) {
            if (friendly(mob, owner, each.getOwner())) continue;
            Vec3 velocity = each.getDeltaMovement();
            double speed = velocity.lengthSqr();
            if (speed < 0.04) continue; // stuck in something
            Vec3 toward = middle.subtract(each.position());
            double ticks = toward.dot(velocity) / speed;
            if (ticks < 0 || ticks > 30 || ticks >= soonest) continue;
            if (toward.subtract(velocity.scale(ticks)).lengthSqr() > ARROW_MISS * ARROW_MISS) continue;
            arrow = each;
            soonest = ticks;
        }
        if (arrow != null) return arrow;

        LivingEntity shooter = null;
        double nearest = Double.MAX_VALUE;
        for (LivingEntity each : mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(FunkysConfig.TUNING_CONSCRIPTION_SHIELD_AIM_RANGE.get()),
                e -> e != mob && e.isAlive() && !e.isSpectator())) {
            if (friendly(mob, owner, each) || !aimingAt(each, mob)) continue;
            double distance = each.distanceToSqr(mob);
            if (distance < nearest) {
                shooter = each;
                nearest = distance;
            }
        }
        if (shooter != null) return shooter;

        // Up close: the nearest mob after it (with no bow to shoot it with), or a player it's fighting
        double meleeRange = FunkysConfig.TUNING_CONSCRIPTION_SHIELD_MELEE_RANGE.get();
        LivingEntity close = null;
        nearest = Double.MAX_VALUE;
        for (LivingEntity each : mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(meleeRange),
                e -> e != mob && e.isAlive() && !e.isSpectator())) {
            boolean after = each instanceof Mob other ? other.getTarget() == mob && !ranged(other.getMainHandItem())
                    : each instanceof Player && mob.getTarget() == each;
            if (!after || friendly(mob, owner, each) || !mob.hasLineOfSight(each)) continue;
            double distance = each.distanceToSqr(mob);
            if (distance <= meleeRange * meleeRange && distance < nearest) {
                close = each;
                nearest = distance;
            }
        }
        return close;
    }

    /** A counter-strike that's due: it swings at whoever hit its shield, if they're still in reach. */
    private static void riposte(Mob mob) {
        var data = mob.getPersistentData();
        if (!data.contains(RIPOSTE_AT)) return;
        long now = mob.level().getGameTime();
        if (now < data.getLong(RIPOSTE_AT)) return;
        Entity attacker = mob.level().getEntity(data.getInt(RIPOSTE_TARGET));
        data.remove(RIPOSTE_AT);
        data.remove(RIPOSTE_TARGET);
        if (ConscriptionEffect.passive(mob)) return;
        if (!(attacker instanceof LivingEntity target) || !target.isAlive() || !mob.isWithinMeleeAttackRange(target)
                || !mob.hasLineOfSight(target)) return;
        mob.getLookControl().setLookAt(target, 60.0F, 60.0F);
        mob.swing(InteractionHand.MAIN_HAND);
        mob.doHurtTarget(target);
        // The shield goes back up once the swing is done (onStrike holds it down that long)
        data.putLong(LOWERED_UNTIL, Math.max(data.getLong(LOWERED_UNTIL), now + STRIKE_TICKS));
    }

    private static boolean melee(ItemStack stack) {
        return stack.is(net.minecraft.tags.ItemTags.SWORDS) || stack.is(net.minecraft.tags.ItemTags.AXES)
                || stack.is(net.minecraft.world.item.Items.MACE) || stack.is(net.minecraft.world.item.Items.TRIDENT);
    }

    /** Its owner, a fellow conscript of the same owner, or itself: never something to block against. */
    private static boolean friendly(Mob mob, @Nullable UUID owner, @Nullable Entity other) {
        if (other == null || other == mob) return other == mob;
        if (owner == null) return false;
        return owner.equals(other.getUUID()) || owner.equals(ConscriptionEffect.owner(other));
    }

    /** A mob targeting it with a bow or crossbow, or a player drawing one (or holding one loaded) pointed at it. */
    private static boolean aimingAt(LivingEntity shooter, Mob mob) {
        if (shooter instanceof Mob other) {
            return other.getTarget() == mob && (ranged(other.getMainHandItem()) || ranged(other.getOffhandItem()))
                    && other.hasLineOfSight(mob);
        }
        if (!(shooter instanceof Player player)) return false;
        boolean ready = (player.isUsingItem() && ranged(player.getUseItem()))
                || CrossbowItem.isCharged(player.getMainHandItem()) || CrossbowItem.isCharged(player.getOffhandItem());
        if (!ready || !player.hasLineOfSight(mob)) return false;
        Vec3 toward = mob.getBoundingBox().getCenter().subtract(player.getEyePosition()).normalize();
        return player.getViewVector(1.0F).dot(toward) >= AIM_COSINE;
    }

    private static boolean ranged(ItemStack stack) {
        return stack.getItem() instanceof ProjectileWeaponItem;
    }

    // ---------------------------------------------------------------- striking and being struck

    /** A conscript lowers its shield for a moment to strike. */
    @SubscribeEvent
    public void onStrike(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (!(source.getDirectEntity() instanceof Mob mob) || source.getEntity() != mob || mob.level().isClientSide
                || !ConscriptionEffect.conscripted(mob)) return;
        if (mob.isUsingItem() && isShield(mob.getUseItem())) {
            mob.stopUsingItem();
            mob.getPersistentData().putLong(LOWERED_UNTIL, mob.level().getGameTime() + STRIKE_TICKS);
        }
    }

    /**
     * A blocked hit wears the shield as it would a player's (mobs' shields otherwise never wear), and an axe knocks it
     * down for 5 seconds. Lowest priority, so only a hit that's still blocked counts.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlock(LivingShieldBlockEvent event) {
        if (!event.getBlocked() || !(event.getEntity() instanceof Mob mob) || mob.level().isClientSide
                || !ConscriptionEffect.conscripted(mob) || !isShield(mob.getUseItem())) return;
        // Vanilla's block sound only plays for players (the client plays a mob's to no one), so it's played here,
        // as a player's shield sounds
        mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SHIELD_BLOCK, mob.getSoundSource(),
                1.0F, 0.8F + mob.getRandom().nextFloat() * 0.4F);
        float damage = event.shieldDamage();
        if (damage >= 3.0F) {
            EquipmentSlot slot = mob.getUsedItemHand() == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
            mob.getItemBySlot(slot).hurtAndBreak(1 + (int) Math.floor(damage), mob, slot);
            if (mob.getItemBySlot(slot).isEmpty()) {
                mob.stopUsingItem();
                return;
            }
        }
        DamageSource source = event.getDamageSource();
        UUID owner = ConscriptionEffect.owner(mob);
        long now = mob.level().getGameTime();
        var data = mob.getPersistentData();
        if (source.getDirectEntity() instanceof LivingEntity attacker && Objects.equals(source.getEntity(), attacker)) {
            if (attacker.canDisableShield()) {
                mob.stopUsingItem();
                data.putLong(DISABLED_UNTIL, now + DISABLED_TICKS);
                mob.playSound(SoundEvents.SHIELD_BREAK, 0.8F, 0.8F + mob.getRandom().nextFloat() * 0.4F);
            }
            // A melee hit on the shield: it lowers the shield, strikes back, then raises it again
            if (!friendly(mob, owner, attacker)) {
                ConscriptionEffect.orderToFight(mob, attacker);
                mob.stopUsingItem();
                data.putLong(RIPOSTE_AT, now + RIPOSTE_DELAY);
                data.putInt(RIPOSTE_TARGET, attacker.getId());
                data.putLong(LOWERED_UNTIL, Math.max(data.getLong(LOWERED_UNTIL), now + RIPOSTE_DELAY + STRIKE_TICKS));
            }
        } else if (source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                && source.getEntity() instanceof LivingEntity shooter && !friendly(mob, owner, shooter)
                && melee(mob.getMainHandItem())) {
            // An arrow on the shield: one with a melee weapon closes in on the shooter, shield up as it goes
            ConscriptionEffect.orderToFight(mob, shooter);
        }
    }
}
