package net.funky_nightshade.funkysenchants;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The enchantments other mods add, found by looking through their jars' data folders as the game starts (the
 * enchantment registry is data-driven and doesn't exist yet when the config is built), so each can have its own switch
 * under "Mods (on/off)", in a section named after the mod that adds it.
 */
public final class OtherModEnchantments {
    private static final Set<String> SKIPPED = Set.of("minecraft", FunkysEnchants.MODID, "neoforge", "c");

    // Namespace -> its enchantments, sorted
    private static Map<String, List<ResourceLocation>> found;
    // Namespace -> the name of the mod it comes from
    private static final Map<String, String> MOD_NAMES = new LinkedHashMap<>();
    // Every enchantment the scanned jars put in the #minecraft:curse tag
    private static final Set<ResourceLocation> CURSES = new java.util.HashSet<>();
    // The config key a switch is under -> its enchantment, for its title
    private static final Map<String, ResourceLocation> BY_CONFIG_KEY = new LinkedHashMap<>();

    private OtherModEnchantments() {}

    /** Every other mod's enchantments, by namespace. */
    public static synchronized Map<String, List<ResourceLocation>> all() {
        if (found != null) return found;
        Map<String, java.util.TreeSet<ResourceLocation>> scan = new TreeMap<>();
        try {
            for (var fileInfo : FMLLoader.getLoadingModList().getModFiles()) {
                IModFile file = fileInfo.getFile();
                String modName = file.getModInfos().stream().findFirst().map(IModInfo::getDisplayName).orElse(null);
                if (file.getModInfos().stream().anyMatch(info -> SKIPPED.contains(info.getModId()))) continue;
                Path data = file.findResource("data");
                if (!Files.isDirectory(data)) continue;
                readCurses(data.resolve("minecraft/tags/enchantment/curse.json"));
                try (Stream<Path> namespaces = Files.list(data)) {
                    for (Path namespaceDir : namespaces.toList()) {
                        String namespace = namespaceDir.getFileName().toString().replace("/", "");
                        if (SKIPPED.contains(namespace)) continue;
                        Path enchantments = namespaceDir.resolve("enchantment");
                        if (!Files.isDirectory(enchantments)) continue;
                        try (Stream<Path> files = Files.walk(enchantments)) {
                            files.filter(path -> path.toString().endsWith(".json")).forEach(path -> {
                                String relative = enchantments.relativize(path).toString().replace('\\', '/');
                                ResourceLocation id = ResourceLocation.tryBuild(namespace,
                                        relative.substring(0, relative.length() - ".json".length()));
                                if (id == null) return;
                                scan.computeIfAbsent(namespace, n -> new java.util.TreeSet<>()).add(id);
                                if (modName != null) MOD_NAMES.putIfAbsent(namespace, modName);
                            });
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            FunkysEnchants.LOGGER.warn("Couldn't look for other mods' enchantments", e);
        }
        Map<String, List<ResourceLocation>> result = new LinkedHashMap<>();
        scan.forEach((namespace, ids) -> result.put(namespace, List.copyOf(ids)));
        found = result;
        return found;
    }

    /** Whether a jar puts this enchantment in the curse tag, as far as the files show before the game loads tags. */
    public static boolean isCurse(ResourceLocation id) {
        all();
        return CURSES.contains(id);
    }

    private static void readCurses(Path tag) {
        if (!Files.isRegularFile(tag)) return;
        try (var reader = Files.newBufferedReader(tag)) {
            var values = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("values");
            if (values == null) return;
            for (var value : values) {
                String text = value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString();
                if (text.startsWith("#")) continue;
                ResourceLocation id = ResourceLocation.tryParse(text);
                if (id != null) CURSES.add(id);
            }
        } catch (IOException | RuntimeException ignored) {
            // An unreadable tag: its curses just drain like other enchantments by default
        }
    }

    /** The key an enchantment's switch goes under in its section: its path, folders joined by "_". */
    public static String configKey(ResourceLocation id) {
        String key = id.getPath().replace('/', '_').replace('.', '_');
        BY_CONFIG_KEY.putIfAbsent(key, id);
        return key;
    }

    /**
     * A title for a config entry another mod's enchantments brought: its section (the mod's name) or its switch (the
     * enchantment's name), for a "funkysenchants.configuration.<key>" lang key the lang files have nothing under.
     */
    @Nullable
    public static String configTitle(String langKey, java.util.function.Function<String, String> translate) {
        String prefix = FunkysEnchants.MODID + ".configuration.";
        if (!langKey.startsWith(prefix)) return null;
        String key = langKey.substring(prefix.length());
        String modName = MOD_NAMES.get(key);
        if (modName != null) return modName;
        ResourceLocation id = BY_CONFIG_KEY.get(key);
        if (id == null) return null;
        String path = id.getPath();
        String last = path.substring(path.lastIndexOf('/') + 1);
        for (String nameKey : List.of("enchantment." + id.getNamespace() + "." + last,
                net.minecraft.Util.makeDescriptionId("enchantment", id))) {
            String name = translate.apply(nameKey);
            if (name != null) return name;
        }
        StringBuilder name = new StringBuilder();
        for (String word : last.split("_")) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }
}
