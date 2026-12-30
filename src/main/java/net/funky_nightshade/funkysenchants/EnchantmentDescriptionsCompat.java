package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.item.TaintedModItem;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * With Enchantment Descriptions installed, a mod shows its enchantment's description under its name, as an enchanted
 * book does, and a tainted mod under each of its traits: whenever Enchantment Descriptions would show it on a book
 * with that enchantment, in its style, and behind its keybind if it asks for one. Enchantment Descriptions is optional
 * (and client only), so it's reached by reflection; without it this does nothing.
 */
public final class EnchantmentDescriptionsCompat {
    private static boolean looked;
    @Nullable
    private static Object instance;
    private static Method canDisplay, keybindMet, keybindText, insert;

    EnchantmentDescriptionsCompat() {}

    /**
     * Whether Enchantment Descriptions is installed and describes the enchantments on this item (its own settings decide,
     * such as books only), so another mod's descriptions of them can give way to it.
     */
    public static boolean describes(ItemStack stack) {
        if (!available()) return false;
        try {
            return (boolean) canDisplay.invoke(instance, stack);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static boolean available() {
        if (!looked) {
            looked = true;
            try {
                Class<?> mod = Class.forName("net.darkhax.enchdesc.common.impl.EnchdescMod");
                instance = mod.getMethod("getInstance").invoke(null);
                canDisplay = mod.getMethod("canDisplayDescription", ItemStack.class);
                keybindMet = mod.getMethod("isKeybindConditionMet");
                keybindText = mod.getMethod("getKeybindText");
                insert = mod.getMethod("insertDescriptions", Holder.class, int.class, java.util.function.Consumer.class);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                instance = null;
            }
        }
        return instance != null;
    }

    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!available() || event.getContext().registries() == null) return;
        List<Component> tooltip = event.getToolTip();
        boolean[] askedForKey = {false};

        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        // A plain mod (not a special one or an essence, which describe themselves): under its name
        if (mod != null && !stack.has(FunkysEnchants.MOB_ESSENCE.get())
                && !tooltip.isEmpty()) {
            List<Component> lines = describe(event, mod.enchantment(), mod.level(), askedForKey);
            tooltip.addAll(1, lines);
            return;
        }

        TaintedMod tainted = stack.get(FunkysEnchants.TAINTED_MOD.get());
        if (tainted == null) return;
        // A tainted mod: under each trait's line
        List<TaintedMod.Trait> traits = new ArrayList<>(tainted.positiveTraits());
        int positives = traits.size();
        traits.addAll(tainted.negativeTraits());
        for (int t = 0; t < traits.size(); t++) {
            TaintedMod.Trait trait = traits.get(t);
            String line = TaintedModItem.traitLine(trait, t >= positives).getString();
            for (int i = 0; i < tooltip.size(); i++) {
                if (!tooltip.get(i).getString().equals(line)) continue;
                tooltip.addAll(i + 1, describe(event, trait.enchantment(), trait.level(), askedForKey));
                break;
            }
        }
    }

    /**
     * Enchantment Descriptions' lines for this enchantment, if it would show them on a book with it: its description,
     * or (once per tooltip) its "hold the key" hint if it wants a key held first.
     */
    private static List<Component> describe(ItemTooltipEvent event, ResourceKey<Enchantment> key, int level,
                                            boolean[] askedForKey) {
        List<Component> lines = new ArrayList<>();
        Optional<Holder.Reference<Enchantment>> holder = event.getContext().registries()
                .lookup(Registries.ENCHANTMENT).flatMap(enchantments -> enchantments.get(key));
        if (holder.isEmpty()) return lines;
        // Shown where it would show on an enchanted book with the same enchantment
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        stored.set(holder.get(), Math.max(1, level));
        book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
        try {
            if (!(boolean) canDisplay.invoke(instance, book)) return lines;
            if (!(boolean) keybindMet.invoke(instance)) {
                if (!askedForKey[0]) {
                    askedForKey[0] = true;
                    Object hint = keybindText.invoke(instance);
                    if (hint instanceof Component component) lines.add(component);
                }
                return lines;
            }
            java.util.function.Consumer<Component> add = lines::add;
            insert.invoke(instance, holder.get(), Math.max(1, level), add);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A version of it that's changed: leave the tooltip as it is
        }
        return lines;
    }
}
