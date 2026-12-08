package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A mod's rarity, used for its item texture and its order in the creative tab. Curses are always {@link #CURSE};
 * a mod the config lists (and any other mod's enchantment) takes the configured rarity; everything else takes the
 * highest tier any of its drops is listed under (the same drops JEI shows), and mods that no drop lists count as
 * {@link #COMMON}.
 */
public enum ModRarity {
    COMMON("common", 0.0F),
    EPIC("epic", 0.1F),
    LEGENDARY("legendary", 0.2F),
    CURSE("curse", 0.3F);

    private final String id;
    /** The value of the {@code funkysenchants:rarity} item property, which picks the texture. */
    private final float modelValue;

    ModRarity(String id, float modelValue) {
        this.id = id;
        this.modelValue = modelValue;
    }

    public float modelValue() {
        return modelValue;
    }

    public String id() {
        return id;
    }

    /**
     * The rarity the config sets for this enchantment's mod: its entry in the rarity list, or for another mod's
     * enchantment, the rarity set for those. Null for this mod's own mods that aren't listed (their drops decide).
     */
    @Nullable
    public static ModRarity configured(ResourceKey<Enchantment> enchantment) {
        ModRarity override = FunkysConfig.rarityOverride(enchantment);
        if (override != null) return override;
        return ModdedGear.isForeign(enchantment) ? FunkysConfig.otherModsRarity() : null;
    }

    private record Key(ResourceKey<Enchantment> enchantment, @Nullable SpecialModType special) {}

    // Rebuilt whenever the registries change (joining a different world or server)
    private static Map<Key, ModRarity> table = Map.of();
    private static Object tableRegistries;
    private static int tableConfigVersion = -1;

    public static ModRarity of(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null) return COMMON;
        if (ModdedGear.CURSES.contains(mod.enchantment())) return CURSE;
        ModRarity configured = configured(mod.enchantment());
        if (configured != null) return configured;

        Map<Key, ModRarity> rarities = table(registries);
        SpecialModType special = stack.get(FunkysEnchants.SPECIAL_MOD.get());
        ModRarity rarity = rarities.get(new Key(mod.enchantment(), special));
        if (rarity != null) return rarity;
        // Custom special mods are the only form of their enchantment, and some drops leave the special type unset
        if (special != null && special.hasCustomEnchantment()) {
            rarity = rarities.get(new Key(mod.enchantment(), null));
            if (rarity != null) return rarity;
        }
        return COMMON;
    }

    /** Drops the cached table, for when the drops it's built from change. */
    static synchronized void invalidate() {
        table = Map.of();
        tableRegistries = null;
        tableConfigVersion = -1;
    }

    private static synchronized Map<Key, ModRarity> table(@Nullable HolderLookup.Provider registries) {
        if (registries == null) return table;
        if (registries == tableRegistries && tableConfigVersion == FunkysConfig.version()) return table;

        Map<Key, ModRarity> built = new HashMap<>();
        List<ModDropInfo> drops = ModDropInfo.everyDrop(registries);
        for (ModDropInfo drop : drops) {
            ModRarity rarity = fromTier(drop.tier());
            if (rarity == null) continue;
            EnchantMod mod = drop.result().get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod == null) continue;
            Key key = new Key(mod.enchantment(), drop.result().get(FunkysEnchants.SPECIAL_MOD.get()));
            built.merge(key, rarity, (a, b) -> a.ordinal() >= b.ordinal() ? a : b);
        }
        table = built;
        tableRegistries = registries;
        tableConfigVersion = FunkysConfig.version();
        return table;
    }

    @Nullable
    private static ModRarity fromTier(String tier) {
        for (ModRarity rarity : values()) {
            if (rarity.id.equals(tier)) return rarity;
        }
        return null;
    }
}
