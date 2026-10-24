package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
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

    /** Enchantment keys that came from mods on this stack. */
    public static Set<ResourceKey<Enchantment>> modKeys(ItemStack gear) {
        Set<ResourceKey<Enchantment>> keys = new HashSet<>();
        for (ItemStack s : installedMods(gear)) {
            EnchantMod m = s.get(ModdedEnchants.ENCHANT_MOD.get());
            if (m != null) keys.add(m.enchantment());
            TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
            if (tainted != null) {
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
}