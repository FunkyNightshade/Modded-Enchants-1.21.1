package net.funky_nightshade.moddedenchants.item;

import net.funky_nightshade.moddedenchants.Remnant;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * The Transmuter Cage: placed like any block, but used on a Remnant it's held up like a drawn bow, cushion toward
 * the remnant, while the remnant comes apart and its head is pulled in (see Remnant#mobInteract). It's only ever
 * held up that way while catching one, never by right-clicking the air.
 */
public class TransmuterCageItem extends BlockItem {
    /** Long enough that it's never finished by time alone, like a bow's. */
    private static final int USE_DURATION = 72000;
    /** How long it's held up before the remnant being caught needs to be seen, so the client can hear of it first. */
    private static final int GRACE_TICKS = 5;

    public TransmuterCageItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return USE_DURATION;
    }

    // Lowered again once there's nothing left to catch
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (USE_DURATION - remainingUseDuration > GRACE_TICKS && !Remnant.isCapturing(entity)) {
            entity.stopUsingItem();
        }
    }

    /** Whether this entity is holding up a cage to catch a remnant, for the item's held-up model. */
    public static boolean isHeldUp(LivingEntity entity, ItemStack stack) {
        return entity != null && entity.isUsingItem() && entity.getUseItem() == stack;
    }
}
