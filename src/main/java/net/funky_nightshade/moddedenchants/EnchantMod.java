package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;

public record EnchantMod(ResourceKey<Enchantment> enchantment, int level) {
    public static final Codec<EnchantMod> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.ENCHANTMENT).fieldOf("enchantment").forGetter(EnchantMod::enchantment),
            Codec.intRange(1, 255).optionalFieldOf("level", 1).forGetter(EnchantMod::level)
    ).apply(i, EnchantMod::new));

    public static final StreamCodec<ByteBuf, EnchantMod> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.ENCHANTMENT), EnchantMod::enchantment,
            ByteBufCodecs.VAR_INT, EnchantMod::level,
            EnchantMod::new);

    public EnchantMod withLevel(int level) {
        return new EnchantMod(enchantment, level);
    }
}