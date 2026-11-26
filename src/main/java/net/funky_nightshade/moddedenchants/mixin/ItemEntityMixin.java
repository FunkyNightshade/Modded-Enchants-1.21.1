package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    // A dropped item destroyed by damage (explosions, fire, lava, cactus...) drops its unbound mods.
    // Runs only on the server, right before the entity is discarded.
    @Inject(method = "hurt",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;onDestroyed(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/damagesource/DamageSource;)V"))
    private void moddedenchants$dropModsOnDestroyed(DamageSource source, float amount,
                                                    CallbackInfoReturnable<Boolean> callback) {
        ItemEntity self = (ItemEntity) (Object) this;
        ModdedGear.dropInstalledMods(self.getItem(), self);
    }
}
