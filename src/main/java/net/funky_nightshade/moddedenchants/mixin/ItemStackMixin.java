package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.CurseOfDuplicationEffect;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.function.Consumer;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    // Every durability break goes through here. Runs just before the stack empties, while its mods can still be read.
    @Inject(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V")
    )
    private void moddedenchants$dropModsOnBreak(
            int amount, ServerLevel level, @Nullable LivingEntity entity, Consumer<Item> onBroken, CallbackInfo callback) {
        // A Curse of Duplication copy's gear is cloned, so its mods would be too
        if (entity != null && !CurseOfDuplicationEffect.isDuplicate(entity)) {
            ModdedGear.dropInstalledMods((ItemStack) (Object) this, entity);
        }
    }
}
