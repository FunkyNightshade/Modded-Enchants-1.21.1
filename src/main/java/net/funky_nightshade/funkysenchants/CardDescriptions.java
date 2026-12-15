package net.funky_nightshade.funkysenchants;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * This mod's enchantments' book descriptions (the "enchantment.funkysenchants.<name>.desc" lang keys that Enchantment
 * Descriptions and similar mods show) come from their mod cards' descriptions, so the two always say the same thing.
 * The client's language answers them through this (see the ClientLanguage mixin) when the lang files don't.
 */
public final class CardDescriptions {
    private static final String PREFIX = "enchantment." + FunkysEnchants.MODID + ".";
    private static final String SUFFIX = ".desc";
    /** Set while a card looks up its enchantment's own book description, which mustn't be its own text back. */
    private static final ThreadLocal<Boolean> READING_BOOK = ThreadLocal.withInitial(() -> false);

    private CardDescriptions() {}

    /** The card's description for this lang key, as one line, or null if it's not one of ours (or the card has none). */
    @Nullable
    public static String describe(String key) {
        if (!key.startsWith(PREFIX) || !key.endsWith(SUFFIX) || READING_BOOK.get()) return null;
        String name = key.substring(PREFIX.length(), key.length() - SUFFIX.length());
        ResourceLocation id = ResourceLocation.tryBuild(FunkysEnchants.MODID, name);
        if (id == null) return null;
        List<String> lines = ModSettingsManager.get(ResourceKey.create(Registries.ENCHANTMENT, id)).description();
        if (lines.isEmpty()) return null;
        return String.join(" ", lines);
    }

    /** Runs a card's lookup of its enchantment's book description without these standing in for one. */
    static <T> T readingBook(Supplier<T> lookup) {
        boolean was = READING_BOOK.get();
        READING_BOOK.set(true);
        try {
            return lookup.get();
        } finally {
            READING_BOOK.set(was);
        }
    }
}