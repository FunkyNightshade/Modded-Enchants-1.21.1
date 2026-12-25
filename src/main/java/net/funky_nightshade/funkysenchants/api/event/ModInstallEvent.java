package net.funky_nightshade.funkysenchants.api.event;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} as a mod goes into gear.
 */
public abstract class ModInstallEvent extends Event {
    private final Player player;
    private final ItemStack gear;
    private final ItemStack mod;
    private final int slot;

    protected ModInstallEvent(Player player, ItemStack gear, ItemStack mod, int slot) {
        this.player = player;
        this.gear = gear;
        this.mod = mod;
        this.slot = slot;
    }

    /** Who is installing it. */
    public Player getPlayer() {
        return player;
    }

    /** The gear it goes into. Don't change it. */
    public ItemStack getGear() {
        return gear;
    }

    /** The mod item (an enchant mod, a tainted mod or a lens; never a book). Don't change it. */
    public ItemStack getMod() {
        return mod;
    }

    /** The mod slot, from 0. */
    public int getSlot() {
        return slot;
    }

    /**
     * Asked whenever the mod is checked against a slot, once the mod's own rules (compatibility, drain) allow it:
     * cancel to refuse it. Asked at the modding bench, and for a mod book put onto gear in an anvil. Asked on both the
     * server and the client (which flashes the refusal): the server decides, so refuse it the same way on both. May
     * be asked many times for one install, and for installs that never happen: decide here, act in {@link Post}.
     */
    public static class Pre extends ModInstallEvent implements ICancellableEvent {
        public Pre(Player player, ItemStack gear, ItemStack mod, int slot) {
            super(player, gear, mod, slot);
        }
    }

    /** After a mod has gone into gear at the modding bench. Server only. */
    public static class Post extends ModInstallEvent {
        public Post(Player player, ItemStack gear, ItemStack mod, int slot) {
            super(player, gear, mod, slot);
        }
    }
}