package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.GrindstoneEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The grindstone on modded gear: it grinds off the mods in unbound slots (and any stray enchantment no mod accounts
 * for, except curses), and never touches tainted mods or bound slots, which keep their mods and enchantments (unless the config has
 * it grind bound mods too, curses aside). The XP it gives is
 * worked out from what actually came off. Two pieces of modded gear can't be combined on it, since the result would
 * lose their mods.
 */
public final class ModdedGrindstone {
    ModdedGrindstone() {}

    @SubscribeEvent
    public void onPlaceItem(GrindstoneEvent.OnPlaceItem event) {
        ItemStack top = event.getTopItem();
        ItemStack bottom = event.getBottomItem();
        if (!hasMods(top) && !hasMods(bottom)) return;
        if (!top.isEmpty() && !bottom.isEmpty()) {
            event.setCanceled(true);
            return;
        }
        ItemStack gear = top.isEmpty() ? bottom : top;
        // In singleplayer CommonHooks returns the server's registry on the client thread too, and a client stack
        // holding server enchantments can't be encoded, which disconnects the player
        var lookup = net.neoforged.fml.util.thread.EffectiveSide.get().isClient()
                ? net.neoforged.neoforge.client.ClientHooks.resolveLookup(Registries.ENCHANTMENT)
                : CommonHooks.resolveLookup(Registries.ENCHANTMENT);
        if (lookup == null) {
            event.setCanceled(true);
            return;
        }

        // Unbound slots are emptied; bound ones stay exactly as they are, unless the config grinds them too (all but
        // curses, which a grindstone never takes off)
        boolean keepBound = FunkysConfig.GRINDSTONE_KEEPS_BOUND_MODS.get();
        List<ItemStack> before = ModdedGear.installedMods(gear);
        List<ItemStack> after = new ArrayList<>(before);
        List<Integer> unbound = new ArrayList<>();
        for (int slot = 0; slot < before.size(); slot++) {
            ItemStack mod = before.get(slot);
            // Tainted mods never come off at a grindstone, bound or not
            if (mod.isEmpty() || mod.has(FunkysEnchants.TAINTED_MOD.get())) continue;
            if (!ModdedGear.isSlotBound(gear, slot)) {
                after.set(slot, ItemStack.EMPTY);
            } else if (!keepBound && !isCurse(mod)) {
                after.set(slot, ItemStack.EMPTY);
                unbound.add(slot);
            }
        }
        Set<Holder<Enchantment>> stray = ModdedGear.unmoddedEnchantments(gear).keySet().stream()
                .filter(holder -> !holder.is(EnchantmentTags.CURSE))
                .collect(Collectors.toSet());
        if (after.equals(before) && stray.isEmpty()) {
            // Nothing it's allowed to take off
            event.setCanceled(true);
            return;
        }

        ItemStack output = gear.copyWithCount(1);
        ModdingBenchMenu.applyMods(output, before, after, lookup);
        unbound.forEach(slot -> ModdedGear.setSlotBound(output, slot, false));
        if (!stray.isEmpty()) EnchantmentHelper.updateEnchantments(output, enchantments -> enchantments.removeIf(stray::contains));
        output.set(DataComponents.REPAIR_COST, 0);
        event.setOutput(output);
        event.setXp(experience(gear, output));
    }

    /** A curse mod, or a tainted mod (whose negative traits are curses bound to it). */
    private static boolean isCurse(ItemStack mod) {
        if (mod.has(FunkysEnchants.TAINTED_MOD.get())) return true;
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        return enchantMod != null && ModdedGear.isCurse(enchantMod.enchantment());
    }

    private static boolean hasMods(ItemStack stack) {
        return !stack.isEmpty() && ModdedGear.installedMods(stack).stream().anyMatch(mod -> !mod.isEmpty());
    }

    /**
     * As vanilla works it out, but only for the levels that came off (curses never do): half their enchanting cost,
     * rounded up, plus a random bonus of up to as much again.
     */
    private static int experience(ItemStack before, ItemStack after) {
        ItemEnchantments was = EnchantmentHelper.getEnchantmentsForCrafting(before);
        ItemEnchantments now = EnchantmentHelper.getEnchantmentsForCrafting(after);
        int cost = 0;
        for (var entry : was.entrySet()) {
            Holder<Enchantment> holder = entry.getKey();
            if (holder.is(EnchantmentTags.CURSE)) continue;
            int removed = entry.getIntValue() - now.getLevel(holder);
            if (removed > 0) cost += holder.value().getMinCost(removed);
        }
        if (cost <= 0) return 0;
        int half = (int) Math.ceil(cost / 2.0);
        return half + net.minecraft.util.RandomSource.create().nextInt(half);
    }
}
