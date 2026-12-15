package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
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
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * Worn or held gear repairs itself with its own repair material (diamonds for diamond gear, planks for a shield,
 * modded gear's own material too) taken from anywhere in the inventory, plus any extra materials the config lists
 * (string for bows, prismarine shards for tridents, netherite scrap for netherite gear by default). How much one
 * restores is configurable; the gear's own material restores a quarter by default, the same as in an anvil. Mobs have no inventory, so theirs is repaired with what
 * they hold: a zombie in iron armor that picks up an iron ingot uses it on the armor.
 */
public final class ReconstructionEffect {
    private static final ResourceKey<Enchantment> RECONSTRUCTION_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "reconstruction")
    );
    // At most one material per item each interval, so repairs are visible rather than instant
    private static final int CHECK_INTERVAL_TICKS = 20;

    /** A configured repair material: which gear it works on, what it is, and the share of max durability one restores. */
    public record Material(Predicate<ItemStack> gear, Predicate<ItemStack> material, double share) {
        /** Parses "gear material share"; gear is an item id, #tag or @item (anything that item repairs). */
        @Nullable
        public static Material parse(String entry) {
            String[] parts = entry.trim().split("\\s+");
            if (parts.length != 3) return null;
            double share;
            try {
                share = Double.parseDouble(parts[2]);
            } catch (NumberFormatException e) {
                return null;
            }
            if (share <= 0) return null;
            Predicate<ItemStack> gear;
            if (parts[0].startsWith("@")) {
                ResourceLocation repairItem = ResourceLocation.tryParse(parts[0].substring(1));
                if (repairItem == null) return null;
                gear = stack -> BuiltInRegistries.ITEM.getOptional(repairItem)
                        .map(item -> stack.getItem().isValidRepairItem(stack, new ItemStack(item))).orElse(false);
            } else {
                gear = matcher(parts[0]);
            }
            Predicate<ItemStack> material = matcher(parts[1]);
            return gear == null || material == null ? null : new Material(gear, material, share);
        }

        /** Matches an item id or #tag. Ids of items that aren't installed just never match. */
        @Nullable
        private static Predicate<ItemStack> matcher(String text) {
            if (text.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(text.substring(1));
                if (tagId == null) return null;
                TagKey<Item> tag = TagKey.create(Registries.ITEM, tagId);
                return stack -> stack.is(tag);
            }
            ResourceLocation id = ResourceLocation.tryParse(text);
            if (id == null) return null;
            return stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
        }
    }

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
        // A conscript's hidden material slot first, then whatever is in its hands
        ItemStack hidden = ConscriptionEffect.hiddenMaterial(mob);
        List<ItemStack> materials = List.of(hidden, mob.getItemInHand(InteractionHand.MAIN_HAND),
                mob.getItemInHand(InteractionHand.OFF_HAND));
        if (materials.stream().allMatch(ItemStack::isEmpty)) return;

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack gear = mob.getItemBySlot(slot);
            if (hasReconstruction(gear)) tryRepair(mob, gear, materials);
        }
        if (!hidden.isEmpty()) ConscriptionEffect.setHiddenMaterial(mob, hidden);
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

    /** Whether this gear has Reconstruction and this material can repair it: its own, or one the config lists. */
    static boolean repairs(ItemStack gear, ItemStack material) {
        return hasReconstruction(gear) && !material.isEmpty() && repairAmount(gear, material) > 0;
    }

    /** Durability one of this material restores, or 0 if it can't repair the gear. The best match wins. */
    private static int repairAmount(ItemStack gear, ItemStack material) {
        double share = 0;
        // The gear's own repair material, vanilla or modded (the anvil's amount is a quarter)
        if (gear.getItem().isValidRepairItem(gear, material)) {
            share = FunkysConfig.TUNING_RECONSTRUCTION_OWN_MATERIAL_REPAIR.get();
        }
        for (Material entry : FunkysConfig.TUNING_RECONSTRUCTION_MATERIALS.get()) {
            if (entry.share() > share && entry.material().test(material) && entry.gear().test(gear)) {
                share = entry.share();
            }
        }
        return (int) Math.min(gear.getMaxDamage(), Math.floor(gear.getMaxDamage() * share));
    }

    /** Uses the first repair material among the given stacks, taking it from them. */
    private static void tryRepair(LivingEntity owner, ItemStack gear, List<ItemStack> materials) {
        for (ItemStack material : materials) {
            if (material.isEmpty() || material == gear) continue;
            int repairAmount = repairAmount(gear, material);
            // Waiting until that much is missing means no material is wasted
            if (repairAmount <= 0 || gear.getDamageValue() < repairAmount) continue;

            material.consume(1, owner); // creative players keep their materials
            gear.setDamageValue(gear.getDamageValue() - repairAmount);
            owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.SMITHING_TABLE_USE,
                    owner.getSoundSource(), 0.4F, 1.0F + (owner.getRandom().nextFloat() - 0.5F) * 0.2F);
            return;
        }
    }
}
