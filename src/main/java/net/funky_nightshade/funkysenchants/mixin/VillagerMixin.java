package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.ConditionalModDrops;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After a villager picks its trades for a new level: its chance at a mod trade. */
@Mixin(Villager.class)
public abstract class VillagerMixin {
    @Inject(method = "updateTrades", at = @At("TAIL"))
    private void funkysenchants$rollModTrade(CallbackInfo callback) {
        ConditionalModDrops.rollModTrade((Villager) (Object) this);
    }
}
