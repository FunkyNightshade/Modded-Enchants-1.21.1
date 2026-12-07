package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CurseOfDuplicationEffect;
import net.funky_nightshade.funkysenchants.MobEssenceEffects;
import net.funky_nightshade.funkysenchants.ShulkerStacking;
import net.funky_nightshade.funkysenchants.SummonerEffect;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.funky_nightshade.funkysenchants.TaintedNegativeEffects;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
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
    // Piglin essence: gold gear lasts as long as iron
    @ModifyVariable(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int funkysenchants$piglinGoldDurability(int damage, int originalDamage, ServerLevel level,
                                                    @Nullable LivingEntity entity, Consumer<Item> onBroken) {
        ItemStack stack = (ItemStack) (Object) this;
        return TaintedNegativeEffects.extraDurabilityDamage(stack,
                MobEssenceEffects.adjustDurabilityDamage(stack, damage, entity));
    }

    // Shulker essence: creative-mode slot packets are checked against the item's max, which would reject (and kick
    // the player over) a doubled stack
    @Redirect(method = "validateStrict",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getMaxStackSize()I"))
    private static int funkysenchants$allowDoubledStacks(ItemStack stack) {
        return ShulkerStacking.doubledMax(stack);
    }

    // Every durability break goes through here. Runs just before the stack empties, while its mods can still be read.
    @Inject(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V")
    )
    private void funkysenchants$dropModsOnBreak(
            int amount, ServerLevel level, @Nullable LivingEntity entity, Consumer<Item> onBroken, CallbackInfo callback) {
        // A Curse of Duplication copy's or a summon's gear is cloned, so its mods would be too
        if (entity != null && !CurseOfDuplicationEffect.isDuplicate(entity) && !SummonerEffect.isSummon(entity)) {
            ModdedGear.dropInstalledMods((ItemStack) (Object) this, entity);
        }
    }
}
