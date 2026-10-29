package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

public enum SpecialModType {
    COMBAT_SHARPENING("berserkers_edge", "sharpness", 4, 900),
    LUCKY_LURE("lucky_lure", "lure", 3, 1200),
    CAT_AURA("cat_aura", "moddedenchants:cat_aura", 5, 0),
    ENDER_EYES("ender_eyes", "moddedenchants:ender_eyes", 1, 0),
    TRANSLATION("translation", "moddedenchants:translation", 1, 0),
    INDOMITABLE_PLANARITY("indomitable_planarity", "moddedenchants:indomitable_planarity", 3, 0),
    SPIDER_LEGS("spider_legs", "moddedenchants:spider_legs", 1, 0),
    ICARUS("icarus", "moddedenchants:icarus", 1, 0);

    public static final Codec<SpecialModType> CODEC = Codec.STRING.xmap(SpecialModType::valueOf, Enum::name);

    private final String id;
    private final String enchantment;
    private final int maxLevel;
    private final int durationTicks;

    SpecialModType(String id, String enchantment, int maxLevel, int durationTicks) {
        this.id = id;
        this.enchantment = enchantment;
        this.maxLevel = maxLevel;
        this.durationTicks = durationTicks;
    }

    public String id() {
        return id;
    }

    public ResourceKey<Enchantment> enchantmentKey() {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(enchantment));
    }

    public int maxLevel() {
        return maxLevel;
    }

    public int maxStacks(int level) {
        return Math.min(2 + Math.max(0, level), maxLevel + 2);
    }

    public int durationTicks() {
        return durationTicks;
    }

    public boolean isTimed() {
        return durationTicks > 0;
    }

    public boolean hasCustomEnchantment() {
        return this == CAT_AURA || this == ENDER_EYES || this == TRANSLATION
                || this == INDOMITABLE_PLANARITY || this == SPIDER_LEGS || this == ICARUS;
    }

    public int radius(int level) {
        if (this != CAT_AURA) {
            throw new IllegalStateException("Only Cat Aura has a radius");
        }
        return level <= 0 ? 0 : 4 + Math.min(level, maxLevel) * 2;
    }

    public String translationKey() {
        return "item.moddedenchants.special_mod." + id;
    }
}
