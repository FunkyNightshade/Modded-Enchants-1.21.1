package net.funky_nightshade.funkysenchants;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public class TaintedModSettingsManager extends SimpleJsonResourceReloadListener {
    private static List<TaintedModSettings> settings = List.of();

    public TaintedModSettingsManager() {
        super(new Gson(), "tainted_mods");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, TaintedModSettings> result = new HashMap<>();
        files.forEach((id, json) ->
                TaintedModSettings.CODEC.parse(JsonOps.INSTANCE, json)
                        .resultOrPartial(error -> FunkysEnchants.LOGGER.error("Bad tainted_mods file {}: {}", id, error))
                        .ifPresent(settings -> result.put(id, settings)));
        settings = List.copyOf(result.values());
    }

    public static Optional<TaintedMod> generate(RegistryAccess registryAccess) {
        if (settings.isEmpty()) return Optional.empty();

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
        if (settings.isEmpty()) return Optional.empty();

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
                pool.positiveTraits(), 3, enchantments, random, targetItem, false, Set.of());
        Set<net.minecraft.resources.ResourceKey<Enchantment>> positiveKeys = positive.stream()
                .map(TaintedMod.Trait::enchantment)
                .collect(Collectors.toSet());
        List<TaintedMod.Trait> negative = chooseTraits(
                pool.negativeTraits(), 2, enchantments, random, targetItem, true, positiveKeys);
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
            if (holder.isEmpty() || excluded.contains(entry.enchantment())) continue;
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
