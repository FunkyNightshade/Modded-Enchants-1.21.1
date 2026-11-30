package net.funky_nightshade.moddedenchants;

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

public record ModSettings(ResourceKey<Enchantment> enchantment, int maxLevel, int drain, int drainPerLevel, List<ResourceKey<Enchantment>> incompatible, List<String> description, List<Overlay> overlays, String perLevel) {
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
            Codec.STRING.optionalFieldOf("per_level", "").forGetter(ModSettings::perLevel)
    ).apply(i, ModSettings::new));

    public static final StreamCodec<ByteBuf, ModSettings> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    /** The card's description: {@code description}, then what each level adds, if the mod has more than one. */
    public List<String> withPerLevel(List<String> description) {
        if (perLevel.isEmpty() || maxLevel <= 1) return description;
        List<String> lines = new java.util.ArrayList<>(description);
        lines.add("Per level: " + perLevel);
        return lines;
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