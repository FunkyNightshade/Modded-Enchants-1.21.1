package net.funky_nightshade.funkysenchants.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class UnbindingCompoundItem extends Item {
    /** Binds or unbinds this many mod slots before it breaks. */
    public static final int USES = 4;

    public UnbindingCompoundItem(Properties properties) {
        super(properties);
    }

    /**
     * Spends one use, set directly so Unbreaking can't save it. Returns whether that was the last one, in which case
     * the compound is gone.
     */
    public static boolean use(ItemStack compound) {
        int damage = compound.getDamageValue() + 1;
        if (damage >= compound.getMaxDamage()) {
            compound.shrink(1);
            return true;
        }
        compound.setDamageValue(damage);
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.funkysenchants.unbinding_compound.description")
                .withStyle(ChatFormatting.GRAY));
    }
}
