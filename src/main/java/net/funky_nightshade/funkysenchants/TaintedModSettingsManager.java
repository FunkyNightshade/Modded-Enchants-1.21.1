package net.funky_nightshade.funkysenchants;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Rolls tainted mods from the pool in the config (the tainted section of {@link FunkysConfig}). */
public final class TaintedModSettingsManager {
    private TaintedModSettingsManager() {}

    /** The pool as the config has it now. */
    private static List<TaintedModSettings> settings() {
        return List.of(new TaintedModSettings(FunkysConfig.TAINTED_TARGETS.get(), FunkysConfig.TAINTED_POSITIVE.get(),
                FunkysConfig.TAINTED_NEGATIVE.get()));
    }

    public static Optional<TaintedMod> generate(RegistryAccess registryAccess) {
        List<TaintedModSettings> settings = settings();

        RandomSource random = RandomSource.create();
        List<ConfiguredTarget> targets = settings.stream()
                .flatMap(pool -> pool.targets().stream().map(target -> new ConfiguredTarget(pool, target)))
                .filter(target -> BuiltInRegistries.ITEM.getOptional(target.target().item()).isPresent())
                .toList();
        if (targets.isEmpty()) {
            FunkysEnchants.LOGGER.error("Tainted mod config must provide at least one valid target item");
            return Optional.empty();
        }
        ConfiguredTarget configuredTarget = targets.get(random.nextInt(targets.size()));
        return generate(registryAccess, configuredTarget, random);
    }

    public static Optional<TaintedMod> generate(RegistryAccess registryAccess, ResourceLocation targetTag) {
        List<TaintedModSettings> settings = settings();

        List<ConfiguredTarget> targets = settings.stream()
                .flatMap(pool -> pool.targets().stream().map(target -> new ConfiguredTarget(pool, target)))
                .filter(target -> target.target().itemTag().equals(targetTag))
                .filter(target -> BuiltInRegistries.ITEM.getOptional(target.target().item()).isPresent())
                .toList();
        if (targets.isEmpty()) {
            FunkysEnchants.LOGGER.error("No valid tainted mod configuration found for target tag {}", targetTag);
            return Optional.empty();
        }
        RandomSource random = RandomSource.create();
        return generate(registryAccess, targets.get(random.nextInt(targets.size())), random);
    }

    private static Optional<TaintedMod> generate(
            RegistryAccess registryAccess,
            ConfiguredTarget configuredTarget,
            RandomSource random
    ) {
        TaintedModSettings pool = configuredTarget.settings();
        ItemStack targetItem = new ItemStack(BuiltInRegistries.ITEM.get(configuredTarget.target().item()));
        var enchantments = registryAccess.lookupOrThrow(Registries.ENCHANTMENT);
        List<TaintedMod.Trait> positive = chooseTraits(
                pool.positiveTraits(), FunkysConfig.TAINTED_MAX_POSITIVE.get(), enchantments, random, targetItem, false, Set.of());
        Set<net.minecraft.resources.ResourceKey<Enchantment>> positiveKeys = positive.stream()
                .map(TaintedMod.Trait::enchantment)
                .collect(Collectors.toSet());
        List<TaintedMod.Trait> negative = chooseTraits(
                pool.negativeTraits(), FunkysConfig.TAINTED_MAX_NEGATIVE.get(), enchantments, random, targetItem, true, positiveKeys);
        if (positive.isEmpty() || negative.isEmpty()) {
            FunkysEnchants.LOGGER.error("Tainted mod config must provide at least one valid positive and negative trait");
            return Optional.empty();
        }
        ResourceLocation targetTag = configuredTarget.target().itemTag();
        return Optional.of(new TaintedMod(targetTag, positive, negative,
                Optional.of(TaintedModNames.roll(targetTag, random))));
    }

    private static List<TaintedMod.Trait> chooseTraits(
            List<TaintedModSettings.TraitPoolEntry> pool,
            int maxCount,
            net.minecraft.core.HolderLookup.RegistryLookup<Enchantment> enchantments,
            RandomSource random,
            ItemStack targetItem,
            boolean allowCurses,
            Set<net.minecraft.resources.ResourceKey<Enchantment>> excluded
    ) {
        List<TaintedModSettings.TraitPoolEntry> eligible = new ArrayList<>();
        for (TaintedModSettings.TraitPoolEntry entry : pool) {
            var holder = enchantments.get(entry.enchantment());
            if (holder.isEmpty() || excluded.contains(entry.enchantment())
                    || !FunkysConfig.isModEnabled(entry.enchantment())) continue;
            if (!holder.get().value().isSupportedItem(targetItem)) continue;
            boolean curse = holder.get().is(EnchantmentTags.CURSE);
            if (!allowCurses && curse) continue;
            if (!allowCurses && holder.get().value().getMaxLevel() <= 1) continue;
            if (random.nextInt(100) < entry.chance()) {
                eligible.add(entry);
            }
        }
        if (eligible.isEmpty()) {
            for (TaintedModSettings.TraitPoolEntry entry : pool) {
                var holder = enchantments.get(entry.enchantment());
                if (entry.chance() > 0 && !excluded.contains(entry.enchantment()) && holder.isPresent()
                        && FunkysConfig.isModEnabled(entry.enchantment())
                        && holder.get().value().isSupportedItem(targetItem)
                        && (allowCurses || !holder.get().is(EnchantmentTags.CURSE))
                        && (allowCurses || holder.get().value().getMaxLevel() > 1)) {
                    eligible.add(entry);
                }
            }
        }
        if (eligible.isEmpty()) return List.of();

        int desiredCount = random.nextInt(Math.min(maxCount, eligible.size())) + 1;
        List<TaintedMod.Trait> result = new ArrayList<>(desiredCount);
        while (!eligible.isEmpty() && result.size() < desiredCount) {
            TaintedModSettings.TraitPoolEntry entry = eligible.remove(random.nextInt(eligible.size()));
            if (!allowCurses && result.stream().anyMatch(selected ->
                    isHardConflict(entry.enchantment(), selected.enchantment()))) continue;
            int level = entry.minLevel() + random.nextInt(entry.maxLevel() - entry.minLevel() + 1);
            result.add(new TaintedMod.Trait(entry.enchantment(), level));
        }
        return result;
    }

    private record ConfiguredTarget(TaintedModSettings settings, TaintedModSettings.Target target) {}

    private static boolean isHardConflict(
            net.minecraft.resources.ResourceKey<Enchantment> first,
            net.minecraft.resources.ResourceKey<Enchantment> second
    ) {
        return isPair(first, second, "fortune", "silk_touch");
    }

    private static boolean isPair(
            net.minecraft.resources.ResourceKey<Enchantment> first,
            net.minecraft.resources.ResourceKey<Enchantment> second,
            String one,
            String two
    ) {
        return first.location().getNamespace().equals("minecraft")
                && second.location().getNamespace().equals("minecraft")
                && ((first.location().getPath().equals(one) && second.location().getPath().equals(two))
                || (first.location().getPath().equals(two) && second.location().getPath().equals(one)));
    }

}
