package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchMenu;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ModdedGear {
    private ModdedGear() {}

    public static List<ItemStack> installedMods(ItemStack gear) {
        NonNullList<ItemStack> list = NonNullList.withSize(ModdingBenchMenu.MOD_SLOTS, ItemStack.EMPTY);
        gear.getOrDefault(ModdedEnchants.INSTALLED_MODS.get(), ItemContainerContents.EMPTY).copyInto(list);
        return list;
    }

    public static CatAuraLevels catAuraLevels(ItemStack gear) {
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            SpecialModType special = modStack.get(ModdedEnchants.SPECIAL_MOD.get());
            if (mod != null && (special == null || special == SpecialModType.CAT_AURA)
                    && mod.enchantment().equals(SpecialModType.CAT_AURA.enchantmentKey())) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted == null) continue;
            for (TaintedMod.Trait trait : tainted.positiveTraits()) {
                if (trait.enchantment().equals(SpecialModType.CAT_AURA.enchantmentKey())) {
                    positiveLevel += trait.level();
                }
            }
            for (TaintedMod.Trait trait : tainted.negativeTraits()) {
                if (trait.enchantment().equals(SpecialModType.CAT_AURA.enchantmentKey())) {
                    negativeLevel += trait.level();
                }
            }
        }
        return new CatAuraLevels(
                Math.max(0, positiveLevel - negativeLevel),
                Math.max(0, negativeLevel - positiveLevel));
    }

    public record CatAuraLevels(int positiveLevel, int negativeLevel) {}

    public static EnderEyesLevels enderEyesLevels(ItemStack gear) {
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            SpecialModType special = modStack.get(ModdedEnchants.SPECIAL_MOD.get());
            if (mod != null && (special == null || special == SpecialModType.ENDER_EYES)
                    && mod.enchantment().equals(SpecialModType.ENDER_EYES.enchantmentKey())) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted == null) continue;
            for (TaintedMod.Trait trait : tainted.positiveTraits()) {
                if (trait.enchantment().equals(SpecialModType.ENDER_EYES.enchantmentKey())) {
                    positiveLevel += trait.level();
                }
            }
            for (TaintedMod.Trait trait : tainted.negativeTraits()) {
                if (trait.enchantment().equals(SpecialModType.ENDER_EYES.enchantmentKey())) {
                    negativeLevel += trait.level();
                }
            }
        }
        return new EnderEyesLevels(
                Math.max(0, positiveLevel - negativeLevel),
                Math.max(0, negativeLevel - positiveLevel));
    }

    public record EnderEyesLevels(int positiveLevel, int negativeLevel) {}

    public static boolean hasNegativeEnderEyes(ItemStack gear) {
        return enderEyesLevels(gear).negativeLevel() > 0;
    }

    public static TranslationLevels translationLevels(ItemStack gear) {
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            SpecialModType special = modStack.get(ModdedEnchants.SPECIAL_MOD.get());
            if (mod != null && (special == null || special == SpecialModType.TRANSLATION)
                    && mod.enchantment().equals(SpecialModType.TRANSLATION.enchantmentKey())) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted == null) continue;
            for (TaintedMod.Trait trait : tainted.positiveTraits()) {
                if (trait.enchantment().equals(SpecialModType.TRANSLATION.enchantmentKey())) {
                    positiveLevel += trait.level();
                }
            }
            for (TaintedMod.Trait trait : tainted.negativeTraits()) {
                if (trait.enchantment().equals(SpecialModType.TRANSLATION.enchantmentKey())) {
                    negativeLevel += trait.level();
                }
            }
        }
        return new TranslationLevels(
                Math.max(0, positiveLevel - negativeLevel),
                Math.max(0, negativeLevel - positiveLevel));
    }

    public record TranslationLevels(int positiveLevel, int negativeLevel) {}

    public static boolean hasTranslation(ItemStack gear) {
        return translationLevels(gear).positiveLevel() > 0;
    }

    public static boolean hasNegativeTranslation(ItemStack gear) {
        return translationLevels(gear).negativeLevel() > 0;
    }

    /** Enchantment keys that came from mods on this stack. */
    public static Set<ResourceKey<Enchantment>> modKeys(ItemStack gear) {
        Set<ResourceKey<Enchantment>> keys = new HashSet<>();
        for (ItemStack s : installedMods(gear)) {
            EnchantMod m = s.get(ModdedEnchants.ENCHANT_MOD.get());
            if (m != null) keys.add(m.enchantment());
            TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted != null) {
                tainted.positiveTraits().forEach(trait -> keys.add(trait.enchantment()));
                tainted.negativeTraits().stream()
                        .filter(trait -> isSupportedCurse(trait.enchantment()))
                        .forEach(trait -> keys.add(trait.enchantment()));
            }
        }
        return keys;
    }

    private static boolean isSupportedCurse(ResourceKey<Enchantment> key) {
        return key.location().getNamespace().equals("minecraft")
                && (key.location().getPath().equals("binding_curse")
                || key.location().getPath().equals("vanishing_curse"));
    }

    public static void dropInstalledMods(ItemStack gear, net.minecraft.world.entity.LivingEntity entity) {
        if (entity.level().isClientSide) return;
        for (ItemStack mod : installedMods(gear)) {
            if (!mod.isEmpty()) {
                entity.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                        entity.level(), entity.getX(), entity.getY(), entity.getZ(), mod.copy()));
            }
        }
    }
}