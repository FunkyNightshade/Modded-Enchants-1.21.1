package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Each mod is weighted by its tier's drop chance. Weighting per mod rather than per tier keeps a
 * single epic mod rarer than a single common one, even though the tiers differ in size.
 */
final class BarterRewards {
    private static final ModDropTier COMMON = ModDropTiers.COMMON;
    private static final ModDropTier EPIC = ModDropTiers.EPIC;
    private static final ModDropTier LEGENDARY = ModDropTiers.LEGENDARY;
    private static final float TAINTED_WEIGHT = 0.005F;

    private record Candidate(ItemStack mod, float weight) {}

    private BarterRewards() {}

    static ItemStack roll(ItemStack offered, RegistryAccess registries, RandomSource random) {
        List<Candidate> candidates = new ArrayList<>();
        for (ItemStack mod : ModdedEnchants.allMods(registries)) {
            if (!isSameMod(mod, offered) && !isCraftedOnly(mod)) {
                candidates.add(new Candidate(mod, tierOf(mod).chance()));
            }
        }
        if (!offered.is(ModdedEnchants.TAINTED_MOD_ITEM.get())) {
            ModdedEnchants.generateTaintedMod(registries).ifPresent(taintedMod -> {
                ItemStack tainted = new ItemStack(ModdedEnchants.TAINTED_MOD_ITEM.get());
                tainted.set(ModdedEnchants.TAINTED_MOD.get(), taintedMod);
                candidates.add(new Candidate(tainted, TAINTED_WEIGHT));
            });
        }

        float total = 0.0F;
        for (Candidate candidate : candidates) total += candidate.weight();
        float remaining = random.nextFloat() * total;
        for (Candidate candidate : candidates) {
            remaining -= candidate.weight();
            if (remaining < 0.0F) return candidate.mod();
        }
        return candidates.get(candidates.size() - 1).mod(); // floating point rounding
    }

    static boolean isLegendary(ItemStack mod) {
        return isEnchantMod(mod) && tierOf(mod) == LEGENDARY;
    }

    static boolean isCommon(ItemStack mod) {
        return isEnchantMod(mod) && tierOf(mod) == COMMON;
    }

    // Tainted mods have no tier
    private static boolean isEnchantMod(ItemStack mod) {
        return mod.is(ModdedEnchants.ENCHANT_MOD_ITEM.get()) && mod.has(ModdedEnchants.ENCHANT_MOD.get());
    }

    /** Mods with no drop source of their own are ranked here. */
    private static ModDropTier tierOf(ItemStack mod) {
        if (LEGENDARY.contains(mod)) return LEGENDARY;
        if (EPIC.contains(mod)) return EPIC;
        if (COMMON.contains(mod)) return COMMON;

        ResourceKey<Enchantment> enchantment = mod.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment();
        if (ModdedGear.CURSES.contains(enchantment)) return COMMON;
        // Mods that only drop from a special condition but are legendary rank there too
        if (enchantment.equals(ExperiencedHunterEffect.KEY)) return LEGENDARY;
        return CRAFTED_ONLY.contains(enchantment.location().getPath()) ? LEGENDARY : EPIC;
    }

    /** Mods that can only be crafted, which the merchant never hands out. */
    private static final Set<String> CRAFTED_ONLY = Set.of("icarus", "phoenix", "resurrection");

    private static boolean isCraftedOnly(ItemStack mod) {
        ResourceKey<Enchantment> enchantment = mod.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment();
        return enchantment.location().getNamespace().equals(ModdedEnchants.MODID)
                && CRAFTED_ONLY.contains(enchantment.location().getPath());
    }

    private static boolean isSameMod(ItemStack mod, ItemStack offered) {
        if (!offered.is(ModdedEnchants.ENCHANT_MOD_ITEM.get())) return false;
        return mod.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment()
                .equals(offered.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment())
                && mod.get(ModdedEnchants.SPECIAL_MOD.get()) == offered.get(ModdedEnchants.SPECIAL_MOD.get());
    }
}
