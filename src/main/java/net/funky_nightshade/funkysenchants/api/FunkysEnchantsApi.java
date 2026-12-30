package net.funky_nightshade.funkysenchants.api;

import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.FunkysConfig;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ItemMods;
import net.funky_nightshade.funkysenchants.ModBooks;
import net.funky_nightshade.funkysenchants.ModPointSystem;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A small, stable way into Funky's Enchantment Overhaul for other mods and scripts. KubeJS scripts get it as the
 * {@code FunkysEnchants} binding (see the KubeJS plugin). Enchantments are given by id, such as
 * {@code "minecraft:sharpness"} or {@code "funkysenchants:homing"}.
 * <p>
 * Funky's events are ordinary NeoForge events in {@link net.funky_nightshade.funkysenchants.api.event}: listen for
 * them as for any other (from KubeJS, with {@code NativeEvents.onEvent}).
 */
public final class FunkysEnchantsApi {
    private FunkysEnchantsApi() {}

    private static ResourceKey<Enchantment> key(String enchantment) {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(enchantment));
    }

    // ---------------------------------------------------------------- gear

    /** Whether this item takes mods. */
    public static boolean isModdable(ItemStack gear) {
        return ModdedGear.isModdable(gear);
    }

    /** The mods installed in this gear, one per slot (empty stacks for empty slots). */
    public static List<ItemStack> getInstalledMods(ItemStack gear) {
        return ModdedGear.installedMods(gear);
    }

    /** This enchantment's level on the gear from its mods, after any tainted mod's penalties; 0 if it hasn't got it. */
    public static int getModLevel(ItemStack gear, String enchantment) {
        return ModdedGear.netLevel(gear, key(enchantment));
    }

    public static boolean hasMod(ItemStack gear, String enchantment) {
        return getModLevel(gear, enchantment) > 0;
    }

    /** The gear's mod point capacity. */
    public static int getModPointCapacity(ItemStack gear) {
        return ModPointSystem.capacity(gear);
    }

    /** The mod points its installed mods drain. */
    public static int getModPointsUsed(ItemStack gear) {
        return ModPointSystem.installedDrain(gear);
    }

    /**
     * A copy of the gear with this mod (a mod, a book standing for one, or an item mod) installed in its first free
     * slot, by the modding bench's own rules: slots, mod points, incompatibilities, and any
     * {@link net.funky_nightshade.funkysenchants.api.event.ModInstallEvent.Pre} listener. Empty if it can't go in.
     */
    public static ItemStack installMod(Player player, ItemStack gear, ItemStack mod) {
        return ModdingBenchMenu.withModInstalled(player, gear, mod);
    }

    // ---------------------------------------------------------------- mods

    /**
     * A mod of this enchantment at this level, as players get it (an enchanted book while mods are books). On the
     * client, always the mod item.
     */
    public static ItemStack createMod(String enchantment, int level) {
        return ModBooks.asBook(ModdedGear.modFor(key(enchantment), level));
    }

    /** Whether this is a mod: a mod item, a book standing for one, or an item mod. Tainted mods aren't. */
    public static boolean isMod(ItemStack stack) {
        return getModEnchantment(stack) != null;
    }

    /** The enchantment id a mod (or a book standing for one, or an item mod) is for; null if it isn't one. */
    @Nullable
    public static String getModEnchantment(ItemStack stack) {
        EnchantMod mod = asEnchantMod(stack);
        return mod == null ? null : mod.enchantment().location().toString();
    }

    /** A mod's level, or 0 if it isn't one. */
    public static int getModLevelOf(ItemStack stack) {
        EnchantMod mod = asEnchantMod(stack);
        return mod == null ? 0 : mod.level();
    }

    /** The mod points a mod drains, or 0 if it isn't one. */
    public static int getModDrain(ItemStack stack) {
        ItemStack mod = ModBooks.asMod(ItemMods.toMod(stack));
        return mod.has(FunkysEnchants.ENCHANT_MOD.get()) ? ModPointSystem.drain(mod) : 0;
    }

    /** Whether this mod is switched on in the config (on by default, and for enchantments it doesn't know). */
    public static boolean isModEnabled(String enchantment) {
        return FunkysConfig.isModEnabled(ResourceLocation.parse(enchantment));
    }

    /** Whether this is a tainted mod. */
    public static boolean isTaintedMod(ItemStack stack) {
        return stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get());
    }

    // ---------------------------------------------------------------- item mods

    /** Whether a data pack's {@code item_mods} file makes this item a mod. */
    public static boolean isItemMod(ItemStack stack) {
        return ItemMods.isItemMod(stack);
    }

    /** The item an installed item mod came from, or empty if it isn't one. */
    public static ItemStack getItemModSource(ItemStack mod) {
        ItemStack source = ItemMods.source(mod);
        return source == null ? ItemStack.EMPTY : source;
    }

    @Nullable
    private static EnchantMod asEnchantMod(ItemStack stack) {
        return ModBooks.asMod(ItemMods.toMod(stack)).get(FunkysEnchants.ENCHANT_MOD.get());
    }
}
