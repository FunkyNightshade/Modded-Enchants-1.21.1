package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.IcarusFlight;
import net.funky_nightshade.moddedenchants.PhoenixEffect;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Shadow private int fallFlyTicks;

    // Runs after vanilla's check, so a held totem is used before the Phoenix mod
    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"), cancellable = true)
    private void moddedenchants$tryPhoenix(DamageSource source, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && PhoenixEffect.tryRevive((LivingEntity) (Object) this, source)) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "updateFallFlying", at = @At("HEAD"))
    private void moddedenchants$damageIcarusChestplate(CallbackInfo callback) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity instanceof Player && entity.isFallFlying()) {
            IcarusFlight.damageChestplate(entity, fallFlyTicks);
        }
    }

    @Redirect(
            method = "updateFallFlying",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"
            )
    )
    private ItemStack moddedenchants$useIcarusFlightStack(LivingEntity entity, EquipmentSlot slot) {
        ItemStack equipped = entity.getItemBySlot(slot);
        return IcarusFlight.getElytraForFlight(entity, slot, equipped);
    }
}
