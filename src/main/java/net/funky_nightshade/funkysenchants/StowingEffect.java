package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Collection;

/**
 * Stowing (tools and weapons): what a block broken with the tool drops, or what a mob killed with the weapon drops,
 * goes straight into the player's inventory. Whatever doesn't fit drops on the ground as usual. A kill made from
 * range (an arrow, a crossbow bolt, a thrown trident) costs an ender pearl for each drop stowed; once the pearls run
 * out, the rest drop as usual. A trident used in melee stows for free. A thrown trident teleports itself back into
 * the inventory 5 seconds after the throw, for an ender pearl (see {@link #onTridentTick}).
 * <p>
 * Works with Tree Feller, whose logs and leaves are each broken as the player would break them, with the axe. Runs
 * last, so other mods' changes to the drops (and cancelling them) come first.
 */
public final class StowingEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "stowing")
    );

    private static final java.util.Map<ServerPlayer, Long> LAST_SOUND = new java.util.WeakHashMap<>();
    /** ...and, if it couldn't (no room or no pearl), tries again this often. */
    private static final int TRIDENT_RETRY_TICKS = 20;

    StowingEffect() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player)) return;
        if (ModdedGear.netLevel(event.getTool(), KEY) <= 0) return;
        stow(player, event.getDrops());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDrops(LivingDropsEvent event) {
        Kill kill = forKill(event.getSource());
        if (kill != null) stow(kill.player(), event.getDrops(), kill.ranged());
    }

    /** Who stows a kill's drops, and whether they come in by ender pearl (a kill from range). */
    record Kill(ServerPlayer player, boolean ranged) {}

    /**
     * The player who stows the drops of a kill made with this damage, or null if it wasn't made with Stowing. Decide it
     * at the kill, while the killer still holds the weapon they made it with.
     */
    static Kill forKill(DamageSource source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) return null;
        // The weapon the kill was made with: the bow or crossbow for an arrow, otherwise what's in hand
        ItemStack weapon = source.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) weapon = player.getMainHandItem();
        if (ModdedGear.netLevel(weapon, KEY) <= 0) return null;
        // A kill from range (an arrow, a bolt, a thrown trident) pulls its drops in by ender pearl
        return new Kill(player, source.getDirectEntity() != player);
    }

    private static void stow(ServerPlayer player, Collection<ItemEntity> drops) {
        stow(player, drops, false);
    }

    /** Stows drops that come later from a kill (Dismemberment's severed parts), if its killer is still around. */
    static void stow(Kill kill, Collection<ItemEntity> drops) {
        if (kill.player().isRemoved() || !kill.player().isAlive()) return;
        stow(kill.player(), drops, kill.ranged());
    }

    /**
     * Puts as much of each drop as fits into the player's inventory; the rest stays a drop. With {@code ranged},
     * each drop stowed teleports in with an ender pearl sound and uses up an ender pearl (not in creative) from the inventory, and once they run out the rest drop as usual.
     */
    private static void stow(ServerPlayer player, Collection<ItemEntity> drops, boolean ranged) {
        boolean costsPearls = ranged && !player.hasInfiniteMaterials();
        boolean stowed = false;
        var iterator = drops.iterator();
        while (iterator.hasNext()) {
            ItemEntity drop = iterator.next();
            int pearlSlot = costsPearls ? pearlSlot(player) : -1;
            if (costsPearls && pearlSlot < 0) break;
            ItemStack stack = drop.getItem().copy();
            int before = stack.getCount();
            player.getInventory().add(stack);
            if (stack.getCount() == before) continue;
            if (costsPearls) player.getInventory().getItem(pearlSlot).shrink(1);
            stowed = true;
            // Pulled in by ender pearl: it teleports away from where it dropped
            if (ranged) player.level().playSound(null, drop.getX(), drop.getY(), drop.getZ(),
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.0F + player.getRandom().nextFloat() * 0.2F);
            if (stack.isEmpty()) {
                iterator.remove();
            } else {
                drop.setItem(stack);
            }
        }
        if (stowed && costsPearls) player.inventoryMenu.broadcastChanges();
        // And arrives with the player
        if (stowed && ranged) player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.0F + player.getRandom().nextFloat() * 0.2F);
        // One pickup sound a tick at most, or a falling tree would rattle off one a block
        long now = player.level().getGameTime();
        if (stowed && LAST_SOUND.getOrDefault(player, -1L) != now) {
            LAST_SOUND.put(player, now);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP,
                    SoundSource.PLAYERS, 0.2F, (player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 1.4F + 2.0F);
        }
    }

    /**
     * A thrown Stowing trident comes back by ender pearl: 5 seconds after the throw it teleports into its thrower's
     * inventory, for a pearl (free in creative). With no room or no pearl it stays put, and tries again every second.
     * Only a trident its thrower could pick up (not a creative throw's copy), and not one flying home on Loyalty.
     */
    @SubscribeEvent
    public void onTridentTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ThrownTrident trident) || trident.level().isClientSide
                || trident.tickCount < FunkysConfig.TUNING_STOWING_TRIDENT_RETURN_TIME.get()
                || (trident.tickCount - FunkysConfig.TUNING_STOWING_TRIDENT_RETURN_TIME.get()) % TRIDENT_RETRY_TICKS != 0
                || trident.pickup != AbstractArrow.Pickup.ALLOWED || trident.isNoPhysics()
                || !(trident.getOwner() instanceof ServerPlayer player) || !player.isAlive()) return;
        ItemStack stack = trident.getPickupItemStackOrigin();
        if (ModdedGear.netLevel(stack, KEY) <= 0) return;
        Inventory inventory = player.getInventory();
        if (inventory.getFreeSlot() < 0) return;
        boolean costsPearl = !player.hasInfiniteMaterials();
        int pearlSlot = costsPearl ? pearlSlot(player) : -1;
        if (costsPearl && pearlSlot < 0) return;
        if (!inventory.add(stack.copy())) return;
        if (costsPearl) inventory.getItem(pearlSlot).shrink(1);
        player.inventoryMenu.broadcastChanges();
        // Teleports away from where it lay, and arrives with the player
        player.level().playSound(null, trident.getX(), trident.getY(), trident.getZ(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.6F, 1.0F + player.getRandom().nextFloat() * 0.2F);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.6F, 1.0F + player.getRandom().nextFloat() * 0.2F);
        trident.discard();
    }

    /** The inventory slot of an ender pearl to pay with, or -1 if the player has none. */
    private static int pearlSlot(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(Items.ENDER_PEARL)) return i;
        }
        return -1;
    }
}
