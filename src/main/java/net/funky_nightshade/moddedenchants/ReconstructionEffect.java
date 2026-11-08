package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Worn or held gear repairs itself with its own repair material (diamonds for diamond gear, planks for a shield,
 * and so on) taken from anywhere in the inventory. Each material restores a quarter of the item's max durability,
 * the same as repairing it with that material in an anvil.
 */
public final class ReconstructionEffect {
    private static final ResourceKey<Enchantment> RECONSTRUCTION_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "reconstruction")
    );
    // At most one material per item each interval, so repairs are visible rather than instant
    private static final int CHECK_INTERVAL_TICKS = 20;

    ReconstructionEffect() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
        if (player.tickCount % CHECK_INTERVAL_TICKS != 0) return;

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot == EquipmentSlot.BODY) continue; // only animals wear body armor
            ItemStack gear = player.getItemBySlot(slot);
            if (gear.isDamageableItem() && ModdedGear.netLevel(gear, RECONSTRUCTION_KEY) > 0) {
                tryRepair(player, gear);
            }
        }
    }

    private static void tryRepair(ServerPlayer player, ItemStack gear) {
        // The anvil's amount per material. Waiting until a full quarter is missing means no material is wasted.
        int repairAmount = gear.getMaxDamage() / 4;
        if (repairAmount <= 0 || gear.getDamageValue() < repairAmount) return;

        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack material = inventory.getItem(i);
            if (material.isEmpty() || material == gear || !gear.getItem().isValidRepairItem(gear, material)) continue;

            material.consume(1, player); // creative players keep their materials
            gear.setDamageValue(gear.getDamageValue() - repairAmount);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE,
                    SoundSource.PLAYERS, 0.4F, 1.0F + (player.getRandom().nextFloat() - 0.5F) * 0.2F);
            return;
        }
    }
}
