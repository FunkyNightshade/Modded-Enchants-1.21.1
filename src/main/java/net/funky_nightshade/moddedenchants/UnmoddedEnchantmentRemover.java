package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Deletes items enchanted outside the mod system. Creative players keep what they hold, for testing. */
public class UnmoddedEnchantmentRemover {
    private static final int INVENTORY_SWEEP_INTERVAL_TICKS = 20;

    // Catches anything the other routes miss: commands, old items, chests filled before this was added.
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative()
                || player.tickCount % INVENTORY_SWEEP_INTERVAL_TICKS != 0) return;

        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (ModdedGear.hasUnmoddedEnchantments(inventory.getItem(slot))) {
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }
    }

    // Mob equipment is dropped without going through a loot table, so the loot modifier never sees it.
    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;

        if (event.getEntity() instanceof ItemEntity item) {
            if (ModdedGear.hasUnmoddedEnchantments(item.getItem())) event.setCanceled(true);
        } else if (event.getEntity() instanceof Mob mob) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (ModdedGear.hasUnmoddedEnchantments(mob.getItemBySlot(slot))) {
                    mob.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
        }
    }

    // Villagers save their offers, so ones generated before this was added have to be purged too.
    @SubscribeEvent
    public void onMerchantInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide && event.getTarget() instanceof AbstractVillager merchant) {
            merchant.getOffers().removeIf(offer -> ModdedGear.hasUnmoddedEnchantments(offer.getResult()));
        }
    }
}
