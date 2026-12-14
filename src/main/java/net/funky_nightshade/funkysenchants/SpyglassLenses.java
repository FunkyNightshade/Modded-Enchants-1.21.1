package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.item.LensItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Lenses set in a spyglass at the Modding Bench, in its mod slots (any lens, in any slot, and nothing else). Looking
 * through it tints the view in their gem's colour; with several, an even mix of them all, each lens counting once
 * (see SpyglassTintClient). They keep their durability while installed.
 */
public final class SpyglassLenses {
    private SpyglassLenses() {}

    public static boolean isLens(ItemStack stack) {
        return stack.getItem() instanceof LensItem;
    }

    /** The mixed colour of the lenses in this spyglass (opaque RGB), or -1 for none (or not a spyglass). */
    public static int tint(ItemStack spyglass) {
        if (!spyglass.is(Items.SPYGLASS)) return -1;
        int r = 0, g = 0, b = 0, count = 0;
        for (ItemStack installed : ModdedGear.installedMods(spyglass)) {
            if (!(installed.getItem() instanceof LensItem lens)) continue;
            int color = RelicPuzzle.gemColor(lens.gem);
            if (color == -1) continue;
            r += (color >> 16) & 0xFF;
            g += (color >> 8) & 0xFF;
            b += color & 0xFF;
            count++;
        }
        if (count == 0) return -1;
        return 0xFF000000 | (r / count) << 16 | (g / count) << 8 | (b / count);
    }
}
