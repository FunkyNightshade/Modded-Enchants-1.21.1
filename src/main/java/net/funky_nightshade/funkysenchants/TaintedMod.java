package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.List;
import java.util.Optional;

/**
 * A tainted mod's rolled traits, the items it goes on, and its name (rolled with the traits; see TaintedModNames),
 * which mods from before names existed don't have.
 */
public record TaintedMod(ResourceLocation targetTag, List<Trait> positiveTraits, List<Trait> negativeTraits,
                         Optional<Component> name) {
    public static final Codec<TaintedMod> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("target_tag").forGetter(TaintedMod::targetTag),
            // Sizes checked here as well as in the constructor, so bad data (a typed /give) is an error, not a crash
            Trait.CODEC.listOf(1, 3).fieldOf("positive_traits").forGetter(TaintedMod::positiveTraits),
            Trait.CODEC.listOf(1, 2).fieldOf("negative_traits").forGetter(TaintedMod::negativeTraits),
            ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(TaintedMod::name)
    ).apply(i, TaintedMod::new));

    public static final StreamCodec<ByteBuf, TaintedMod> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public TaintedMod {
        if (targetTag == null) throw new IllegalArgumentException("Tainted mod requires a target item tag");
        positiveTraits = List.copyOf(positiveTraits);
        negativeTraits = List.copyOf(negativeTraits);
        if (name == null) name = Optional.empty();
        if (positiveTraits.isEmpty() || positiveTraits.size() > 3
                || negativeTraits.isEmpty() || negativeTraits.size() > 2) {
            throw new IllegalArgumentException("Tainted mods require 1-3 positive and 1-2 negative traits");
        }
    }

    /** Its name, or just "Tainted Mod" for one rolled before names existed. */
    public Component title() {
        return name.orElseGet(() -> Component.translatable("item.funkysenchants.tainted_mod"));
    }

    public record Trait(ResourceKey<Enchantment> enchantment, int level) {
        public static final Codec<Trait> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(Registries.ENCHANTMENT).fieldOf("enchantment").forGetter(Trait::enchantment),
                Codec.intRange(1, 255).fieldOf("level").forGetter(Trait::level)
        ).apply(i, Trait::new));

    }
}
