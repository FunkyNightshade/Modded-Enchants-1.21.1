package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.List;

public record TaintedModSettings(List<Target> targets, List<TraitPoolEntry> positiveTraits, List<TraitPoolEntry> negativeTraits) {
    public static final Codec<TaintedModSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Target.CODEC.listOf().fieldOf("targets").forGetter(TaintedModSettings::targets),
            TraitPoolEntry.CODEC.listOf().fieldOf("positive_traits").forGetter(TaintedModSettings::positiveTraits),
            TraitPoolEntry.CODEC.listOf().fieldOf("negative_traits").forGetter(TaintedModSettings::negativeTraits)
    ).apply(i, TaintedModSettings::new));

    public TaintedModSettings {
        targets = List.copyOf(targets);
        positiveTraits = List.copyOf(positiveTraits);
        negativeTraits = List.copyOf(negativeTraits);
    }

    public record Target(String id, ResourceLocation item, ResourceLocation itemTag) {
        public static final Codec<Target> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Target::id),
                ResourceLocation.CODEC.fieldOf("item").forGetter(Target::item),
                ResourceLocation.CODEC.fieldOf("item_tag").forGetter(Target::itemTag)
        ).apply(i, Target::new));
    }

    public record TraitPoolEntry(ResourceKey<Enchantment> enchantment, int minLevel, int maxLevel, int chance) {
        public static final Codec<TraitPoolEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(Registries.ENCHANTMENT).fieldOf("enchantment").forGetter(TraitPoolEntry::enchantment),
                Codec.intRange(1, 255).optionalFieldOf("min_level", 1).forGetter(TraitPoolEntry::minLevel),
                Codec.intRange(1, 255).optionalFieldOf("max_level", 1).forGetter(TraitPoolEntry::maxLevel),
                Codec.intRange(0, 100).optionalFieldOf("chance", 100).forGetter(TraitPoolEntry::chance)
        ).apply(i, TraitPoolEntry::new));

        public TraitPoolEntry {
            if (minLevel > maxLevel) {
                throw new IllegalArgumentException("min_level cannot exceed max_level");
            }
        }
    }
}
