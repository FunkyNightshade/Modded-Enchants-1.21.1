package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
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

    private record Candidate(ItemStack mod, float weight) {}

    private BarterRewards() {}

    static ItemStack roll(ItemStack offered, RegistryAccess registries, RandomSource random) {
        // A tainted mod always gets another tainted mod back, unrolled (its traits and name are rolled, with the reveal,
        // the first time it's used), unless none could be generated
        if (offered.is(FunkysEnchants.TAINTED_MOD_ITEM.get())) {
            // (generating one first only to check one can be, so it's never handed one that can't be revealed)
            if (FunkysEnchants.generateTaintedMod(registries).isPresent()) {
                return new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get());
            }
        }
        List<Candidate> candidates = new ArrayList<>();
        for (ItemStack mod : FunkysEnchants.allMods(registries)) {
            if (isSameMod(mod, offered) || isExcluded(mod)) continue;
            float weight = weight(mod);
            if (weight > 0.0F) candidates.add(new Candidate(mod, weight));
        }
        // Unrolled too, as above
        float taintedWeight = FunkysConfig.REMNANT_TAINTED_WEIGHT.get();
        if (taintedWeight > 0.0F && FunkysEnchants.generateTaintedMod(registries).isPresent()) {
            candidates.add(new Candidate(new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get()), taintedWeight));
        }
        // Relics, each as likely as a single mod of its rarity
        if (FunkysConfig.REMNANT_RELICS.get() && FunkysConfig.RELICS_ENABLED.get()) {
            addRelic(candidates, FunkysEnchants.COMMON_RELIC_ITEM.get(), FunkysConfig.REMNANT_COMMON_WEIGHT.get());
            addRelic(candidates, FunkysEnchants.EPIC_RELIC_ITEM.get(), FunkysConfig.REMNANT_EPIC_WEIGHT.get());
            addRelic(candidates, FunkysEnchants.LEGENDARY_RELIC_ITEM.get(), FunkysConfig.REMNANT_LEGENDARY_WEIGHT.get());
        }
        // The config left nothing to trade: the offer is handed back
        if (candidates.isEmpty()) return offered.copyWithCount(1);

        float total = 0.0F;
        for (Candidate candidate : candidates) total += candidate.weight();
        float remaining = random.nextFloat() * total;
        for (Candidate candidate : candidates) {
            remaining -= candidate.weight();
            if (remaining < 0.0F) return candidate.mod();
        }
        return candidates.get(candidates.size() - 1).mod(); // floating point rounding
    }

    private static void addRelic(List<Candidate> candidates, net.minecraft.world.item.Item relic, float weight) {
        if (weight > 0.0F) candidates.add(new Candidate(new ItemStack(relic), weight));
    }

    static boolean isLegendary(ItemStack mod) {
        return isEnchantMod(mod) && tierOf(mod) == LEGENDARY;
    }

    static boolean isCommon(ItemStack mod) {
        return isEnchantMod(mod) && tierOf(mod) == COMMON;
    }

    // Tainted mods have no tier
    private static boolean isEnchantMod(ItemStack mod) {
        return mod.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) && mod.has(FunkysEnchants.ENCHANT_MOD.get());
    }

    /** Mods with no drop source of their own are ranked here. */
    private static ModDropTier tierOf(ItemStack mod) {
        if (LEGENDARY.contains(mod)) return LEGENDARY;
        if (EPIC.contains(mod)) return EPIC;
        if (COMMON.contains(mod)) return COMMON;

        ResourceKey<Enchantment> enchantment = mod.get(FunkysEnchants.ENCHANT_MOD.get()).enchantment();
        if (ModdedGear.isCurse(enchantment)) return COMMON;
        // Mods that only drop from a special condition but are legendary rank there too
        if (enchantment.equals(ExperiencedHunterEffect.KEY)) return LEGENDARY;
        return CRAFTED_ONLY.contains(enchantment.location().getPath()) ? LEGENDARY : EPIC;
    }

    /** Mods that can only be crafted: legendary, for ranking. Which ones the Remnant never hands out is configured. */
    private static final Set<String> CRAFTED_ONLY = Set.of("icarus", "phoenix", "resurrection");

    /** Switched off, or one the config keeps out of the Remnant's pool. */
    private static boolean isExcluded(ItemStack mod) {
        ResourceKey<Enchantment> enchantment = mod.get(FunkysEnchants.ENCHANT_MOD.get()).enchantment();
        return !FunkysConfig.isModEnabled(enchantment) || FunkysConfig.REMNANT_EXCLUDED.get().contains(enchantment);
    }

    /**
     * One mod of this rarity from the Remnant's pool (its exclusions and weights, but no tainted mods or relics), or
     * empty if the pool has none. Buried treasure rolls one of these per rarity.
     */
    static java.util.Optional<ItemStack> rollOfRarity(ModRarity rarity, RegistryAccess registries, RandomSource random) {
        List<Candidate> candidates = new ArrayList<>();
        float total = 0.0F;
        for (ItemStack mod : FunkysEnchants.allMods(registries)) {
            if (!isEnchantMod(mod) || isExcluded(mod) || rarityOf(mod) != rarity) continue;
            float weight = weight(mod);
            if (weight <= 0.0F) continue;
            candidates.add(new Candidate(mod, weight));
            total += weight;
        }
        if (candidates.isEmpty()) return java.util.Optional.empty();
        float remaining = random.nextFloat() * total;
        for (Candidate candidate : candidates) {
            remaining -= candidate.weight();
            if (remaining < 0.0F) return java.util.Optional.of(candidate.mod());
        }
        return java.util.Optional.of(candidates.get(candidates.size() - 1).mod()); // floating point rounding
    }

    /** The mod's own configured weight if it has one, otherwise its rarity's. */
    private static float weight(ItemStack mod) {
        ResourceKey<Enchantment> enchantment = mod.get(FunkysEnchants.ENCHANT_MOD.get()).enchantment();
        for (FunkysConfig.ModWeight override : FunkysConfig.REMNANT_MOD_WEIGHTS.get()) {
            if (override.mod().equals(enchantment)) return override.weight();
        }
        return switch (rarityOf(mod)) {
            case LEGENDARY -> FunkysConfig.REMNANT_LEGENDARY_WEIGHT.get();
            case EPIC -> FunkysConfig.REMNANT_EPIC_WEIGHT.get();
            default -> FunkysConfig.REMNANT_COMMON_WEIGHT.get();
        };
    }

    /** The configured rarity first (other mods' enchantments always have one), otherwise its drop tier's. */
    private static ModRarity rarityOf(ItemStack mod) {
        ResourceKey<Enchantment> enchantment = mod.get(FunkysEnchants.ENCHANT_MOD.get()).enchantment();
        ModRarity rarity = ModdedGear.isCurse(enchantment) ? null : ModRarity.configured(enchantment);
        ModDropTier tier = tierOf(mod);
        if (rarity == ModRarity.LEGENDARY || rarity == null && tier == LEGENDARY) return ModRarity.LEGENDARY;
        if (rarity == ModRarity.EPIC || rarity == null && tier == EPIC) return ModRarity.EPIC;
        return ModRarity.COMMON;
    }

    private static boolean isSameMod(ItemStack mod, ItemStack offered) {
        if (!offered.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())) return false;
        return mod.get(FunkysEnchants.ENCHANT_MOD.get()).enchantment()
                .equals(offered.get(FunkysEnchants.ENCHANT_MOD.get()).enchantment());
    }
}
