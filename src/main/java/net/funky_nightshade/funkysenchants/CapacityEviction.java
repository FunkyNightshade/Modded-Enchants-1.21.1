package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A shulker box carried by a player that holds more rows than its Capacity now gives (Capacity ground off at a
 * grindstone, or taken off or lowered at the bench) throws the extra out at once, around the player. A box that lost
 * it anywhere else still throws the rest out when it's placed (see {@link ShulkerBoxBehaviour}).
 */
public final class CapacityEviction {
    CapacityEviction() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            evict(player, inventory.getItem(slot));
        }
        // Just taken out of a grindstone or the bench, still on the cursor
        evict(player, player.containerMenu.getCarried());
    }

    private static void evict(ServerPlayer player, ItemStack box) {
        if (box.isEmpty() || !ModdedGear.isShulkerBox(box)) return;
        ItemContainerContents contents = box.get(DataComponents.CONTAINER);
        if (contents == null) return;
        int rows = CapacityShulker.rowsFor(box);
        int kept = rows * CapacityShulker.COLUMNS;
        if (contents.getSlots() <= kept) return;
        List<ItemStack> overflow = CapacityShulker.overflow(box, rows);
        List<ItemStack> keep = new ArrayList<>();
        for (int slot = 0; slot < kept; slot++) keep.add(contents.getStackInSlot(slot).copy());
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(keep));
        if (overflow.isEmpty()) return;
        for (ItemStack stack : overflow) player.drop(stack, true, false);
        player.level().playSound(null, player.blockPosition(), SoundEvents.SHULKER_BOX_OPEN, SoundSource.PLAYERS, 0.5F, 1.0F);
    }
}
