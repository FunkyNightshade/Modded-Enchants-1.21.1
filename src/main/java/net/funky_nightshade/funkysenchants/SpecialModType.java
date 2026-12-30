package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;

/**
 * Extra behaviour for some of this mod's mods, looked up by their enchantment. They are ordinary mods in every other way:
 * a mod of the enchantment is the mod, with nothing else marking it.
 */
public enum SpecialModType {
    // Each stack raises Sharpness / Lure on the gear. A new stack sets the timer to 15 seconds (30 for Lucky Lure);
    // each time it runs out one stack goes and it starts again
    COMBAT_SHARPENING("berserkers_edge", "funkysenchants:berserkers_edge", "minecraft:sharpness", 5, 300),
    LUCKY_LURE("lucky_lure", "funkysenchants:lucky_lure", "minecraft:lure", 3, 600),
    CAT_AURA("cat_aura", "funkysenchants:cat_aura", null, 5, 0),
    ENDER_EYES("ender_eyes", "funkysenchants:ender_eyes", null, 1, 0),
    TRANSLATION("translation", "funkysenchants:translation", null, 1, 0),
    SPECTRAL_STRIDE("spectral_stride", "funkysenchants:spectral_stride", null, 3, 0),
    SPIDER_LEGS("spider_legs", "funkysenchants:spider_legs", null, 1, 0),
    ICARUS("icarus", "funkysenchants:icarus", null, 1, 0);

    /** For the old special mod item component, which is still registered so items saved with it load. */
    public static final Codec<SpecialModType> CODEC = Codec.STRING.xmap(SpecialModType::valueOf, Enum::name);

    private final String id;
    private final String enchantment;
    private final String stackedEnchantment;
    private final int maxLevel;
    private final int durationTicks;

    SpecialModType(String id, String enchantment, String stackedEnchantment, int maxLevel, int durationTicks) {
        this.id = id;
        this.enchantment = enchantment;
        this.stackedEnchantment = stackedEnchantment;
        this.maxLevel = maxLevel;
        this.durationTicks = durationTicks;
    }

    /** The one with this enchantment, if any. */
    @Nullable
    public static SpecialModType of(ResourceKey<Enchantment> enchantment) {
        for (SpecialModType type : values()) {
            if (type.enchantmentKey().equals(enchantment)) return type;
        }
        return null;
    }

    /** The one this mod stack is a mod of, if any. */
    @Nullable
    public static SpecialModType of(ItemStack mod) {
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        return enchantMod == null ? null : of(enchantMod.enchantment());
    }

    public String id() {
        return id;
    }

    /** The mod's enchantment. */
    public ResourceKey<Enchantment> enchantmentKey() {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(enchantment));
    }

    /** The enchantment a timed mod's stacks raise: Sharpness for Berserker's Edge, Lure for Lucky Lure. */
    public ResourceKey<Enchantment> stackedEnchantmentKey() {
        if (stackedEnchantment == null) throw new IllegalStateException(id + " has no stacks");
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(stackedEnchantment));
    }

    public int maxLevel() {
        return maxLevel;
    }

    /** Stacks held: level + 1 for Berserker's Edge (2 to 6), level + 2 for Lucky Lure (3 to 5). */
    public int maxStacks(int level) {
        int base = this == COMBAT_SHARPENING ? 1 : 2;
        return Math.min(base + Math.max(0, level), maxLevel + base);
    }

    /** How long until a stack goes, in ticks: from the config for each, at least a tick. */
    public int durationTicks() {
        int configured = switch (this) {
            case COMBAT_SHARPENING -> FunkysConfig.TUNING_BERSERKERS_EDGE_STACK_DURATION.get();
            case LUCKY_LURE -> FunkysConfig.TUNING_LUCKY_LURE_STACK_DURATION.get();
            default -> durationTicks;
        };
        return Math.max(1, configured);
    }

    public boolean isTimed() {
        return durationTicks > 0;
    }

    public int radius(int level) {
        if (this != CAT_AURA) {
            throw new IllegalStateException("Only Cat Aura has a radius");
        }
        return level <= 0 ? 0 : 4 + Math.min(level, maxLevel) * 2;
    }
}
