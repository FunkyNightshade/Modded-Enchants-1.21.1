package net.funky_nightshade.funkysenchants.block.entity;

import net.funky_nightshade.funkysenchants.FunkysConfig;
import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.SpecialModType;
import net.funky_nightshade.funkysenchants.TaintedMod;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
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
    /** This mod's own curses and vanilla's. Other mods' curses join them through the curse tag (see {@link #isCurse}). */
    public static final List<ResourceKey<Enchantment>> BUILT_IN_CURSES = List.of(
            curse("minecraft:binding_curse"),
            curse("minecraft:vanishing_curse"),
            curse("funkysenchants:curse_of_clumsiness"),
            curse("funkysenchants:curse_of_disorientation"),
            curse("funkysenchants:curse_of_encumberment"),
            curse("funkysenchants:curse_of_gluttony"),
            curse("funkysenchants:curse_of_hostility"),
            curse("funkysenchants:curse_of_duplication"),
            curse("funkysenchants:curse_of_affiliation"),
            curse("funkysenchants:curse_of_buoyancy"),
            curse("funkysenchants:curse_of_deconstruction"),
            curse("funkysenchants:curse_of_magnetism"),
            curse("funkysenchants:curse_of_eviction"),
            curse("funkysenchants:curse_of_disorder"));

    // Every enchantment in the #minecraft:curse tag, refreshed whenever tags load (on both sides)
    private static volatile Set<ResourceKey<Enchantment>> taggedCurses = Set.of();

    /** Remembers the curse tag's contents, so curses can be told apart without registry access. */
    public static void onTagsUpdated(net.neoforged.neoforge.event.TagsUpdatedEvent event) {
        Set<ResourceKey<Enchantment>> keys = new HashSet<>();
        event.getRegistryAccess().lookup(Registries.ENCHANTMENT).flatMap(lookup ->
                        lookup.get(net.minecraft.tags.EnchantmentTags.CURSE))
                .ifPresent(tag -> tag.forEach(holder -> holder.unwrapKey().ifPresent(keys::add)));
        taggedCurses = Set.copyOf(keys);
    }

    /**
     * Whether this enchantment is a curse: one of the built-in ones, or another mod's curse (anything in the curse tag)
     * when the config takes those in.
     */
    public static boolean isCurse(ResourceKey<Enchantment> enchantment) {
        return BUILT_IN_CURSES.contains(enchantment)
                || FunkysConfig.OTHER_MODS_CURSES.get() && taggedCurses.contains(enchantment);
    }

    /**
     * The curses the cursing mechanic picks from (Potions of Cursing, cursing arrows, the dragon's cursed fireballs and
     * cursed loot): every curse, minus any the config leaves out.
     */
    public static List<ResourceKey<Enchantment>> activeCurses() {
        List<ResourceKey<Enchantment>> curses = new ArrayList<>(BUILT_IN_CURSES);
        if (FunkysConfig.OTHER_MODS_CURSES.get()) {
            taggedCurses.stream().filter(key -> !BUILT_IN_CURSES.contains(key))
                    .sorted(java.util.Comparator.comparing(key -> key.location().toString()))
                    .forEach(curses::add);
        }
        List<ResourceLocation> excluded = FunkysConfig.EXCLUDED_CURSES.get();
        curses.removeIf(key -> excluded.contains(key.location()));
        return curses;
    }

    /** The only enchantments wolf armor can carry. Vanilla doesn't let wolf armor be enchanted at all. */
    public static final Set<ResourceKey<Enchantment>> WOLF_ARMOR_ENCHANTMENTS = Set.of(
            curse("minecraft:thorns"),
            curse("minecraft:protection"),
            curse("minecraft:unbreaking"),
            curse("minecraft:mending"),
            curse("minecraft:frost_walker"),
            curse("funkysenchants:reconstruction"),
            curse("funkysenchants:phoenix"),
            curse("funkysenchants:resurrection"),
            curse("funkysenchants:backstabber"),
            curse("funkysenchants:sacrificial_pawn"),
            curse("funkysenchants:loyal_retriever"),
            curse("funkysenchants:endbound"),
            curse("minecraft:vanishing_curse"),
            curse("minecraft:binding_curse"),
            curse("funkysenchants:curse_of_affiliation"),
            curse("funkysenchants:curse_of_disorientation"),
            curse("funkysenchants:curse_of_duplication"),
            curse("funkysenchants:curse_of_hostility"));

    /**
     * The only enchantments horse armor can carry: wolf armor's, minus Loyal Retriever (horses can't carry items)
     * and the durability mods (Unbreaking, Mending, Reconstruction), since horse armor never wears out. Plus the two
     * horse-only mods, and Endbound (the armor goes to the owner's ender chest when the horse dies). The bite mods
     * (Backstabber, Duplication, Affiliation) work on a Protective Steed's kicks.
     */
    public static final Set<ResourceKey<Enchantment>> HORSE_ARMOR_ENCHANTMENTS = Set.of(
            curse("minecraft:thorns"),
            curse("minecraft:protection"),
            curse("minecraft:frost_walker"),
            curse("funkysenchants:phoenix"),
            curse("funkysenchants:resurrection"),
            curse("funkysenchants:backstabber"),
            curse("funkysenchants:sacrificial_pawn"),
            curse("funkysenchants:equine_tether"),
            curse("funkysenchants:protective_steed"),
            curse("funkysenchants:endbound"),
            curse("minecraft:vanishing_curse"),
            curse("minecraft:binding_curse"),
            curse("funkysenchants:curse_of_affiliation"),
            curse("funkysenchants:curse_of_disorientation"),
            curse("funkysenchants:curse_of_duplication"),
            curse("funkysenchants:curse_of_hostility"));

    private ModdedGear() {}

    // Also used for the non-curse keys above: it only builds a key
    private static ResourceKey<Enchantment> curse(String id) {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(id));
    }

    /**
     * Whether this enchantment can go on this gear. Wolf armor takes exactly {@link #WOLF_ARMOR_ENCHANTMENTS} and
     * horse armor {@link #HORSE_ARMOR_ENCHANTMENTS}; everything else follows the enchantment's own supported items,
     * plus Thorns on shields.
     */
    public static boolean supports(Holder<Enchantment> enchantment, ItemStack gear) {
        if (net.funky_nightshade.funkysenchants.ArmoredPets.isWolfArmor(gear)) {
            return enchantment.unwrapKey().map(WOLF_ARMOR_ENCHANTMENTS::contains).orElse(false);
        }
        if (net.funky_nightshade.funkysenchants.ArmoredPets.isHorseArmor(gear)) {
            return enchantment.unwrapKey().map(HORSE_ARMOR_ENCHANTMENTS::contains).orElse(false);
        }
        // Thorns goes on shields as well as armor (see ShieldRetaliationEffect)
        if (enchantment.is(net.minecraft.world.item.enchantment.Enchantments.THORNS)
                && gear.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)) return true;
        if (enchantment.value().isSupportedItem(gear)) return true;
        // Another mod's take on a vanilla item (its own elytra, shield, bow...) takes what the vanilla one does
        ItemStack standIn = vanillaStandIn(gear);
        return !standIn.isEmpty() && enchantment.value().isSupportedItem(standIn);
    }

    /** Whether this is an elytra: the vanilla one, or another mod's built on it. */
    public static boolean isElytra(ItemStack gear) {
        return gear.getItem() instanceof net.minecraft.world.item.ElytraItem;
    }

    /**
     * The vanilla item another mod's gear stands in for, going by what it's built on or tagged as (a modded bow is
     * a bow), or empty if it's vanilla already or nothing like one. Swords, tools and armor need none: other mods put
     * theirs in the vanilla tags the mods already go by.
     */
    public static ItemStack vanillaStandIn(ItemStack gear) {
        net.minecraft.world.item.Item item = gear.getItem();
        if (isElytra(gear)) return new ItemStack(Items.ELYTRA);
        if (gear.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)
                || gear.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_SHIELD)) return new ItemStack(Items.SHIELD);
        if (item instanceof net.minecraft.world.item.CrossbowItem
                || gear.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_CROSSBOW)) return new ItemStack(Items.CROSSBOW);
        if (item instanceof net.minecraft.world.item.BowItem
                || gear.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_BOW)) return new ItemStack(Items.BOW);
        if (item instanceof net.minecraft.world.item.TridentItem
                || gear.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_SPEAR)) return new ItemStack(Items.TRIDENT);
        if (item instanceof net.minecraft.world.item.FishingRodItem
                || gear.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_FISHING_ROD)) return new ItemStack(Items.FISHING_ROD);
        if (item instanceof net.minecraft.world.item.MaceItem
                || gear.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_MACE)) return new ItemStack(Items.MACE);
        if (item instanceof net.minecraft.world.item.BlockItem block
                && block.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock) return new ItemStack(Items.SHULKER_BOX);
        return ItemStack.EMPTY;
    }

    /**
     * The gear whose mods count for this attacker's melee hits: the main hand, or the body armor for a wolf (which
     * fights with its teeth) or a horse (which kicks).
     */
    public static ItemStack attackGear(net.minecraft.world.entity.LivingEntity attacker) {
        if (net.funky_nightshade.funkysenchants.ArmoredPets.isArmoredPetType(attacker)) {
            return net.funky_nightshade.funkysenchants.ArmoredPets.armorOf(attacker);
        }
        return attacker.getMainHandItem();
    }

    public static List<ItemStack> installedMods(ItemStack gear) {
        return installedMods(gear, ModdingBenchMenu.modSlots());
    }

    /**
     * The gear's mods slot by slot, at least {@code slots} long. Mods stored past that (put in while the config gave
     * gear more slots) are kept on the end: they stay installed and working, just out of the bench's reach.
     */
    public static List<ItemStack> installedMods(ItemStack gear, int slots) {
        ItemContainerContents stored = gear.getOrDefault(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.EMPTY);
        int last = -1;
        for (int i = 0; i < stored.getSlots(); i++) {
            if (!stored.getStackInSlot(i).isEmpty()) last = i;
        }
        NonNullList<ItemStack> list = NonNullList.withSize(Math.max(slots, last + 1), ItemStack.EMPTY);
        stored.copyInto(list);
        return list;
    }

    public static CatAuraLevels catAuraLevels(ItemStack gear) {
        if (!FunkysConfig.isModEnabled(SpecialModType.CAT_AURA.enchantmentKey())) return new CatAuraLevels(0, 0);
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            SpecialModType special = modStack.get(FunkysEnchants.SPECIAL_MOD.get());
            if (mod != null && (special == null || special == SpecialModType.CAT_AURA)
                    && mod.enchantment().equals(SpecialModType.CAT_AURA.enchantmentKey())) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(FunkysEnchants.TAINTED_MOD.get());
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
        if (!FunkysConfig.isModEnabled(SpecialModType.ENDER_EYES.enchantmentKey())) return new EnderEyesLevels(0, 0);
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            SpecialModType special = modStack.get(FunkysEnchants.SPECIAL_MOD.get());
            if (mod != null && (special == null || special == SpecialModType.ENDER_EYES)
                    && mod.enchantment().equals(SpecialModType.ENDER_EYES.enchantmentKey())) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(FunkysEnchants.TAINTED_MOD.get());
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
        if (!FunkysConfig.isModEnabled(SpecialModType.TRANSLATION.enchantmentKey())) return new TranslationLevels(0, 0);
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            SpecialModType special = modStack.get(FunkysEnchants.SPECIAL_MOD.get());
            if (mod != null && (special == null || special == SpecialModType.TRANSLATION)
                    && mod.enchantment().equals(SpecialModType.TRANSLATION.enchantmentKey())) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(FunkysEnchants.TAINTED_MOD.get());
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
            ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath("funkysenchants", "homing"));

    /**
     * The level a regular (non-special) mod enchantment actually works at: regular mods and positive tainted traits,
     * minus negative tainted traits. Matches the level the bench puts on the item, so a negative trait lower than
     * the installed mod weakens it instead of being ignored.
     */
    public static int netLevel(ItemStack gear, ResourceKey<Enchantment> enchantment) {
        int[] levels = rawLevels(gear, enchantment);
        return Math.max(0, levels[0] - levels[1]);
    }

    /** How far negative tainted traits of this enchantment outweigh its positive levels, or 0 if they don't. */
    public static int negativeExcess(ItemStack gear, ResourceKey<Enchantment> enchantment) {
        int[] levels = rawLevels(gear, enchantment);
        return Math.max(0, levels[1] - levels[0]);
    }

    /** {positive, negative} levels of an enchantment from regular mods and tainted traits. */
    private static int[] rawLevels(ItemStack gear, ResourceKey<Enchantment> enchantment) {
        // A mod switched off in the config does nothing, wherever it sits
        if (!FunkysConfig.isModEnabled(enchantment)) return new int[] {0, 0};
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod != null && !modStack.has(FunkysEnchants.SPECIAL_MOD.get()) && mod.enchantment().equals(enchantment)) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(FunkysEnchants.TAINTED_MOD.get());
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
            ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath("funkysenchants", "imbibition"));

    /** Raw Imbibition levels from regular mods and tainted traits. Unlike the others, these don't cancel by level. */
    public static ImbibitionLevels imbibitionLevels(ItemStack gear) {
        if (!FunkysConfig.isModEnabled(IMBIBITION_KEY)) return new ImbibitionLevels(0, 0);
        int positiveLevel = 0;
        int negativeLevel = 0;
        for (ItemStack modStack : installedMods(gear)) {
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod != null && !modStack.has(FunkysEnchants.SPECIAL_MOD.get()) && mod.enchantment().equals(IMBIBITION_KEY)) {
                positiveLevel += mod.level();
            }
            TaintedMod tainted = modStack.get(FunkysEnchants.TAINTED_MOD.get());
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
            EnchantMod m = s.get(FunkysEnchants.ENCHANT_MOD.get());
            if (m != null) keys.add(m.enchantment());
            TaintedMod tainted = s.get(FunkysEnchants.TAINTED_MOD.get());
            if (tainted != null) {
                tainted.positiveTraits().forEach(trait -> keys.add(trait.enchantment()));
                tainted.negativeTraits().stream()
                        .filter(trait -> isCurse(trait.enchantment()))
                        .forEach(trait -> keys.add(trait.enchantment()));
            }
        }
        keys.removeIf(key -> !FunkysConfig.isModEnabled(key));
        return keys;
    }

    /** Removes the first installed mod for {@code enchantment} and its enchantment. Returns false if none was found. */
    public static boolean consumeMod(ItemStack gear, ResourceKey<Enchantment> enchantment) {
        List<ItemStack> mods = installedMods(gear);
        for (int slot = 0; slot < mods.size(); slot++) {
            EnchantMod mod = mods.get(slot).get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod != null && mod.enchantment().equals(enchantment)) {
                mods.set(slot, ItemStack.EMPTY);
                gear.set(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(mods));
                EnchantmentHelper.updateEnchantments(gear, mutable ->
                        mutable.removeIf(holder -> holder.is(enchantment)));
                return true;
            }
        }
        return false;
    }

    public static boolean isSlotBound(ItemStack gear, int slot) {
        return (gear.getOrDefault(FunkysEnchants.BOUND_MOD_SLOTS.get(), 0) >>> slot & 1) != 0;
    }

    public static void setSlotBound(ItemStack gear, int slot, boolean bound) {
        int packed = gear.getOrDefault(FunkysEnchants.BOUND_MOD_SLOTS.get(), 0);
        int updated = bound ? packed | 1 << slot : packed & ~(1 << slot);
        if (updated == 0) gear.remove(FunkysEnchants.BOUND_MOD_SLOTS.get());
        else gear.set(FunkysEnchants.BOUND_MOD_SLOTS.get(), updated);
    }

    /**
     * Armor, tools and weapons: anything with durability that can normally be enchanted, plus horse armor and shulker
     * boxes (Curse of Eviction).
     */
    public static boolean isCursable(ItemStack stack) {
        return stack.isDamageableItem() && stack.getItem().getEnchantmentValue() > 0
                || net.funky_nightshade.funkysenchants.ArmoredPets.isHorseArmor(stack) || isShulkerBox(stack);
    }

    public static ItemStack curseMod(ResourceKey<Enchantment> curse) {
        ItemStack mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(curse, 1));
        // A Curse of Affiliation mod picks its mob as it's made, so it's fixed before it ever reaches gear
        net.funky_nightshade.funkysenchants.CurseOfAffiliationEffect.assignIfNeeded(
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
            TaintedMod tainted = s.get(FunkysEnchants.TAINTED_MOD.get());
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
        if (isCurse(enchantment)) return curseMod(enchantment);
        ItemStack mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(enchantment, Math.clamp(level, 1, 255)));
        for (SpecialModType type : SpecialModType.values()) {
            if (type.hasCustomEnchantment() && type.enchantmentKey().equals(enchantment)) {
                mod.set(FunkysEnchants.SPECIAL_MOD.get(), type);
            }
        }
        return mod;
    }

    /**
     * Whether the stack is gear that can hold mods: anything with durability that isn't a mod itself, horse armor, or a
     * shulker box (for Capacity and Endbound).
     */
    public static boolean isModdable(ItemStack stack) {
        return (stack.isDamageableItem() || net.funky_nightshade.funkysenchants.ArmoredPets.isHorseArmor(stack)
                || isShulkerBox(stack))
                && !stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())
                && !stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get());
    }

    /** A shulker box of any colour (or another mod's, if it's built on vanilla's). */
    public static boolean isShulkerBox(ItemStack stack) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem blockItem
                && blockItem.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock;
    }

    /** Enchantments added by mods other than vanilla and this one. */
    public static boolean isForeign(ResourceKey<Enchantment> enchantment) {
        String namespace = enchantment.location().getNamespace();
        return !namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) && !namespace.equals(FunkysEnchants.MODID);
    }

    /** {@link #installUnmoddedEnchantments(ItemStack, HolderLookup.RegistryLookup, boolean, java.util.function.Predicate)}
     *  for every enchantment, binding nothing, curses included, as /enchant does. */
    public static boolean installUnmoddedEnchantments(ItemStack gear, HolderLookup.RegistryLookup<Enchantment> lookup) {
        return installUnmoddedEnchantments(gear, lookup, false, false, key -> true);
    }

    /** As below, with curses bound or not as the config says for found curses. */
    public static boolean installUnmoddedEnchantments(ItemStack gear, HolderLookup.RegistryLookup<Enchantment> lookup,
                                                      boolean bindAll,
                                                      java.util.function.Predicate<ResourceKey<Enchantment>> which) {
        return installUnmoddedEnchantments(gear, lookup, bindAll, FunkysConfig.BIND_FOUND_CURSES.get(), which);
    }

    /**
     * Turns enchantments the installed mods don't account for into installed mods, so gear enchanted by
     * /enchant or loot plays by the mod rules. Curses take any empty slot and bind it when {@code bindCurses} is set
     * (the config's choice for found curses; /enchant binds nothing). Regular enchantments do the same when {@code bindAll} is set, which is
     * how enchantments that came on an item are kept: as part of it, not as mods to take off. Otherwise they take the
     * first empty unbound slot. Callers decide {@code bindAll} from the config that covers them.
     * Whatever doesn't fit is taken off the item.
     *
     * @param which only enchantments this accepts are installed; the rest are left as they are
     * @return true if every enchantment found a slot
     */
    public static boolean installUnmoddedEnchantments(ItemStack gear, HolderLookup.RegistryLookup<Enchantment> lookup,
                                                      boolean bindAll, boolean bindCurses,
                                                      java.util.function.Predicate<ResourceKey<Enchantment>> which) {
        if (gear.isEmpty() || gear.is(Items.ENCHANTED_BOOK)) return true;
        Map<Holder<Enchantment>, Integer> unmodded = new LinkedHashMap<>(unmoddedEnchantments(gear));
        unmodded.keySet().removeIf(holder -> holder.unwrapKey().map(which.negate()::test).orElse(true));
        if (unmodded.isEmpty()) return true;

        List<ItemStack> before = installedMods(gear);
        List<ItemStack> after = new ArrayList<>(before);
        List<Integer> boundSlots = new ArrayList<>();
        Set<ResourceKey<Enchantment>> overflow = new HashSet<>();
        unmodded.forEach((holder, level) -> {
            ResourceKey<Enchantment> key = holder.unwrapKey().orElse(null);
            if (key == null) return;
            boolean curse = isCurse(key);
            boolean bind = curse ? bindCurses : bindAll;
            int slot = -1;
            // Only the slots the bench shows: one past them would be a mod nobody could reach
            for (int i = 0; i < Math.min(after.size(), ModdingBenchMenu.modSlots()) && slot < 0; i++) {
                if (after.get(i).isEmpty() && (bind || !isSlotBound(gear, i))) slot = i;
            }
            if (slot < 0) {
                overflow.add(key);
                return;
            }
            after.set(slot, modFor(key, level));
            if (bind) boundSlots.add(slot);
        });

        if (!overflow.isEmpty()) {
            EnchantmentHelper.updateEnchantments(gear, mutable ->
                    mutable.removeIf(holder -> holder.unwrapKey().map(overflow::contains).orElse(false)));
        }
        if (overflow.size() < unmodded.size()) {
            ModdingBenchMenu.applyMods(gear, before, after, lookup);
            boundSlots.forEach(slot -> setSlotBound(gear, slot, true));
        }
        return overflow.isEmpty();
    }

    /** For gear that was destroyed: drops its mods where the entity stands. */
    public static void dropInstalledMods(ItemStack gear, net.minecraft.world.entity.Entity entity) {
        dropInstalledMods(gear, entity.level(), entity.getX(), entity.getY(), entity.getZ());
    }

    /** For gear that was destroyed: drops its mods there. Mods in bound slots are destroyed along with the gear, unless
     *  the config has them drop too. */
    public static void dropInstalledMods(ItemStack gear, net.minecraft.world.level.Level level,
                                         double x, double y, double z) {
        if (level.isClientSide) return;
        List<ItemStack> mods = installedMods(gear);
        for (int slot = 0; slot < mods.size(); slot++) {
            ItemStack mod = mods.get(slot);
            if (!mod.isEmpty() && (!isSlotBound(gear, slot) || !FunkysConfig.BOUND_MODS_BREAK_WITH_GEAR.get())) {
                level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, x, y, z, mod.copy()));
            }
        }
    }
}