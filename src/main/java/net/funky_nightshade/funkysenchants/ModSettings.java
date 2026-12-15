package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.List;

public record ModSettings(ResourceKey<Enchantment> enchantment, int maxLevel, int drain, int drainPerLevel, List<ResourceKey<Enchantment>> incompatible, List<String> description, List<Overlay> overlays, String perLevel, boolean bookDescription) {
    /** Point drain for a mod whose settings file leaves it out, or that has no settings file at all. */
    public static final int DEFAULT_DRAIN = 8;
    public static final int DEFAULT_DRAIN_PER_LEVEL = 2;

    public static final Codec<ModSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.ENCHANTMENT).fieldOf("enchantment").forGetter(ModSettings::enchantment),
            Codec.intRange(0, 255).optionalFieldOf("max_level", 0).forGetter(ModSettings::maxLevel),
            Codec.INT.optionalFieldOf("drain", DEFAULT_DRAIN).forGetter(ModSettings::drain),
            Codec.INT.optionalFieldOf("drainPerLevel", DEFAULT_DRAIN_PER_LEVEL).forGetter(ModSettings::drainPerLevel),
            ResourceKey.codec(Registries.ENCHANTMENT).listOf().optionalFieldOf("incompatible", List.of()).forGetter(ModSettings::incompatible),
            Codec.STRING.listOf().optionalFieldOf("description", List.of()).forGetter(ModSettings::description),
            Overlay.CODEC.listOf().optionalFieldOf("overlays", List.of()).forGetter(ModSettings::overlays),
            // A curt line on what each level adds, shown on the card (e.g. "+1 max loot item")
            Codec.STRING.optionalFieldOf("per_level", "").forGetter(ModSettings::perLevel),
            // Whether the card may show the enchantment's own book description (see cardDescription)
            Codec.BOOL.optionalFieldOf("book_description", true).forGetter(ModSettings::bookDescription)
    ).apply(i, ModSettings::new));

    public ModSettings(ResourceKey<Enchantment> enchantment, int maxLevel, int drain, int drainPerLevel,
                       List<ResourceKey<Enchantment>> incompatible, List<String> description, List<Overlay> overlays,
                       String perLevel) {
        this(enchantment, maxLevel, drain, drainPerLevel, incompatible, description, overlays, perLevel, true);
    }

    public static final StreamCodec<ByteBuf, ModSettings> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    /** The card's description: {@code description}, then what each level adds, if the mod has more than one. */
    public List<String> withPerLevel(List<String> description) {
        description = cardDescription(description);
        if (perLevel.isEmpty() || maxLevel <= 1) return description;
        List<String> lines = new java.util.ArrayList<>(description);
        lines.add("Per level: " + perLevel);
        return lines;
    }

    /**
     * Picks between the description written for the mod and the enchantment's own book description: the book's by
     * default, this mod's when the config prefers it, and whichever one isn't empty either way.
     */
    private List<String> cardDescription(List<String> written) {
        List<String> book = bookDescription ? bookText() : List.of();
        if (book.isEmpty()) return written;
        if (written.isEmpty() || !FunkysConfig.PREFER_WRITTEN_DESCRIPTIONS.get()) return book;
        return written;
    }

    /**
     * The enchantment's book description, under "enchantment.<namespace>.<name>.desc": the key Enchantment
     * Descriptions shows on books, which it fills in for vanilla and many mods, and which enchantment mods often ship
     * themselves. Empty if the language has none, as on a server, which never draws cards.
     */
    private List<String> bookText() {
        String key = net.minecraft.Util.makeDescriptionId("enchantment", enchantment.location()) + ".desc";
        net.minecraft.locale.Language language = net.minecraft.locale.Language.getInstance();
        // Only a real book description: not this card's own text, which stands in for one on this mod's enchantments
        return CardDescriptions.readingBook(() -> language.has(key) ? List.of(language.getOrDefault(key)) : List.of());
    }

    public record Overlay(ResourceLocation texture, int minLevel, int x, int y, int width, int height) {
        public static final Codec<Overlay> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("texture").forGetter(Overlay::texture),
                Codec.INT.optionalFieldOf("min_level", 1).forGetter(Overlay::minLevel),
                Codec.INT.optionalFieldOf("x", 0).forGetter(Overlay::x),
                Codec.INT.optionalFieldOf("y", 0).forGetter(Overlay::y),
                Codec.INT.fieldOf("width").forGetter(Overlay::width),
                Codec.INT.fieldOf("height").forGetter(Overlay::height)
        ).apply(i, Overlay::new));
    }

}