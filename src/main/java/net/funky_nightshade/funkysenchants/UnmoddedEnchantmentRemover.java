package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Turns enchantments outside the mod system (vanilla or any mod's) into bound mods, which an Unbinding Compound can unbind
 * at a modding bench. Only items that can't take mods and still carry enchantments (like enchanted books) are deleted. Creative
 * players keep what they hold, for testing. Mobs keep their enchanted gear, all of it turned into bound mods.
 */
public class UnmoddedEnchantmentRemover {
    private static final int INVENTORY_SWEEP_INTERVAL_TICKS = 20;

    // Catches anything the other routes miss: commands, old items, chests filled before this was added.
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative()
                || player.tickCount % INVENTORY_SWEEP_INTERVAL_TICKS != 0) return;

        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!keepsForeignEnchantments(inventory.getItem(slot), player.level())) {
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }
    }

    // Mob equipment is dropped without going through a loot table, so the loot modifier never sees it.
    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;

        if (event.getEntity() instanceof ItemEntity item) {
            if (!keepsForeignEnchantments(item.getItem(), event.getLevel())) event.setCanceled(true);
        } else if (event.getEntity() instanceof Mob mob) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (!keepsMobEnchantments(mob.getItemBySlot(slot), event.getLevel())) {
                    mob.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
        }
    }

    // Villagers save their offers, so ones generated before this was added have to be purged too.
    @SubscribeEvent
    public void onMerchantInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide && event.getTarget() instanceof AbstractVillager merchant) {
            merchant.getOffers().removeIf(offer -> !keepsForeignEnchantments(offer.getResult(), event.getLevel()));
        }
    }

    /**
     * A mob's equipment keeps all its enchantments, vanilla ones included, installed as bound mods, so enchanted armor
     * and weapons still spawn on mobs (and drop from them) playing by the mod rules. Only what can't take mods goes.
     */
    static boolean keepsMobEnchantments(ItemStack stack, Level level) {
        if (!ModdedGear.hasUnmoddedEnchantments(stack)) return true;
        if (ModdedGear.isModdable(stack)) {
            ModdedGear.installUnmoddedEnchantments(stack, level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT),
                    FunkysConfig.BIND_FOUND_ENCHANTMENTS.get(), key -> true);
        }
        return !ModdedGear.hasUnmoddedEnchantments(stack);
    }

    /**
     * Installs the enchantments other mods put on this gear as bound mods, then says whether the stack may stay:
     * false if it still has enchantments outside the mod system (vanilla ones, or an enchanted book).
     */
    private static boolean keepsForeignEnchantments(ItemStack stack, Level level) {
        if (!ModdedGear.hasUnmoddedEnchantments(stack)) return true;
        if (ModdedGear.isModdable(stack)) {
            ModdedGear.installUnmoddedEnchantments(stack, level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT),
                    FunkysConfig.BIND_FOUND_ENCHANTMENTS.get(), key -> true);
        }
        return !ModdedGear.hasUnmoddedEnchantments(stack);
    }
}
