package net.funky_nightshade.funkysenchants.item;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Binds or unbinds {@link #USES} mod slots, then sits empty (it doesn't break) until a Potion of Cursing, clicked onto
 * it in an inventory, fills it back up.
 */
public class BoundCipherItem extends Item {
    public static final int USES = 16;

    public BoundCipherItem(Properties properties) {
        super(properties);
    }

    public static boolean isEmpty(ItemStack cipher) {
        return cipher.getDamageValue() >= cipher.getMaxDamage();
    }

    /** Spends one use, set directly so Unbreaking can't save it. An empty cipher stays, waiting to be refilled. */
    public static void use(ItemStack cipher) {
        cipher.setDamageValue(Math.min(cipher.getMaxDamage(), cipher.getDamageValue() + 1));
    }

    /** A Potion of Cursing clicked onto the cipher refills every use, leaving its bottle behind. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack cipher, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess carried) {
        if (action != ClickAction.PRIMARY || !other.is(FunkysEnchants.CURSING_POTION_ITEM.get())
                || !cipher.isDamaged() || !slot.allowModification(player)) return false;
        cipher.setDamageValue(0);
        if (!player.hasInfiniteMaterials()) carried.set(new ItemStack(Items.GLASS_BOTTLE));
        player.playSound(SoundEvents.BREWING_STAND_BREW, 0.8F, 1.0F);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.funkysenchants.bound_cipher.description")
                .withStyle(ChatFormatting.GRAY));
    }
}
