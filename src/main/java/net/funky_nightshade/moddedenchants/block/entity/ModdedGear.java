package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchMenu;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ModdedGear {
    public static final List<ResourceKey<Enchantment>> CURSES = List.of(
            curse("minecraft:binding_curse"),
            curse("minecraft:vanishing_curse"),
            curse("moddedenchants:curse_of_clumsiness"),
            curse("moddedenchants:curse_of_disorientation"),
            curse("moddedenchants:curse_of_encumberment"),
            curse("moddedenchants:curse_of_gluttony"),
            curse("moddedenchants:curse_of_hostility"));

    private ModdedGear() {}

    private static ResourceKey<Enchantment> curse(String id) {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(id));
    }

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
                        .filter(trait -> CURSES.contains(trait.enchantment()))
                        .forEach(trait -> keys.add(trait.enchantment()));
            }
        }
        return keys;
    }

    public static boolean isSlotBound(ItemStack gear, int slot) {
        return (gear.getOrDefault(ModdedEnchants.BOUND_MOD_SLOTS.get(), 0) >>> slot & 1) != 0;
    }

    public static void setSlotBound(ItemStack gear, int slot, boolean bound) {
        int packed = gear.getOrDefault(ModdedEnchants.BOUND_MOD_SLOTS.get(), 0);
        int updated = bound ? packed | 1 << slot : packed & ~(1 << slot);
        if (updated == 0) gear.remove(ModdedEnchants.BOUND_MOD_SLOTS.get());
        else gear.set(ModdedEnchants.BOUND_MOD_SLOTS.get(), updated);
    }

    /** Armor, tools and weapons: anything with durability that can normally be enchanted. */
    public static boolean isCursable(ItemStack stack) {
        return stack.isDamageableItem() && stack.getItem().getEnchantmentValue() > 0;
    }

    public static ItemStack curseMod(ResourceKey<Enchantment> curse) {
        ItemStack mod = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(curse, 1));
        return mod;
    }

    /** A curse can go in any slot except one that's both bound and filled. */
    public static boolean hasSlotForCurse(ItemStack gear) {
        List<ItemStack> mods = installedMods(gear);
        for (int slot = 0; slot < mods.size(); slot++) {
            if (mods.get(slot).isEmpty() || !isSlotBound(gear, slot)) return true;
        }
        return false;
    }

    public static boolean hasBoundMod(ItemStack gear) {
        List<ItemStack> mods = installedMods(gear);
        for (int slot = 0; slot < mods.size(); slot++) {
            if (isSlotBound(gear, slot) && !mods.get(slot).isEmpty()) return true;
        }
        return false;
    }

    /** True for enchanted books and for anything with an enchantment its installed mods don't account for. */
    public static boolean hasUnmoddedEnchantments(ItemStack stack) {
        if (stack.is(Items.ENCHANTED_BOOK)) return true;
        ItemEnchantments enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        if (enchantments.isEmpty()) return false;

        Set<ResourceKey<Enchantment>> allowed = modKeys(stack);
        for (ItemStack s : installedMods(stack)) {
            TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted != null) {
                tainted.negativeTraits().forEach(trait -> allowed.add(trait.enchantment()));
            }
        }
        return enchantments.keySet().stream()
                .anyMatch(holder -> !holder.unwrapKey().map(allowed::contains).orElse(false));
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