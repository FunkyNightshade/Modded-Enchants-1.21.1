package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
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
 * everything else takes the highest tier any of its drops is listed under (the same drops JEI shows), and mods that
 * no drop lists count as {@link #COMMON}.
 */
public enum ModRarity {
    COMMON("common", 0.0F),
    EPIC("epic", 0.1F),
    LEGENDARY("legendary", 0.2F),
    CURSE("curse", 0.3F);

    private final String id;
    /** The value of the {@code moddedenchants:rarity} item property, which picks the texture. */
    private final float modelValue;

    ModRarity(String id, float modelValue) {
        this.id = id;
        this.modelValue = modelValue;
    }

    public float modelValue() {
        return modelValue;
    }

    /** Mods that no drop table lists (they come from trades, capture or elsewhere), with their rarity set by hand. */
    private static final Map<ResourceLocation, ModRarity> FIXED = Map.of(
            mod("mob_essence"), LEGENDARY,
            mod("phoenix"), LEGENDARY,
            mod("resurrection"), LEGENDARY,
            mod("icarus"), LEGENDARY,
            mod("sacrificial_pawn"), EPIC,
            mod("reaping"), COMMON,
            mod("light_footed"), COMMON,
            mod("tree_feller"), EPIC,
            mod("stowing"), EPIC);

    private static ResourceLocation mod(String path) {
        return ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, path);
    }

    private record Key(ResourceKey<Enchantment> enchantment, @Nullable SpecialModType special) {}

    // Rebuilt whenever the registries change (joining a different world or server)
    private static Map<Key, ModRarity> table = Map.of();
    private static Object tableRegistries;

    public static ModRarity of(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        EnchantMod mod = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return COMMON;
        if (ModdedGear.CURSES.contains(mod.enchantment())) return CURSE;
        ModRarity fixed = FIXED.get(mod.enchantment().location());
        if (fixed != null) return fixed;

        Map<Key, ModRarity> rarities = table(registries);
        SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());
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
    }

    private static synchronized Map<Key, ModRarity> table(@Nullable HolderLookup.Provider registries) {
        if (registries == null) return table;
        if (registries == tableRegistries) return table;

        Map<Key, ModRarity> built = new HashMap<>();
        List<ModDropInfo> drops = ModDropInfo.all(registries);
        for (ModDropInfo drop : drops) {
            ModRarity rarity = fromTier(drop.tier());
            if (rarity == null) continue;
            EnchantMod mod = drop.result().get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod == null) continue;
            Key key = new Key(mod.enchantment(), drop.result().get(ModdedEnchants.SPECIAL_MOD.get()));
            built.merge(key, rarity, (a, b) -> a.ordinal() >= b.ordinal() ? a : b);
        }
        table = built;
        tableRegistries = registries;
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
