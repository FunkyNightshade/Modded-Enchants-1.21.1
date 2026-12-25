package net.funky_nightshade.funkysenchants.api.event;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} as a mod comes out of gear at the modding bench,
 * taken out or swapped for another.
 */
public abstract class ModRemoveEvent extends Event {
    private final Player player;
    private final ItemStack gear;
    private final ItemStack mod;
    private final int slot;

    protected ModRemoveEvent(Player player, ItemStack gear, ItemStack mod, int slot) {
        this.player = player;
        this.gear = gear;
        this.mod = mod;
        this.slot = slot;
    }

    /** Who is removing it. */
    public Player getPlayer() {
        return player;
    }

    /** The gear it comes out of. Don't change it. */
    public ItemStack getGear() {
        return gear;
    }

    /** The mod item. Don't change it. */
    public ItemStack getMod() {
        return mod;
    }

    /** The mod slot, from 0. */
    public int getSlot() {
        return slot;
    }

    /**
     * Asked whenever the bench checks whether the mod can be taken out (bound slots, and Capacity holding up a
     * shulker box's rows, already can't): cancel to keep it in. Asked on both the server and the client: refuse it
     * the same way on both. May be asked many times: decide here, act in {@link Post}.
     */
    public static class Pre extends ModRemoveEvent implements ICancellableEvent {
        public Pre(Player player, ItemStack gear, ItemStack mod, int slot) {
            super(player, gear, mod, slot);
        }
    }

    /** After a mod has come out of gear. Server only. */
    public static class Post extends ModRemoveEvent {
        public Post(Player player, ItemStack gear, ItemStack mod, int slot) {
            super(player, gear, mod, slot);
        }
    }
}