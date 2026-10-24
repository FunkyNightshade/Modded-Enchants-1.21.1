package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.List;

public record TaintedMod(ResourceLocation targetTag, List<Trait> positiveTraits, List<Trait> negativeTraits) {
    public static final Codec<TaintedMod> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("target_tag").forGetter(TaintedMod::targetTag),
            Trait.CODEC.listOf().fieldOf("positive_traits").forGetter(TaintedMod::positiveTraits),
            Trait.CODEC.listOf().fieldOf("negative_traits").forGetter(TaintedMod::negativeTraits)
    ).apply(i, TaintedMod::new));

    public static final StreamCodec<ByteBuf, TaintedMod> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public TaintedMod {
        if (targetTag == null) throw new IllegalArgumentException("Tainted mod requires a target item tag");
        positiveTraits = List.copyOf(positiveTraits);
        negativeTraits = List.copyOf(negativeTraits);
        if (positiveTraits.isEmpty() || positiveTraits.size() > 3
                || negativeTraits.isEmpty() || negativeTraits.size() > 2) {
            throw new IllegalArgumentException("Tainted mods require 1-3 positive and 1-2 negative traits");
        }
    }

    public record Trait(ResourceKey<Enchantment> enchantment, int level) {
        public static final Codec<Trait> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(Registries.ENCHANTMENT).fieldOf("enchantment").forGetter(Trait::enchantment),
                Codec.intRange(1, 255).fieldOf("level").forGetter(Trait::level)
        ).apply(i, Trait::new));

    }
}
