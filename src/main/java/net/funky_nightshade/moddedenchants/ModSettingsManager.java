package net.funky_nightshade.moddedenchants;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ModSettingsManager extends SimpleJsonResourceReloadListener {
    private static Map<ResourceKey<Enchantment>, ModSettings> settings = Map.of();

    public ModSettingsManager() {
        super(new Gson(), "enchant_mods"); // reads data/<namespace>/enchant_tokens/*.json
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceKey<Enchantment>, ModSettings> result = new HashMap<>();
        files.forEach((id, json) ->
                ModSettings.CODEC.parse(JsonOps.INSTANCE, json)
                        .resultOrPartial(err -> ModdedEnchants.LOGGER.error("Bad enchant_mods file {}: {}", id, err))
                        .ifPresent(s -> result.put(s.enchantment(), s)));
        settings = Map.copyOf(result);
    }

    public static boolean areIncompatible(ResourceKey<Enchantment> a, ResourceKey<Enchantment> b) {
        return get(a).incompatible().contains(b) || get(b).incompatible().contains(a);
    }

    /*
    Example rejection code:

    ItemEnchantments existing = target.getEnchantments();
    boolean conflict = existing.keySet().stream().anyMatch(holder ->
        holder.unwrapKey().map(k -> ModSettingsManager.areIncompatible(k, token.enchantment())).orElse(false));
    if (conflict) { /* reject the combination */ //}



    public static ModSettings get(ResourceKey<Enchantment> key) {
        // No file: the same defaults a file that leaves every field out gets
        return settings.getOrDefault(key, new ModSettings(key, 0, ModSettings.DEFAULT_DRAIN,
                ModSettings.DEFAULT_DRAIN_PER_LEVEL, List.of(), List.of(), List.of()));
    }
}