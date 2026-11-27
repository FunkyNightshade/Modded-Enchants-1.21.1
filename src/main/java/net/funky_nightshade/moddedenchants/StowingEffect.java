package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import java.util.Collection;

/**
 * Stowing (tools and weapons): what a block broken with the tool drops, or what a mob killed with the weapon drops,
 * goes straight into the player's inventory. Whatever doesn't fit drops on the ground as usual. A kill made from
 * range (an arrow, a crossbow bolt, a thrown trident) costs an ender pearl for each drop stowed; once the pearls run
 * out, the rest drop as usual. A trident used in melee stows for free.
 * <p>
 * Works with Tree Feller, whose logs and leaves are each broken as the player would break them, with the axe. Runs
 * last, so other mods' changes to the drops (and cancelling them) come first.
 */
public final class StowingEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "stowing")
    );

    private static final java.util.Map<ServerPlayer, Long> LAST_SOUND = new java.util.WeakHashMap<>();

    StowingEffect() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player)) return;
        if (ModdedGear.netLevel(event.getTool(), KEY) <= 0) return;
        stow(player, event.getDrops());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDrops(LivingDropsEvent event) {
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) return;
        // The weapon the kill was made with: the bow or crossbow for an arrow, otherwise what's in hand
        ItemStack weapon = source.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) weapon = player.getMainHandItem();
        if (ModdedGear.netLevel(weapon, KEY) <= 0) return;
        // A kill from range (an arrow, a bolt, a thrown trident) pulls its drops in by ender pearl
        boolean ranged = source.getDirectEntity() != player;
        stow(player, event.getDrops(), ranged);
    }

    private static void stow(ServerPlayer player, Collection<ItemEntity> drops) {
        stow(player, drops, false);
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

    /** The inventory slot of an ender pearl to pay with, or -1 if the player has none. */
    private static int pearlSlot(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(Items.ENDER_PEARL)) return i;
        }
        return -1;
    }
}
