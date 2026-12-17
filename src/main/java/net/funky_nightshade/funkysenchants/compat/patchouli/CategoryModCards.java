package net.funky_nightshade.funkysenchants.compat.patchouli;

import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.gui.ModCard;
import net.funky_nightshade.funkysenchants.gui.ModCardRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Mods and Curses categories' front pages in the guide: under the title, a mod card that changes to another every
 * few seconds (any mod but a curse, or only curses), in a fresh random order each time the book opens on it. Drawn
 * by GuiBookCategoryMixin.
 */
public final class CategoryModCards {
    private static final int TICKS_PER_CARD = 60;
    // Below the category's title and its line, on the left page
    private static final int TOP = 27;
    private static final float SCALE = 0.65F;

    private static List<ResourceKey<Enchantment>> order = List.of();
    private static boolean orderOfCurses;
    @Nullable
    private static HolderLookup.Provider orderFor;
    private static int shownIndex = -1;
    @Nullable
    private static ModCard shown;

    private CategoryModCards() {}

    /** A new random order, for when the category is opened. */
    public static void reshuffle() {
        orderFor = null;
    }

    /** Draws the card on the left page; (pageX, pageY) is the page's top-left corner. */
    public static void render(GuiGraphics g, int pageX, int pageY, int pageWidth, int ticksInBook, boolean curses) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        HolderLookup.Provider registries = level.registryAccess();
        if (orderFor != registries || orderOfCurses != curses) {
            orderFor = registries;
            orderOfCurses = curses;
            List<ResourceKey<Enchantment>> mods = new ArrayList<>();
            // The curses, or every enchantment but them (they have a category of their own)
            registries.lookupOrThrow(Registries.ENCHANTMENT).listElements()
                    .filter(holder -> holder.is(EnchantmentTags.CURSE) == curses)
                    .map(Holder.Reference::key)
                    .forEach(mods::add);
            Collections.shuffle(mods);
            order = mods;
            shownIndex = -1;
        }
        if (order.isEmpty()) return;
        int index = ticksInBook / TICKS_PER_CARD % order.size();
        if (index != shownIndex) {
            shownIndex = index;
            shown = cardFor(order.get(index), registries);
        }
        if (shown == null) return;
        g.pose().pushPose();
        g.pose().translate(pageX + (pageWidth - ModCardRenderer.WIDTH * SCALE) / 2F, pageY + TOP - ModCardRenderer.PAD * SCALE, 0);
        g.pose().scale(SCALE, SCALE, 1);
        ModCardRenderer.render(g, Minecraft.getInstance().font, shown, 0, 0);
        g.pose().popPose();
    }

    /** As the mod entries show it: fully upgraded. */
    @Nullable
    private static ModCard cardFor(ResourceKey<Enchantment> enchantment, HolderLookup.Provider registries) {
        ItemStack mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(enchantment, 1));
        ModCard card = ModCard.of(mod, registries);
        if (card != null && card.maxLevel() > 1) {
            mod.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(enchantment, card.maxLevel()));
            ModCard maxed = ModCard.of(mod, registries);
            if (maxed != null) card = maxed;
        }
        return card;
    }
}
