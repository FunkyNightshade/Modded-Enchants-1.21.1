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

    /**
     * High-end structure chests that can hold a fallback mod. Vanilla gets these enchantments from the enchanting
     * table, which this mod takes away, so without this they'd only ever come from bartering.
     */
    static final Set<String> FALLBACK_CHESTS = Set.of(
            "chests/end_city_treasure",
            "chests/nether_bridge",
            "chests/bastion_treasure",
            "chests/ancient_city",
            "chests/stronghold_library",
            "chests/woodland_mansion");
    /** Chance per chest of one fallback mod, picked evenly from all of them. */
    static final float FALLBACK_CHANCE = 0.25F;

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
        if (!FALLBACK_CHESTS.contains(context.getQueriedLootTableId().getPath())
                || context.getRandom().nextFloat() >= FALLBACK_CHANCE) return Optional.empty();
        List<Holder.Reference<Enchantment>> pool = fallbackEnchantments(context.getLevel().registryAccess());
        if (pool.isEmpty()) return Optional.empty();
        var picked = pool.get(context.getRandom().nextInt(pool.size()));
        return Optional.of(ModdedGear.modFor(picked.key(), 1));
    }
}
