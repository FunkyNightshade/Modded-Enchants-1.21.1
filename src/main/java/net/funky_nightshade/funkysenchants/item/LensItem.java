package net.funky_nightshade.funkysenchants.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A diamond, amethyst or emerald lens: set in a relic's sources, it beams that gem's colour. It wears a point each time
 * a relic it's set in cracks (see RelicMenu), and only then.
 */
public class LensItem extends Item {
    /** The gem it beams, one of RelicPuzzle's gems. */
    public final int gem;

    public LensItem(Properties properties, int gem) {
        super(properties);
        this.gem = gem;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.funkysenchants.lens.description").withStyle(ChatFormatting.GRAY));
    }
}
