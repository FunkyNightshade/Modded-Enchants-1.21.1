package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;

public record TimedModStacks(List<Long> combatSharpening, List<Long> luckyLure) {
    private static final Codec<List<Long>> TIMER_CODEC = Codec.LONG.listOf();
    public static final Codec<TimedModStacks> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            TIMER_CODEC.optionalFieldOf("combat_sharpening", List.of()).forGetter(TimedModStacks::combatSharpening),
            TIMER_CODEC.optionalFieldOf("lucky_lure", List.of()).forGetter(TimedModStacks::luckyLure)
    ).apply(instance, TimedModStacks::new));
    public static final StreamCodec<ByteBuf, TimedModStacks> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public TimedModStacks {
        combatSharpening = List.copyOf(combatSharpening);
        luckyLure = List.copyOf(luckyLure);
    }

    public List<Long> timers(SpecialModType type) {
        return switch (type) {
            case COMBAT_SHARPENING -> combatSharpening;
            case LUCKY_LURE -> luckyLure;
            case CAT_AURA, ENDER_EYES, TRANSLATION, INDOMITABLE_PLANARITY, SPIDER_LEGS, ICARUS -> List.of();
        };
    }

    public TimedModStacks withTimers(SpecialModType type, List<Long> timers) {
        return switch (type) {
            case COMBAT_SHARPENING -> new TimedModStacks(timers, luckyLure);
            case LUCKY_LURE -> new TimedModStacks(combatSharpening, timers);
            case CAT_AURA, ENDER_EYES, TRANSLATION, INDOMITABLE_PLANARITY, SPIDER_LEGS, ICARUS ->
                    throw new IllegalArgumentException(type.id() + " does not use timers");
        };
    }

    public boolean isEmpty() {
        return combatSharpening.isEmpty() && luckyLure.isEmpty();
    }
}
