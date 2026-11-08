package net.funky_nightshade.moddedenchants.mixin.client;

import net.funky_nightshade.moddedenchants.CurseOfBuoyancyEffect;
import net.funky_nightshade.moddedenchants.IcarusFlight;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Redirect(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"
            )
    )
    private boolean moddedenchants$allowIcarusFlightStart(ItemStack stack, LivingEntity entity) {
        return IcarusFlight.canElytraFly(stack, entity);
    }

    // Curse of Buoyancy: crouching in water doesn't pull the wearer down
    @Redirect(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;sinkInFluid(Lnet/neoforged/neoforge/fluids/FluidType;)V"
            )
    )
    private void moddedenchants$noSinkingWhenBuoyant(LocalPlayer player, FluidType type) {
        if (type == NeoForgeMod.WATER_TYPE.value() && CurseOfBuoyancyEffect.isBuoyant(player)) return;
        player.sinkInFluid(type);
    }
}
