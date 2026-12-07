package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.IcarusFlight;
import net.funky_nightshade.funkysenchants.MobEssence;
import net.funky_nightshade.funkysenchants.MobEssenceEffects;
import net.funky_nightshade.funkysenchants.PhoenixEffect;
import net.funky_nightshade.funkysenchants.SacrificialPawnEffect;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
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

    // Skeleton, Zombie and Wither Skeleton essences: Instant Damage heals and Instant Health hurts
    @Inject(method = "isInvertedHealAndHarm", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$undeadEssence(CallbackInfoReturnable<Boolean> callback) {
        MobEssence essence = MobEssence.of((LivingEntity) (Object) this);
        if (essence != null && essence.invertsHealAndHarm()) callback.setReturnValue(true);
    }

    // Enderman essence: hurt by water and rain, through vanilla's own check
    @Inject(method = "isSensitiveToWater", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$endermanEssence(CallbackInfoReturnable<Boolean> callback) {
        if (MobEssence.is((LivingEntity) (Object) this, MobEssence.ENDERMAN)) callback.setReturnValue(true);
    }

    // Strider essence: walks on lava
    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$striderEssence(FluidState fluid, CallbackInfoReturnable<Boolean> callback) {
        if (fluid.is(FluidTags.LAVA) && MobEssence.is((LivingEntity) (Object) this, MobEssence.STRIDER)) {
            callback.setReturnValue(true);
        }
    }

    // Witch essence: stretches good effects and shortens bad ones
    @ModifyVariable(
            method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"), argsOnly = true)
    private MobEffectInstance funkysenchants$witchEssence(MobEffectInstance instance) {
        return MobEssenceEffects.adjustEffect((LivingEntity) (Object) this, instance);
    }

    // Runs after vanilla's check, so a held totem is used before the Phoenix mod, and both before a
    // Sacrificial Pawn wolf takes the blow
    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"), cancellable = true)
    private void funkysenchants$tryPhoenix(DamageSource source, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValue()) return;
        LivingEntity entity = (LivingEntity) (Object) this;
        if (PhoenixEffect.tryRevive(entity, source) || SacrificialPawnEffect.trySacrifice(entity, source)) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "updateFallFlying", at = @At("HEAD"))
    private void funkysenchants$damageIcarusChestplate(CallbackInfo callback) {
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
    private ItemStack funkysenchants$useIcarusFlightStack(LivingEntity entity, EquipmentSlot slot) {
        ItemStack equipped = entity.getItemBySlot(slot);
        return IcarusFlight.getElytraForFlight(entity, slot, equipped);
    }
}
