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

    // The structure chests that can hold a fallback mod are in the config (drops.fallback.chests). Vanilla gets these
    // enchantments from the enchanting table, which this mod takes away, so without them they'd only come from bartering.

    private ModDropTiers() {}

    /**
     * Other mods' enchantments that vanilla hands out through the enchanting table and that no tier (built in or
     * from a data pack) drops. Curses are left out: they arrive through curses, not loot.
     */
    static List<Holder.Reference<Enchantment>> fallbackEnchantments(HolderLookup.Provider registries) {
        return registries.lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .filter(holder -> ModdedGear.isForeign(holder.key()))
                .filter(holder -> holder.is(EnchantmentTags.IN_ENCHANTING_TABLE) && !holder.is(EnchantmentTags.CURSE))
                .filter(holder -> !hasDrop(holder.key().location()))
                .toList();
    }

    private static boolean hasDrop(ResourceLocation enchantment) {
        return ALL.stream().anyMatch(tier -> tier.dropsEnchantment(enchantment));
    }

    /** A fallback mod for this loot roll, if it's one of the structure chests and the chance comes up. */
    static Optional<ItemStack> rollFallback(LootContext context) {
        if (!FunkysConfig.FALLBACK_CHESTS.get().contains(context.getQueriedLootTableId().getPath())
                || context.getRandom().nextFloat() >= FunkysConfig.DROPS_FALLBACK_CHANCE.get()) return Optional.empty();
        List<Holder.Reference<Enchantment>> pool = fallbackEnchantments(context.getLevel().registryAccess());
        float total = 0.0F;
        for (var holder : pool) total += fallbackWeight(holder.key());
        if (total <= 0.0F) return Optional.empty();
        float remaining = context.getRandom().nextFloat() * total;
        for (var holder : pool) {
            remaining -= fallbackWeight(holder.key());
            if (remaining < 0.0F) return Optional.of(ModdedGear.modFor(holder.key(), 1));
        }
        return Optional.of(ModdedGear.modFor(pool.get(pool.size() - 1).key(), 1));
    }

    /** How likely a chest is to pick this enchantment's mod: its configured rarity's drop chance. */
    static float fallbackWeight(net.minecraft.resources.ResourceKey<Enchantment> enchantment) {
        ModRarity rarity = ModRarity.configured(enchantment);
        if (rarity == ModRarity.LEGENDARY) return FunkysConfig.LEGENDARY_CHANCE.get();
        if (rarity == ModRarity.COMMON) return FunkysConfig.COMMON_CHANCE.get();
        return FunkysConfig.EPIC_CHANCE.get();
    }
}
