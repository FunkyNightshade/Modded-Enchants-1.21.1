package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Velocity (bows, crossbows and tridents, levels I-V): arrows and thrown tridents are pulled down less by gravity,
 * {@link FunkysConfig#TUNING_VELOCITY_GRAVITY_REDUCTION} less per level (15%, so 75% less at V), so they drop off less
 * over distance. Each tick in flight, that share of the gravity just applied is given back. As a negative tainted
 * trait it works the other way: that much more pull per level, so they drop off sooner. Arrows and tridents that
 * already fly without gravity (Spotter's) are left alone. A Brew Blaster crossbow's splash potions are lifted too (see
 * BrewBlasterEffect), and its cone of spray reaches further (see {@link #rangeScale}).
 */
public final class VelocityEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "velocity"));
    /** Saved on the projectile: the share of gravity taken off, worked out from its weapon as it was fired. */
    private static final String LIFT_TAG = FunkysEnchants.MODID + ":velocity_lift";

    VelocityEffect() {}

    @SubscribeEvent
    public void onFired(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof AbstractArrow projectile)) return;
        CompoundTag data = projectile.getPersistentData();
        if (data.contains(LIFT_TAG)) return; // loaded back in, already worked out
        ItemStack weapon = projectile.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) return;
        tag(projectile, weapon);
    }

    /** The weapon's Velocity, or, as a negative tainted trait (what's left of it after any positive), below 0. */
    public static int level(ItemStack weapon) {
        return ModdedGear.netLevel(weapon, KEY) - ModdedGear.negativeExcess(weapon, KEY);
    }

    /** Saves on a projectile how much of its gravity the weapon's Velocity takes off (or adds, negative). */
    public static void tag(net.minecraft.world.entity.projectile.Projectile projectile, ItemStack weapon) {
        double lift = lift(weapon);
        if (lift != 0.0) projectile.getPersistentData().putDouble(LIFT_TAG, lift);
    }

    /** The share of gravity the weapon's Velocity takes off (negative: adds), at most all of it. */
    public static double lift(ItemStack weapon) {
        return Math.min(1.0, level(weapon) * FunkysConfig.TUNING_VELOCITY_GRAVITY_REDUCTION.get());
    }


    /**
     * How much further a Brew Blaster's spray reaches for the crossbow's Velocity: as much more a level as it takes
     * off gravity (15%: x1.75 at V), or that much less for a negative trait (never below a quarter).
     */
    public static double rangeScale(ItemStack weapon) {
        return Math.max(0.25, 1.0 + level(weapon) * FunkysConfig.TUNING_VELOCITY_GRAVITY_REDUCTION.get());
    }

    @SubscribeEvent
    public void onTick(EntityTickEvent.Post event) {
        // Arrows and tridents, and the splash potions a Brew Blaster crossbow shoots (tagged as they're made)
        if (!(event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile)
                || projectile.level().isClientSide()) return;
        CompoundTag data = projectile.getPersistentData();
        if (!data.contains(LIFT_TAG)) return;
        // Stuck in something, flying back to its thrower (Loyalty) or already weightless: nothing to give back
        if (projectile instanceof AbstractArrow arrow && (((AbstractArrowAccessor) arrow).funkysenchants$isInGround()
                || arrow.noPhysics)) return;
        if (projectile.isNoGravity()) return;
        projectile.setDeltaMovement(projectile.getDeltaMovement().add(0.0, projectile.getGravity() * data.getDouble(LIFT_TAG), 0.0));
        // Arrows are only synced now and then, so the client would otherwise draw it falling as usual
        projectile.hurtMarked = true;
    }
}