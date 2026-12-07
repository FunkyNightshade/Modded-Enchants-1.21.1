package net.funky_nightshade.funkysenchants.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.funky_nightshade.funkysenchants.CurseOfGluttonyEffect;
import net.funky_nightshade.funkysenchants.DeteriorationEffect;
import net.funky_nightshade.funkysenchants.MobEssenceEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FoodData.class)
public abstract class FoodDataMixin {
    // Natural regeneration adds exhaustion directly instead of going through Player.causeFoodExhaustion
    @WrapOperation(
            method = "tick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/food/FoodData;addExhaustion(F)V")
    )
    private void funkysenchants$scaleRegenExhaustion(
            FoodData foodData, float exhaustion, Operation<Void> original, @Local(argsOnly = true) Player player) {
        // The heal itself gets cancelled, so it shouldn't cost any hunger either
        if (DeteriorationEffect.isDeteriorating(player)) return;
        original.call(foodData, MobEssenceEffects.scaleExhaustion(player,
                CurseOfGluttonyEffect.scaleExhaustion(player, exhaustion)));
    }

    // Diet-only mob essences block most healing, but the food bar's natural regeneration still counts
    @WrapOperation(
            method = "tick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;heal(F)V")
    )
    private void funkysenchants$allowFoodRegen(Player player, float amount, Operation<Void> original) {
        MobEssenceEffects.allowHeal(() -> original.call(player, amount));
    }
}
