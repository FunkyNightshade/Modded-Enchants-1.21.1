package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Worn or held gear repairs itself with its own repair material (diamonds for diamond gear, planks for a shield,
 * and so on) taken from anywhere in the inventory. Gear the game gives no repair material gets one here: string for
 * bows, crossbows and fishing rods, and prismarine shards for tridents. Each material restores a quarter of the item's max durability,
 * the same as repairing it with that material in an anvil. Mobs have no inventory, so theirs is repaired with what
 * they hold: a zombie in iron armor that picks up an iron ingot uses it on the armor.
 */
public final class ReconstructionEffect {
    private static final ResourceKey<Enchantment> RECONSTRUCTION_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "reconstruction")
    );
    // At most one material per item each interval, so repairs are visible rather than instant
    private static final int CHECK_INTERVAL_TICKS = 20;

    /** Gear with no vanilla repair material, and the one Reconstruction repairs it with. */
    private static final Map<Item, Item> MATERIALS = Map.of(
            Items.BOW, Items.STRING,
            Items.CROSSBOW, Items.STRING,
            Items.FISHING_ROD, Items.STRING,
            Items.TRIDENT, Items.PRISMARINE_SHARD);

    ReconstructionEffect() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
        if (player.tickCount % CHECK_INTERVAL_TICKS != 0) return;

        List<ItemStack> inventory = inventoryOf(player);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot == EquipmentSlot.BODY) continue; // only animals wear body armor
            ItemStack gear = player.getItemBySlot(slot);
            if (hasReconstruction(gear)) tryRepair(player, gear, inventory);
        }
        // Wolf armor nearby is repaired from its owner's inventory (armadillo scutes)
        for (net.minecraft.world.entity.animal.Wolf wolf : WolfArmorEffects.armoredWolvesNear(player)) {
            ItemStack armor = wolf.getBodyArmorItem();
            if (hasReconstruction(armor)) tryRepair(player, armor, inventory);
        }
    }

    @SubscribeEvent
    public void onMobTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !mob.isAlive()
                || mob.tickCount % CHECK_INTERVAL_TICKS != 0) return;
        List<ItemStack> hands = List.of(mob.getItemInHand(InteractionHand.MAIN_HAND),
                mob.getItemInHand(InteractionHand.OFF_HAND));
        if (hands.get(0).isEmpty() && hands.get(1).isEmpty()) return;

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack gear = mob.getItemBySlot(slot);
            if (hasReconstruction(gear)) tryRepair(mob, gear, hands);
        }
    }

    private static boolean hasReconstruction(ItemStack gear) {
        return gear.isDamageableItem() && ModdedGear.netLevel(gear, RECONSTRUCTION_KEY) > 0;
    }

    private static List<ItemStack> inventoryOf(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        List<ItemStack> stacks = new ArrayList<>(inventory.getContainerSize());
        for (int i = 0; i < inventory.getContainerSize(); i++) stacks.add(inventory.getItem(i));
        return stacks;
    }

    private static boolean repairsWith(ItemStack gear, ItemStack material) {
        Item own = MATERIALS.get(gear.getItem());
        return own != null ? material.is(own) : gear.getItem().isValidRepairItem(gear, material);
    }

    /** Uses the first repair material among the given stacks, taking it from them. */
    private static void tryRepair(LivingEntity owner, ItemStack gear, List<ItemStack> materials) {
        // The anvil's amount per material. Waiting until a full quarter is missing means no material is wasted.
        int repairAmount = gear.getMaxDamage() / 4;
        if (repairAmount <= 0 || gear.getDamageValue() < repairAmount) return;

        for (ItemStack material : materials) {
            if (material.isEmpty() || material == gear || !repairsWith(gear, material)) continue;

            material.consume(1, owner); // creative players keep their materials
            gear.setDamageValue(gear.getDamageValue() - repairAmount);
            owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.SMITHING_TABLE_USE,
                    owner.getSoundSource(), 0.4F, 1.0F + (owner.getRandom().nextFloat() - 0.5F) * 0.2F);
            return;
        }
    }
}
