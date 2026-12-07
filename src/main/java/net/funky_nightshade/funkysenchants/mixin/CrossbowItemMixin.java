package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.SwiftReloadEffect;
import net.funky_nightshade.funkysenchants.TaintedNegativeEffects;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

@Mixin(CrossbowItem.class)
public abstract class CrossbowItemMixin {
    // Right before the loaded projectiles are cleared, which is after a cancelled ArrowLooseEvent would have bailed out
    @Inject(
            method = "performShooting",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;set(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;")
    )
    private void funkysenchants$startSwiftReloadShot(Level level, LivingEntity shooter, InteractionHand hand, ItemStack weapon,
                                                     float velocity, float inaccuracy, @Nullable LivingEntity target, CallbackInfo ci) {
        SwiftReloadEffect.onShoot(weapon);
    }

    @Inject(method = "createProjectile", at = @At("RETURN"))
    private void funkysenchants$tagSwiftReloadShot(Level level, LivingEntity shooter, ItemStack weapon, ItemStack ammo,
                                                   boolean isCrit, CallbackInfoReturnable<Projectile> cir) {
        SwiftReloadEffect.tagProjectile(weapon, cir.getReturnValue());
    }

    @Inject(method = "getChargeDuration", at = @At("RETURN"), cancellable = true)
    private static void funkysenchants$applySwiftReload(ItemStack stack, LivingEntity shooter, CallbackInfoReturnable<Integer> cir) {
        int duration = SwiftReloadEffect.modifyChargeDuration(stack, cir.getReturnValueI());
        cir.setReturnValue(TaintedNegativeEffects.slowCrossbowCharge(stack, duration));
    }
}
