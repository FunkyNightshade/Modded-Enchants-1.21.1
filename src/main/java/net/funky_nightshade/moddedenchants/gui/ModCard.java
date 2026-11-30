package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.CurseOfAffiliationEffect;
import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModPointSystem;
import net.funky_nightshade.moddedenchants.ModRarity;
import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Everything a mod card shows. Right-clicking a mod and the benches all build one of these and hand it to
 * {@link ModCardRenderer}, so a card looks the same wherever it's shown.
 */
public record ModCard(Component title, CardArt art, int level, int maxLevel, int drain,
                      List<String> description, List<ModSettings.Overlay> overlays,
                      List<ModMenu.CardLine> lines, String targetKey) {

    /** The card for a mod stack, or null if the stack isn't a (generated) mod. */
    @Nullable
    public static ModCard of(ItemStack stack, HolderLookup.Provider registries) {
        EnchantMod mod = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod != null) {
            SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());
            ModSettings settings = ModSettingsManager.get(mod.enchantment());
            return new ModCard(
                    title(mod, special, registries),
                    CardArt.of(ModRarity.of(stack, registries)),
                    mod.level(),
                    maxLevel(mod, special, settings, registries),
                    ModPointSystem.drain(stack),
                    // What each level adds, except on special mods that borrow a vanilla enchantment's settings
                    special == null || special.hasCustomEnchantment()
                            ? settings.withPerLevel(CurseOfAffiliationEffect.describe(stack, settings.description()))
                            : CurseOfAffiliationEffect.describe(stack, settings.description()),
                    settings.overlays(),
                    List.of(),
                    "");
        }

        TaintedMod tainted = stack.get(ModdedEnchants.TAINTED_MOD.get());
        if (tainted != null && !tainted.positiveTraits().isEmpty()) {
            ModSettings settings = ModSettingsManager.get(tainted.positiveTraits().getFirst().enchantment());
            return new ModCard(
                    Component.translatable("item.moddedenchants.tainted_mod"),
                    CardArt.PLAIN,
                    0,
                    0,
                    ModPointSystem.drain(stack),
                    settings.description(),
                    settings.overlays(),
                    taintedLines(tainted),
                    taintedTargetKey(tainted));
        }
        return null;
    }

    /** The card's title: the special mod's name, or the enchantment's name with its level numeral above level 1. */
    public static Component title(EnchantMod mod, @Nullable SpecialModType special, HolderLookup.Provider registries) {
        if (special != null) return Component.translatable(special.translationKey());
        return holder(mod.enchantment(), registries)
                .map(h -> mod.level() == 1
                        ? (Component) Component.translatable(Util.makeDescriptionId(
                        "enchantment", mod.enchantment().location()))
                        : Enchantment.getFullname(h, mod.level()))
                .orElse(Component.literal(mod.enchantment().location().toString()));
    }

    public static int maxLevel(EnchantMod mod, @Nullable SpecialModType special, ModSettings settings,
                               HolderLookup.Provider registries) {
        if (special != null) return special.maxLevel();
        if (settings.maxLevel() > 0) return settings.maxLevel();
        return holder(mod.enchantment(), registries).map(h -> h.value().getMaxLevel()).orElse(1);
    }

    public static List<ModMenu.CardLine> taintedLines(TaintedMod tainted) {
        List<ModMenu.CardLine> lines = new ArrayList<>();
        tainted.positiveTraits().forEach(trait -> lines.add(new ModMenu.CardLine(
                Util.makeDescriptionId("enchantment", trait.enchantment().location()), trait.level(), true)));
        tainted.negativeTraits().forEach(trait -> lines.add(new ModMenu.CardLine(
                Util.makeDescriptionId("enchantment", trait.enchantment().location()), trait.level(), false)));
        // Positive traits first, the same order the right-click menu uses
        lines.sort((first, second) -> Boolean.compare(second.positive(), first.positive()));
        return lines;
    }

    public static String taintedTargetKey(TaintedMod tainted) {
        String path = tainted.targetTag().getPath();
        return "item.moddedenchants.tainted_mod.target." + path.substring(path.lastIndexOf('/') + 1);
    }

    private static Optional<? extends Holder<Enchantment>> holder(ResourceKey<Enchantment> key,
                                                                    HolderLookup.Provider registries) {
        return registries.lookupOrThrow(Registries.ENCHANTMENT).get(key);
    }
}
