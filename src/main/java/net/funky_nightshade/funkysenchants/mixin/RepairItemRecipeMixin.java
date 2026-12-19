package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RepairItemRecipe.class)
public abstract class RepairItemRecipeMixin {
    // The result is a new item without the inputs' mods, so bound gear can't be repaired this way, and
    // vanilla's kept curses are cleared because they'd leave the result looking unmodded and get it deleted.
    @Inject(
            method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void funkysenchants$handleMods(
            CraftingInput input, HolderLookup.Provider registries, CallbackInfoReturnable<ItemStack> callback) {
        ItemStack result = callback.getReturnValue();
        if (result.isEmpty()) return;
        if (net.funky_nightshade.funkysenchants.FunkysConfig.BOUND_MODS_BLOCK_CRAFTING_REPAIR.get()
                && input.items().stream().anyMatch(ModdedGear::hasBoundMod)) {
            callback.setReturnValue(ItemStack.EMPTY);
        } else {
            // Cleared rather than removed: updateEnchantments ignores items without this component.
            result.set(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        }
    }
}
