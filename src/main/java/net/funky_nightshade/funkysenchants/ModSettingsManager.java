package net.funky_nightshade.funkysenchants;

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
    private static volatile Map<ResourceKey<Enchantment>, ModSettings> settings = Map.of();
    // The files as loaded, sent to players so their client has the same settings (see ModDataSyncPayload)
    private static volatile Map<ResourceLocation, JsonElement> files = Map.of();

    public ModSettingsManager() {
        super(new Gson(), "enchant_mods"); // reads data/<namespace>/enchant_tokens/*.json
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        load(files);
    }

    static Map<ResourceLocation, JsonElement> files() {
        return files;
    }

    /** Parses the files into the settings. The server does this on reload, and clients with the server's files. */
    static void load(Map<ResourceLocation, JsonElement> files) {
        ModSettingsManager.files = Map.copyOf(files);
        Map<ResourceKey<Enchantment>, ModSettings> result = new HashMap<>();
        files.forEach((id, json) ->
                ModSettings.CODEC.parse(JsonOps.INSTANCE, json)
                        .resultOrPartial(err -> FunkysEnchants.LOGGER.error("Bad enchant_mods file {}: {}", id, err))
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
        ModSettings found = settings.getOrDefault(key, new ModSettings(key, 0, ModSettings.DEFAULT_DRAIN,
                ModSettings.DEFAULT_DRAIN_PER_LEVEL, List.of(), List.of(), List.of(), ""));
        // This mod's own mods (vanilla enchantments' included) take their drain from the config
        return FunkysConfig.withConfiguredDrain(found);
    }
}