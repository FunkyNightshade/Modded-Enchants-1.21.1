package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.DraconicOverguardEffect;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draconic Overguard: Dragon's Breath (a plain item, so these are Item's own methods) can be drunk like a potion, but
 * only while it would fill the wearer's dragon hearts. Otherwise it behaves as usual.
 */
@Mixin(Item.class)
public abstract class DragonBreathItemMixin {
    private static final int DRINK_TICKS = 32;

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$drinkDragonBreath(Level level, Player player, InteractionHand hand,
                                                  CallbackInfoReturnable<InteractionResultHolder<ItemStack>> callback) {
        if (player.getItemInHand(hand).is(Items.DRAGON_BREATH) && DraconicOverguardEffect.canDrink(player)) {
            callback.setReturnValue(ItemUtils.startUsingInstantly(level, player, hand));
        }
    }

    @Inject(method = "getUseAnimation", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$dragonBreathAnimation(ItemStack stack, CallbackInfoReturnable<UseAnim> callback) {
        if (stack.is(Items.DRAGON_BREATH)) callback.setReturnValue(UseAnim.DRINK);
    }

    @Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$dragonBreathDuration(ItemStack stack, LivingEntity entity,
                                                     CallbackInfoReturnable<Integer> callback) {
        if (stack.is(Items.DRAGON_BREATH)) callback.setReturnValue(DRINK_TICKS);
    }

    @Inject(method = "finishUsingItem", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$finishDragonBreath(ItemStack stack, Level level, LivingEntity entity,
                                                   CallbackInfoReturnable<ItemStack> callback) {
        if (stack.is(Items.DRAGON_BREATH) && entity instanceof Player player) {
            callback.setReturnValue(DraconicOverguardEffect.finishDrinking(stack, player));
        }
    }
}
