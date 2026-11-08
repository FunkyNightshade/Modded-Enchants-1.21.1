package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;

/**
 * Each mod is weighted by its tier's drop chance. Weighting per mod rather than per tier keeps a
 * single epic mod rarer than a single common one, even though the tiers differ in size.
 */
final class BarterRewards {
    private static final ModDropTier COMMON = new CommonMod();
    private static final ModDropTier EPIC = new EpicMod();
    private static final ModDropTier LEGENDARY = new LegendaryMod();
    private static final float TAINTED_WEIGHT = 0.005F;

    private record Candidate(ItemStack mod, float weight) {}

    private BarterRewards() {}

    static ItemStack roll(ItemStack offered, RegistryAccess registries, RandomSource random) {
        List<Candidate> candidates = new ArrayList<>();
        for (ItemStack mod : ModdedEnchants.allMods(registries)) {
            if (!isSameMod(mod, offered)) candidates.add(new Candidate(mod, tierOf(mod).chance()));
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

    /** Mods with no drop source of their own are ranked here. */
    private static ModDropTier tierOf(ItemStack mod) {
        if (LEGENDARY.contains(mod)) return LEGENDARY;
        if (EPIC.contains(mod)) return EPIC;
        if (COMMON.contains(mod)) return COMMON;

        ResourceKey<Enchantment> enchantment = mod.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment();
        if (ModdedGear.CURSES.contains(enchantment)) return COMMON;
        String path = enchantment.location().getPath();
        return path.equals("icarus") || path.equals("phoenix") ? LEGENDARY : EPIC;
    }

    private static boolean isSameMod(ItemStack mod, ItemStack offered) {
        if (!offered.is(ModdedEnchants.ENCHANT_MOD_ITEM.get())) return false;
        return mod.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment()
                .equals(offered.get(ModdedEnchants.ENCHANT_MOD.get()).enchantment())
                && mod.get(ModdedEnchants.SPECIAL_MOD.get()) == offered.get(ModdedEnchants.SPECIAL_MOD.get());
    }
}
