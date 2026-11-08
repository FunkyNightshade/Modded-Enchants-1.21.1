package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchMenu;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ModdedGear {
    public static final List<ResourceKey<Enchantment>> CURSES = List.of(
            curse("minecraft:binding_curse"),
            curse("minecraft:vanishing_curse"),
            curse("moddedenchants:curse_of_clumsiness"),
            curse("moddedenchants:curse_of_disorientation"),
            curse("moddedenchants:curse_of_encumberment"),
            curse("moddedenchants:curse_of_gluttony"),
            curse("moddedenchants:curse_of_hostility"),
            curse("moddedenchants:curse_of_duplication"),
            curse("moddedenchants:curse_of_affiliation"),
            curse("moddedenchants:curse_of_buoyancy"));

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

    private static final ResourceKey<Enchantment> HOMING_KEY =
            ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath("moddedenchants", "homing"));

    /**
     * The level a regular (non-special) mod enchantment actually works at: regular mods and positive tainted traits,
     * minus negative tainted traits. Matches the level the bench puts on the item, so a negative trait lower than
     * the installed mod weakens it instead of being ignored.
     */
    public static int netLevel(ItemStack gear, ResourceKey<Enchantment> enchantment) {
        int[] levels = rawLevels(gear, enchantment);
        return Math.max(0, levels[0] - levels[1]);
    }

    /** {positive, negative} levels of an enchantment from regular mods and tainted traits. */
    private static int[] rawLevels(ItemStack gear, ResourceKey<Enchantment> enchantment) {
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod != null && !modStack.has(ModdedEnchants.SPECIAL_MOD.get()) && mod.enchantment().equals(enchantment)) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted == null) continue;
            for (TaintedMod.Trait trait : tainted.positiveTraits()) {
                if (trait.enchantment().equals(enchantment)) positiveLevel += trait.level();
            }
            for (TaintedMod.Trait trait : tainted.negativeTraits()) {
                if (trait.enchantment().equals(enchantment)) negativeLevel += trait.level();
            }
        }
        return new int[] {positiveLevel, negativeLevel};
    }

    /** Homing levels after positive and negative cancel each other out, like Translation. */
    public static HomingLevels homingLevels(ItemStack gear) {
        int[] levels = rawLevels(gear, HOMING_KEY);
        return new HomingLevels(
                Math.max(0, levels[0] - levels[1]),
                Math.max(0, levels[1] - levels[0]));
    }

    public record HomingLevels(int positiveLevel, int negativeLevel) {}

    private static final ResourceKey<Enchantment> IMBIBITION_KEY =
            ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath("moddedenchants", "imbibition"));

    /** Raw Imbibition levels from regular mods and tainted traits. Unlike the others, these don't cancel by level. */
    public static ImbibitionLevels imbibitionLevels(ItemStack gear) {
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod != null && !modStack.has(ModdedEnchants.SPECIAL_MOD.get()) && mod.enchantment().equals(IMBIBITION_KEY)) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted == null) continue;
            for (TaintedMod.Trait trait : tainted.positiveTraits()) {
                if (trait.enchantment().equals(IMBIBITION_KEY)) positiveLevel += trait.level();
            }
            for (TaintedMod.Trait trait : tainted.negativeTraits()) {
                if (trait.enchantment().equals(IMBIBITION_KEY)) negativeLevel += trait.level();
            }
        }
        return new ImbibitionLevels(positiveLevel, negativeLevel);
    }

    public record ImbibitionLevels(int positiveLevel, int negativeLevel) {
        /** Positive Imbibition with no negative on the same helmet. */
        public boolean positive() {
            return positiveLevel > 0 && negativeLevel == 0;
        }

        /** Negative Imbibition with no positive on the same helmet. */
        public boolean negative() {
            return negativeLevel > 0 && positiveLevel == 0;
        }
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
        // A Curse of Affiliation mod picks its mob as it's made, so it's fixed before it ever reaches gear
        net.funky_nightshade.moddedenchants.CurseOfAffiliationEffect.assignIfNeeded(
                mod, net.minecraft.util.RandomSource.create());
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
        return stack.is(Items.ENCHANTED_BOOK) || !unmoddedEnchantments(stack).isEmpty();
    }

    /** The enchantments on this stack, with levels, that its installed mods don't account for. */
    public static Map<Holder<Enchantment>, Integer> unmoddedEnchantments(ItemStack stack) {
        ItemEnchantments enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        if (enchantments.isEmpty()) return Map.of();

        Set<ResourceKey<Enchantment>> allowed = modKeys(stack);
        for (ItemStack s : installedMods(stack)) {
            TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted != null) {
                tainted.negativeTraits().forEach(trait -> allowed.add(trait.enchantment()));
            }
        }
        Map<Holder<Enchantment>, Integer> unmodded = new LinkedHashMap<>();
        for (var entry : enchantments.entrySet()) {
            if (!entry.getKey().unwrapKey().map(allowed::contains).orElse(false)) {
                unmodded.put(entry.getKey(), entry.getIntValue());
            }
        }
        return unmodded;
    }

    /** A mod stack that grants this enchantment: a curse mod, a special mod, or a regular one. */
    public static ItemStack modFor(ResourceKey<Enchantment> enchantment, int level) {
        if (CURSES.contains(enchantment)) return curseMod(enchantment);
        ItemStack mod = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(enchantment, Math.clamp(level, 1, 255)));
        for (SpecialModType type : SpecialModType.values()) {
            if (type.hasCustomEnchantment() && type.enchantmentKey().equals(enchantment)) {
                mod.set(ModdedEnchants.SPECIAL_MOD.get(), type);
            }
        }
        return mod;
    }

    /**
     * Turns enchantments the installed mods don't account for into installed mods, so gear enchanted by
     * /enchant or vanilla loot plays by the mod rules. Regular enchantments take the first empty unbound
     * slot; curses take any empty slot and bind it, like every other curse. Whatever doesn't fit is taken
     * off the item.
     *
     * @return true if every enchantment found a slot
     */
    public static boolean installUnmoddedEnchantments(ItemStack gear, HolderLookup.RegistryLookup<Enchantment> lookup) {
        if (gear.isEmpty() || gear.is(Items.ENCHANTED_BOOK)) return true;
        Map<Holder<Enchantment>, Integer> unmodded = unmoddedEnchantments(gear);
        if (unmodded.isEmpty()) return true;

        List<ItemStack> before = installedMods(gear);
        List<ItemStack> after = new ArrayList<>(before);
        List<Integer> curseSlots = new ArrayList<>();
        Set<ResourceKey<Enchantment>> overflow = new HashSet<>();
        unmodded.forEach((holder, level) -> {
            ResourceKey<Enchantment> key = holder.unwrapKey().orElse(null);
            if (key == null) return;
            boolean curse = CURSES.contains(key);
            int slot = -1;
            for (int i = 0; i < after.size() && slot < 0; i++) {
                if (after.get(i).isEmpty() && (curse || !isSlotBound(gear, i))) slot = i;
            }
            if (slot < 0) {
                overflow.add(key);
                return;
            }
            after.set(slot, modFor(key, level));
            if (curse) curseSlots.add(slot);
        });

        if (!overflow.isEmpty()) {
            EnchantmentHelper.updateEnchantments(gear, mutable ->
                    mutable.removeIf(holder -> holder.unwrapKey().map(overflow::contains).orElse(false)));
        }
        if (overflow.size() < unmodded.size()) {
            ModdingBenchMenu.applyMods(gear, before, after, lookup);
            curseSlots.forEach(slot -> setSlotBound(gear, slot, true));
        }
        return overflow.isEmpty();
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