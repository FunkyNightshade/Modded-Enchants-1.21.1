package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.List;

public final class ModPointSystem {
    public static final int DEFAULT_CAPACITY = 20;
    public static final int UPGRADED_CAPACITY = 40;

    private ModPointSystem() {
    }

    public static int drain(ResourceKey<Enchantment> enchantment, int level) {
        ModSettings settings = ModSettingsManager.get(enchantment);
        return Math.max(0, settings.drain() + settings.drainPerLevel() * Math.max(0, level - 1));
    }

    /**
     * Half the traits' drain, rounded up, where a bad trait counts for half its usual drain: (good + bad / 2) / 2,
     * worked out exactly and rounded up only at the end.
     */
    public static int drain(TaintedMod taintedMod) {
        int good = taintedMod.positiveTraits().stream()
                .mapToInt(trait -> drain(trait.enchantment(), trait.level()))
                .sum();
        int bad = taintedMod.negativeTraits().stream()
                .mapToInt(trait -> drain(trait.enchantment(), trait.level()))
                .sum();
        // (good + bad / 2) / 2 = (2 good + bad) / 4, rounded up
        return (2 * good + bad + 3) / 4;
    }

    /** A mod's drain: its data file's and the config's, as {@link net.funky_nightshade.funkysenchants.api.event.ModDrainEvent} leaves it. */
    public static int drain(ItemStack modStack) {
        int drain = baseDrain(modStack);
        if (modStack.isEmpty()) return drain;
        var event = net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.funky_nightshade.funkysenchants.api.event.ModDrainEvent(modStack, drain));
        return event.getDrain();
    }

    private static int baseDrain(ItemStack modStack) {
        EnchantMod enchantMod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (enchantMod != null) {
            // Berserker's Edge borrows Sharpness, but has its own drain
            if (modStack.get(FunkysEnchants.SPECIAL_MOD.get()) == SpecialModType.COMBAT_SHARPENING) {
                return Math.max(0, FunkysConfig.DRAIN_BERSERKERS_EDGE_BASE.get()
                        + FunkysConfig.DRAIN_BERSERKERS_EDGE_PER_LEVEL.get() * Math.max(0, enchantMod.level() - 1));
            }
            return drain(enchantMod.enchantment(), enchantMod.level());
        }
        TaintedMod taintedMod = modStack.get(FunkysEnchants.TAINTED_MOD.get());
        return taintedMod == null ? 0 : drain(taintedMod);
    }

    public static int drain(ItemStack modStack, int reductions) {
        int baseDrain = drain(modStack);
        for (int i = 0; i < reductions; i++) {
            baseDrain = baseDrain / 2 + baseDrain % 2;
        }
        return baseDrain;
    }

    public static int slotReductions(ItemStack gear, int slot) {
        if (slot < 0 || slot >= net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu.MAX_MOD_SLOTS) return 0;
        int packed = gear.getOrDefault(FunkysEnchants.MOD_SLOT_DRAIN_REDUCTIONS.get(), 0);
        return (packed >>> slot) & 1;
    }

    public static void setSlotReductions(ItemStack gear, int slot, int reductions) {
        if (slot < 0 || slot >= net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu.MAX_MOD_SLOTS || reductions < 0 || reductions > 1) {
            throw new IllegalArgumentException("Invalid mod slot reduction");
        }
        int packed = gear.getOrDefault(FunkysEnchants.MOD_SLOT_DRAIN_REDUCTIONS.get(), 0);
        int updated = (packed & ~(1 << slot)) | (reductions << slot);
        gear.set(FunkysEnchants.MOD_SLOT_DRAIN_REDUCTIONS.get(), updated);
    }

    public static int installedDrain(ItemStack gear) {
        List<ItemStack> mods = ModdedGear.installedMods(gear);
        int total = 0;
        for (int slot = 0; slot < mods.size(); slot++) {
            total += drain(mods.get(slot), slotReductions(gear, slot));
        }
        return total;
    }

    public static int projectedDrain(ItemStack gear, List<ItemStack> mods, int slot, ItemStack replacement) {
        if (slot < 0 || slot >= mods.size()) {
            throw new IllegalArgumentException("Invalid mod slot");
        }
        NonNullList<ItemStack> projectedMods = NonNullList.withSize(mods.size(), ItemStack.EMPTY);
        for (int i = 0; i < mods.size(); i++) {
            projectedMods.set(i, i == slot ? replacement.copy() : mods.get(i).copy());
        }
        ItemStack projectedGear = gear.copy();
        projectedGear.set(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(projectedMods));
        return installedDrain(projectedGear);
    }

    public static int capacity(ItemStack gear) {
        return gear.getOrDefault(FunkysEnchants.MOD_POINT_CAPACITY.get(), DEFAULT_CAPACITY);
    }
}
