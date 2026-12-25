package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Blaze Chamber (crossbows): the crossbow loads fire charges held in either hand, the off hand first, as it does
 * fireworks (never from the inventory), and shoots them as small fireballs at a dispensed fire charge's speed, with a
 * fire charge's sound on top of the shot's (see {@code ProjectileWeaponItemMixin} and {@code CrossbowItemMixin}).
 */
public final class BlazeChamberEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "blaze_chamber"));

    private BlazeChamberEffect() {}

    public static boolean has(ItemStack crossbow) {
        return !crossbow.isEmpty() && ModdedGear.netLevel(crossbow, KEY) > 0;
    }

    public static boolean isAmmo(ItemStack stack) {
        return stack.is(Items.FIRE_CHARGE);
    }

    // A fireball or firework rocket doesn't keep the weapon it came from as an arrow does, so what its crossbow gives
    // it is saved on it
    /** Homing on the crossbow: 1 for Homing, -1 for negative Homing (see {@link HomingEffect}). */
    private static final String HOMING_TAG = FunkysEnchants.MODID + ":homing_mode";
    /** Spotter on the crossbow: it chases its shooter's mark (see {@link SpotterEffect}). */
    private static final String SPOTTER_TAG = FunkysEnchants.MODID + ":spotter_shot";

    /** Notes what the crossbow's Homing and Spotter give a fire charge or firework rocket it shoots. */
    public static void tagShot(net.minecraft.world.entity.projectile.Projectile fireball, ItemStack crossbow) {
        ModdedGear.HomingLevels homing = ModdedGear.homingLevels(crossbow);
        int mode = homing.positiveLevel() > 0 ? 1 : homing.negativeLevel() > 0 ? -1 : 0;
        if (mode != 0) fireball.getPersistentData().putInt(HOMING_TAG, mode);
        if (SpotterEffect.isSpotterBow(crossbow)) fireball.getPersistentData().putBoolean(SPOTTER_TAG, true);
    }

    static int homingMode(net.minecraft.world.entity.Entity fireball) {
        return fireball.getPersistentData().getInt(HOMING_TAG);
    }

    static boolean spotterShot(net.minecraft.world.entity.Entity fireball) {
        return fireball.getPersistentData().getBoolean(SPOTTER_TAG);
    }
}