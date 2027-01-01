package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.ConditionalModDrops;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobMixin {
    // Only reached once the mob has actually equipped (some of) the item
    @Inject(method = "pickUpItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;onItemPickup(Lnet/minecraft/world/entity/item/ItemEntity;)V"))
    private void funkysenchants$onEquippedPickup(ItemEntity itemEntity, CallbackInfo callback) {
        ConditionalModDrops.onMobEquippedPickup((Mob) (Object) this, itemEntity);
    }
}
