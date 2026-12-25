package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Iterator;

/**
 * Endbound (any gear, and shulker boxes): when its player dies, gear with it goes into their ender chest instead of
 * dropping, as much as fits; what doesn't drops as usual. Gear with it about to despawn on the ground, or fallen into
 * the void, goes into its dropper's ender chest instead. Gear with it that its owner throws or drops (a thrown
 * trident included) teleports back into their inventory 5 seconds later, for an ender pearl (see
 * {@link #onReturnTick}). A shulker box with it is a doorway to an ender chest: opening
 * the placed box opens the opener's ender chest (the box's lid opens and shuts as usual), and its own contents stay
 * shut away, hoppers included (see the shulker box mixin), until Endbound comes off. Horse armor with it goes into its
 * owner's ender chest when the horse dies (see {@link #onPetDrops}).
 */
public final class EndboundEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "endbound"));

    /** A return that couldn't happen (no room or no pearl) is tried again this often. */
    private static final int RETURN_RETRY_TICKS = 20;

    EndboundEffect() {}

    /**
     * Endbound gear its owner threw or dropped comes back by ender pearl: some time after it left them (5 seconds by
     * default), it teleports into their inventory, for a pearl (free in creative). With no room or no pearl it stays
     * where it is, and tries again every second. A thrown trident counts, but not a creative throw's copy, and not one
     * already flying home on Loyalty.
     */
    @SubscribeEvent
    public void onReturnTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre event) {
        var entity = event.getEntity();
        if (entity.level().isClientSide) return;
        int returnTime = FunkysConfig.TUNING_ENDBOUND_RETURN_TIME.get();
        if (entity.tickCount < returnTime || (entity.tickCount - returnTime) % RETURN_RETRY_TICKS != 0) return;
        ServerPlayer owner;
        ItemStack stack;
        if (entity instanceof net.minecraft.world.entity.projectile.ThrownTrident trident) {
            if (trident.pickup != net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED
                    || trident.isNoPhysics() || !(trident.getOwner() instanceof ServerPlayer player)) return;
            owner = player;
            stack = trident.getPickupItemStackOrigin();
        } else if (entity instanceof ItemEntity item) {
            if (!(item.getOwner() instanceof ServerPlayer player)) return;
            owner = player;
            stack = item.getItem();
        } else {
            return;
        }
        if (stack.isEmpty() || ModdedGear.netLevel(stack, KEY) <= 0 || !owner.isAlive()) return;

        var inventory = owner.getInventory();
        if (inventory.getFreeSlot() < 0) return;
        boolean costsPearl = !owner.hasInfiniteMaterials();
        int pearlSlot = costsPearl ? StowingEffect.pearlSlot(owner) : -1;
        if (costsPearl && pearlSlot < 0) return;
        if (!inventory.add(stack.copy())) return;
        if (costsPearl) inventory.getItem(pearlSlot).shrink(1);
        owner.inventoryMenu.broadcastChanges();
        // Teleports away from where it lay, and arrives with its owner
        var level = owner.level();
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.0F + owner.getRandom().nextFloat() * 0.2F);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.0F + owner.getRandom().nextFloat() * 0.2F);
        entity.discard();
    }

    /** Runs early, so the gear is in the ender chest before graves and other drop handlers take the drops. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPlayerDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        PlayerEnderChestContainer enderChest = player.getEnderChestInventory();
        for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
            ItemEntity drop = it.next();
            ItemStack stack = drop.getItem();
            if (stack.isEmpty() || ModdedGear.netLevel(stack, KEY) <= 0) continue;
            ItemStack rest = enderChest.addItem(stack.copy());
            if (rest.isEmpty()) {
                it.remove();
            } else {
                drop.setItem(rest);
                // Death drops have no thrower: this one does, so it knows whose ender chest to go to if it despawns
                drop.setThrower(player);
            }
        }
    }

    /**
     * A pet's Endbound armor goes into its owner's ender chest when the pet dies, as much as fits, with an enderman's
     * teleport where it fell; what doesn't fit drops as usual. A pet that's saved from dying (Phoenix, Resurrection, a
     * totem) never drops anything, so its armor stays on. Needs the owner online, since their ender chest is theirs.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPetDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.Mob pet) || !ArmoredPets.isArmoredPetType(pet)) return;
        if (!(ArmoredPets.owner(pet) instanceof ServerPlayer owner)
                || !(pet.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        boolean sent = false;
        for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
            ItemEntity drop = it.next();
            ItemStack stack = drop.getItem();
            if (stack.isEmpty() || ModdedGear.netLevel(stack, KEY) <= 0) continue;
            ItemStack rest = owner.getEnderChestInventory().addItem(stack.copy());
            if (rest.getCount() == stack.getCount()) continue;
            sent = true;
            if (rest.isEmpty()) it.remove();
            else drop.setItem(rest);
        }
        if (sent) {
            level.playSound(null, pet.getX(), pet.getY(), pet.getZ(), net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
                    net.minecraft.sounds.SoundSource.NEUTRAL, 0.5F, 1.0F);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, pet.getX(), pet.getY() + 0.5, pet.getZ(),
                    24, 0.4, 0.5, 0.4, 0.5);
        }
    }

    /**
     * Endbound gear left lying until it would despawn goes into the ender chest of whoever dropped it (thrown, or left
     * from their death) instead, as much as fits, with an enderman's teleport. The rest despawns as usual, and so does
     * all of it if its owner isn't online.
     */
    @SubscribeEvent
    public void onItemExpire(net.neoforged.neoforge.event.entity.item.ItemExpireEvent event) {
        // What went in is gone from the ground; the rest despawns as it was going to
        rescue(event.getEntity());
    }

    /**
     * The same for Endbound gear fallen into the void: caught on the tick before the game deletes it (64 blocks below
     * the bottom of the world), and what doesn't fit is deleted as usual.
     */
    @SubscribeEvent
    public void onItemTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ItemEntity item) || item.level().isClientSide) return;
        if (item.getY() >= item.level().getMinBuildHeight() - 64) return;
        if (rescue(item)) item.discard();
    }

    /**
     * Puts as much of a dropped Endbound stack as fits into its dropper's ender chest, with an enderman's teleport,
     * leaving the rest on the item. True if all of it went in.
     */
    private static boolean rescue(ItemEntity item) {
        ItemStack stack = item.getItem();
        if (stack.isEmpty() || ModdedGear.netLevel(stack, KEY) <= 0) return false;
        if (!(item.getOwner() instanceof ServerPlayer owner) || !(item.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        ItemStack rest = owner.getEnderChestInventory().addItem(stack.copy());
        if (rest.getCount() == stack.getCount()) return false;
        level.playSound(null, item.getX(), item.getY(), item.getZ(), net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.5F, 1.0F);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, item.getX(), item.getY() + 0.25, item.getZ(),
                24, 0.2, 0.25, 0.2, 0.5);
        if (rest.isEmpty()) return true;
        item.setItem(rest);
        return false;
    }

    /** Whether a placed shulker box was Endbound when it was placed. */
    public static boolean isEndbound(BlockEntity box) {
        if (box.components().isEmpty()) return false;
        // The box keeps the item's other components (its mods among them) while it's placed
        ItemStack probe = new ItemStack(Items.SHULKER_BOX);
        probe.applyComponents(box.components());
        return ModdedGear.netLevel(probe, KEY) > 0;
    }

    /** Opening an Endbound shulker box opens the opener's ender chest instead. */
    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!(player instanceof ServerPlayer serverPlayer) || player.isSpectator()) return;
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!(state.getBlock() instanceof ShulkerBoxBlock)) return;
        if (!(event.getLevel().getBlockEntity(event.getPos()) instanceof ShulkerBoxBlockEntity box)) return;
        // Sneaking with something in hand uses the item, as for any block
        if (player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        if (!isEndbound(box)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        // A shut box blocked from opening stays shut, as vanilla's does
        if (box.getAnimationStatus() == ShulkerBoxBlockEntity.AnimationStatus.CLOSED) {
            var lid = Shulker.getProgressDeltaAabb(1.0F, state.getValue(ShulkerBoxBlock.FACING), 0.0F, 0.5F)
                    .move(event.getPos()).deflate(1.0E-6);
            if (!event.getLevel().noCollision(lid)) return;
        }
        Container view = new EnderView(serverPlayer.getEnderChestInventory(), box);
        serverPlayer.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, view),
                Component.translatable("container.enderchest")));
        player.awardStat(Stats.OPEN_ENDERCHEST);
    }

    /**
     * The opener's ender chest, seen through the box: everything goes to the ender chest, except opening and closing,
     * which open and close the box's lid, and staying in reach of it.
     */
    private record EnderView(PlayerEnderChestContainer enderChest, ShulkerBoxBlockEntity box) implements Container {
        @Override public int getContainerSize() { return enderChest.getContainerSize(); }
        @Override public boolean isEmpty() { return enderChest.isEmpty(); }
        @Override public ItemStack getItem(int slot) { return enderChest.getItem(slot); }
        @Override public ItemStack removeItem(int slot, int amount) { return enderChest.removeItem(slot, amount); }
        @Override public ItemStack removeItemNoUpdate(int slot) { return enderChest.removeItemNoUpdate(slot); }
        @Override public void setItem(int slot, ItemStack stack) { enderChest.setItem(slot, stack); }
        @Override public void setChanged() { enderChest.setChanged(); }
        @Override public void clearContent() { enderChest.clearContent(); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return enderChest.canPlaceItem(slot, stack); }
        // The box's lid and sounds, with an ender chest's sounds over them, on the first to open and the last to close
        @Override
        public void startOpen(Player player) {
            box.startOpen(player);
            if (!player.isSpectator() && ((CapacityShulker) box).funkysenchants$openers() == 1) {
                enderSound(net.minecraft.sounds.SoundEvents.ENDER_CHEST_OPEN);
            }
        }

        @Override
        public void stopOpen(Player player) {
            box.stopOpen(player);
            if (!player.isSpectator() && ((CapacityShulker) box).funkysenchants$openers() <= 0) {
                enderSound(net.minecraft.sounds.SoundEvents.ENDER_CHEST_CLOSE);
            }
        }

        private void enderSound(net.minecraft.sounds.SoundEvent sound) {
            if (box.getLevel() == null) return;
            box.getLevel().playSound(null, box.getBlockPos(), sound, net.minecraft.sounds.SoundSource.BLOCKS, 0.5F,
                    box.getLevel().random.nextFloat() * 0.1F + 0.9F);
        }

        @Override
        public boolean stillValid(Player player) {
            return !box.isRemoved() && Container.stillValidBlockEntity(box, player);
        }
    }
}
