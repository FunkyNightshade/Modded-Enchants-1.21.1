package net.funky_nightshade.funkysenchants;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Mods, cards and traits ask for an enchantment's name by the lang key its id gives ("enchantment.<namespace>.<path>",
 * and that plus ".desc" for its description). Not every mod names its enchantments under that key: some ship no lang
 * file and name them only through the fallback in the enchantment's description (Enchanty), and some keep their
 * enchantments in folders but name them without the folder ("enchantplus:armor/fury" is "enchantment.enchantplus.fury",
 * Neo Enchant+). Where the lang files have nothing under the id's key, the client's language answers it here (see the
 * ClientLanguage mixin) with the enchantment's real name or description, its fallback, or the id tidied up.
 */
public final class EnchantmentNameFallback {
    private static final String PREFIX = "enchantment.";
    private static final String DESC = ".desc";

    // The id's key -> the enchantment, for the registry it was built from
    private static Registry<Enchantment> indexed;
    private static Map<String, Holder.Reference<Enchantment>> byIdKey = Map.of();
    // Set while answering, so looking up the real key can't come back here for the same key
    private static final ThreadLocal<Boolean> ANSWERING = ThreadLocal.withInitial(() -> false);

    private EnchantmentNameFallback() {}

    /** The text for an enchantment's id key (name or ".desc") that has no translation, or null if there's none. */
    @Nullable
    public static String name(String key) {
        if (!key.startsWith(PREFIX) || ANSWERING.get()) return null;
        boolean description = key.endsWith(DESC);
        String idKey = description ? key.substring(0, key.length() - DESC.length()) : key;
        Holder.Reference<Enchantment> enchantment = lookup(idKey);
        if (enchantment == null) return null;

        String realKey = null;
        String fallback = null;
        if (enchantment.value().description().getContents() instanceof TranslatableContents contents) {
            realKey = contents.getKey();
            fallback = contents.getFallback();
        }
        ANSWERING.set(true);
        try {
            Language language = Language.getInstance();
            if (description) {
                // Only a description the mod really has, under its real name's key
                if (realKey == null || realKey.equals(idKey) || !language.has(realKey + DESC)) return null;
                return language.getOrDefault(realKey + DESC);
            }
            if (realKey != null && !realKey.equals(idKey) && language.has(realKey)) {
                return language.getOrDefault(realKey);
            }
            if (fallback != null) return fallback;
            String path = enchantment.key().location().getPath();
            return tidy(path.substring(path.lastIndexOf('/') + 1));
        } finally {
            ANSWERING.set(false);
        }
    }

    @Nullable
    private static Holder.Reference<Enchantment> lookup(String idKey) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        Registry<Enchantment> registry = level.registryAccess().registry(Registries.ENCHANTMENT).orElse(null);
        if (registry == null) return null;
        if (registry != indexed) {
            Map<String, Holder.Reference<Enchantment>> index = new HashMap<>();
            registry.holders().forEach(holder ->
                    index.put(Util.makeDescriptionId("enchantment", holder.key().location()), holder));
            byIdKey = index;
            indexed = registry;
        }
        return byIdKey.get(idKey);
    }

    private static String tidy(String path) {
        StringBuilder name = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }
}
