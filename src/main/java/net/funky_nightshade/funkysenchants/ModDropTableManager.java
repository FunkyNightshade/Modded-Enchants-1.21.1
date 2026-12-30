package net.funky_nightshade.funkysenchants;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lets data packs add mod drops to the built-in tiers, so another mod's enchantments can drop without code changes.
 * Reads {@code data/<namespace>/mod_drops/*.json}, each file adding to one tier:
 * <pre>{@code
 * {
 *   "tier": "epic",
 *   "drops": [
 *     { "mob": "minecraft:zombie", "enchantment": "othermod:frenzy", "chance": 0.02 },
 *     { "loot": "chests/simple_dungeon", "enchantment": "othermod:frenzy" }
 *   ]
 * }
 * }</pre>
 * {@code mob} is an entity id, {@code loot} is part of a loot table path (it matches every table whose path contains
 * it), and {@code chance} is optional, defaulting to the tier's own chance from the config (its chest chance for tables
 * under chests/).
 */
public class ModDropTableManager extends SimpleJsonResourceReloadListener {
    private record Entry(Optional<String> mob, Optional<String> loot, ResourceLocation enchantment,
                         Optional<Float> chance) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("mob").forGetter(Entry::mob),
                Codec.STRING.optionalFieldOf("loot").forGetter(Entry::loot),
                ResourceLocation.CODEC.fieldOf("enchantment").forGetter(Entry::enchantment),
                Codec.floatRange(0.0F, 1.0F).optionalFieldOf("chance").forGetter(Entry::chance)
        ).apply(i, Entry::new));
    }

    private record TableFile(String tier, List<Entry> drops) {
        static final Codec<TableFile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("tier").forGetter(TableFile::tier),
                Entry.CODEC.listOf().fieldOf("drops").forGetter(TableFile::drops)
        ).apply(i, TableFile::new));
    }

    private static final List<String> TIERS = List.of("common", "epic", "legendary");
    private static volatile Map<String, List<ModDropTier.Drop>> extraDrops = Map.of();
    // The files as loaded, sent to players so their client has the same drops (see ModDataSyncPayload)
    private static volatile Map<ResourceLocation, JsonElement> files = Map.of();

    public ModDropTableManager() {
        super(new Gson(), "mod_drops");
    }

    /** The drops data packs add to this tier. */
    static List<ModDropTier.Drop> extraDrops(String tier) {
        return extraDrops.getOrDefault(tier, List.of());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        load(files);
    }

    static Map<ResourceLocation, JsonElement> files() {
        return files;
    }

    /** Parses the files into the extra drops. The server does this on reload, and clients with the server's files. */
    static void load(Map<ResourceLocation, JsonElement> files) {
        ModDropTableManager.files = Map.copyOf(files);
        Map<String, List<ModDropTier.Drop>> result = new HashMap<>();
        files.forEach((id, json) -> TableFile.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(error -> FunkysEnchants.LOGGER.error("Bad mod_drops file {}: {}", id, error))
                .ifPresent(file -> {
                    if (!TIERS.contains(file.tier())) {
                        FunkysEnchants.LOGGER.error("Bad mod_drops file {}: unknown tier '{}', expected one of {}",
                                id, file.tier(), TIERS);
                        return;
                    }
                    for (Entry entry : file.drops()) {
                        if (entry.mob().isPresent() == entry.loot().isPresent()) {
                            FunkysEnchants.LOGGER.error("Bad mod_drops file {}: a drop of {} needs exactly one of "
                                    + "'mob' or 'loot'", id, entry.enchantment());
                            continue;
                        }
                        boolean fromMob = entry.mob().isPresent();
                        result.computeIfAbsent(file.tier(), tier -> new ArrayList<>()).add(new ModDropTier.Drop(
                                fromMob ? entry.mob().get() : entry.loot().get(),
                                fromMob ? ModDropTier.SourceType.MOB : ModDropTier.SourceType.LOOT_TABLE,
                                entry.enchantment(), entry.chance().orElse(-1.0F)));
                    }
                }));
        result.replaceAll((tier, drops) -> List.copyOf(drops));
        extraDrops = Map.copyOf(result);
        // Rarities come from the drops, so they have to be worked out again
        ModRarity.invalidate();
    }
}
