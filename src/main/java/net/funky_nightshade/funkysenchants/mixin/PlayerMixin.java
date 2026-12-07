package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CurseOfGluttonyEffect;
import net.funky_nightshade.funkysenchants.IcarusFlight;
import net.funky_nightshade.funkysenchants.MobEssence;
import net.funky_nightshade.funkysenchants.MobEssenceEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.funky_nightshade.funkysenchants.ResurrectionEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$tryIcarusFlight(CallbackInfoReturnable<Boolean> callback) {
        Player player = (Player) (Object) this;
        if (IcarusFlight.canStartFlying(player)) {
            player.startFallFlying();
            callback.setReturnValue(true);
        }
    }

    // Resurrection keeps the inventory like the keepInventory game rule
    @Inject(method = "dropEquipment", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$keepResurrectionInventory(CallbackInfo callback) {
        if (ResurrectionEffect.isResurrecting((Player) (Object) this)) {
            callback.cancel();
        }
    }

    // Mob essences with a specific diet get steak-level nutrition from their own food
    @ModifyVariable(
            method = "eat(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/food/FoodProperties;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"), argsOnly = true)
    private FoodProperties funkysenchants$essenceDietNutrition(FoodProperties food, Level level, ItemStack stack,
                                                                FoodProperties original) {
        return MobEssenceEffects.dietFoodProperties((Player) (Object) this, stack, food);
    }

    // Cat essence counts as discrete all the time; "Time Crouched" should only go up while really sneaking
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;isDiscrete()Z"))
    private boolean funkysenchants$crouchTimeOnlyWhenSneaking(Player player) {
        return player.isShiftKeyDown();
    }

    // Cat essence: silent footsteps
    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$catEssenceSteps(BlockPos pos, BlockState state, CallbackInfo callback) {
        if (MobEssence.is((Player) (Object) this, MobEssence.CAT)) callback.cancel();
    }

    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float funkysenchants$scaleFoodExhaustion(float exhaustion) {
        return MobEssenceEffects.scaleExhaustion((Player) (Object) this,
                CurseOfGluttonyEffect.scaleExhaustion((Player) (Object) this, exhaustion));
    }
}
