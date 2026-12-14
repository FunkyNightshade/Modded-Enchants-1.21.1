package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CapacityShulker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin {
    // Capacity: a shulker box placed from an item takes its rows before the item's contents go in, and what it held
    // beyond them (only those rows' worth go in) is set aside to be thrown out
    @Inject(method = "applyComponentsFromItemStack", at = @At("HEAD"))
    private void funkysenchants$capacityRows(ItemStack stack, CallbackInfo callback) {
        if (!(this instanceof CapacityShulker box)) return;
        int rows = CapacityShulker.rowsFor(stack);
        box.funkysenchants$setRows(rows);
        box.funkysenchants$toEject().addAll(CapacityShulker.overflow(stack, rows));
    }

    // Containment and Endbound: the box can't reach its own inventory (Endbound opens onto the ender chest), so
    // whatever it was placed holding is thrown out too
    @Inject(method = "applyComponentsFromItemStack", at = @At("TAIL"))
    private void funkysenchants$hiddenInventoryEmpties(ItemStack stack, CallbackInfo callback) {
        if (!(this instanceof CapacityShulker box) || !(this instanceof net.minecraft.world.Container container)) return;
        BlockEntity self = (BlockEntity) (Object) this;
        if (!net.funky_nightshade.funkysenchants.Containment.has(self)
                && !net.funky_nightshade.funkysenchants.EndboundEffect.isEndbound(self)) return;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack held = container.removeItemNoUpdate(slot);
            if (!held.isEmpty()) box.funkysenchants$toEject().add(held);
        }
    }
}
