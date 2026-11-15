package net.funky_nightshade.moddedenchants.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class BoundCipherItem extends Item {
    /** Binds or unbinds this many mod slots before it breaks. */
    public static final int USES = 4;

    public BoundCipherItem(Properties properties) {
        super(properties);
    }

    /**
     * Spends one use, set directly so Unbreaking can't save it. Returns whether that was the last one, in which case
     * the cipher is gone.
     */
    public static boolean use(ItemStack cipher) {
        int damage = cipher.getDamageValue() + 1;
        if (damage >= cipher.getMaxDamage()) {
            cipher.shrink(1);
            return true;
        }
        cipher.setDamageValue(damage);
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.moddedenchants.bound_cipher.description")
                .withStyle(ChatFormatting.GRAY));
    }
}
