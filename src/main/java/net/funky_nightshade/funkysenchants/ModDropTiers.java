package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootContext;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The mod drop tiers, shared by the loot modifier, bartering and JEI, plus the fallback for other mods'
 * enchantments that no tier drops.
 */
final class ModDropTiers {
    static final ModDropTier COMMON = new CommonMod();
    static final ModDropTier EPIC = new EpicMod();
    static final ModDropTier LEGENDARY = new LegendaryMod();
    static final List<ModDropTier> ALL = List.of(COMMON, EPIC, LEGENDARY);

    // Which chests can hold a fallback mod is in the config (drops.fallback): every container's loot table by default.
    // Without these, other mods' enchantments would only come from bartering.

    private ModDropTiers() {}

    /**
     * Other mods' enchantments that no drop source covers: no tier, data pack drop or configured extra source. Curses
     * are left out: they arrive through curses, not loot.
     */
    static List<Holder.Reference<Enchantment>> fallbackEnchantments(HolderLookup.Provider registries) {
        return registries.lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .filter(holder -> ModdedGear.isForeign(holder.key()))
                .filter(holder -> !holder.is(EnchantmentTags.CURSE) && !ModdedGear.isCurse(holder.key()))
                .filter(holder -> !hasDrop(holder.key().location()))
                .toList();
    }

    private static boolean hasDrop(ResourceLocation enchantment) {
        return ALL.stream().anyMatch(tier -> tier.dropsEnchantment(enchantment));
    }

    /** Whether this loot table is one a fallback mod can turn up in. */
    static boolean isFallbackChest(ResourceLocation lootTable) {
        // Container loot tables live under "chests/", vanilla's and other mods' alike
        if (FunkysConfig.DROPS_FALLBACK_EVERY_CHEST.get() && lootTable.getPath().startsWith("chests/")) return true;
        return FunkysConfig.FALLBACK_CHESTS.get().contains(lootTable.getPath());
    }

    /** A fallback mod for this loot roll, if it's a fallback chest and the chance comes up: each one equally likely. */
    static Optional<ItemStack> rollFallback(LootContext context) {
        if (!isFallbackChest(context.getQueriedLootTableId())
                || context.getRandom().nextFloat() >= FunkysConfig.DROPS_FALLBACK_CHANCE.get()) return Optional.empty();
        List<Holder.Reference<Enchantment>> pool = fallbackEnchantments(context.getLevel().registryAccess());
        if (pool.isEmpty()) return Optional.empty();
        return Optional.of(ModdedGear.modFor(pool.get(context.getRandom().nextInt(pool.size())).key(), 1));
    }
}
