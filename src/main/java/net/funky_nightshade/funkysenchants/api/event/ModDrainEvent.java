package net.funky_nightshade.funkysenchants.api.event;

import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/**
 * Fired on {@link net.neoforged.neoforge.common.NeoForge#EVENT_BUS} whenever a mod's drain (the points it takes up on
 * gear) is worked out: at the modding bench, on the mod's card and in its tooltip. Change it with {@link #setDrain}.
 * <p>
 * Fired on both the server and the client: the server's drain is the one that decides whether a mod fits, so change it
 * the same way on both, or the bench's display won't match. Slot drain reductions are applied after this, to the
 * drain it ends with. Never negative.
 */
public class ModDrainEvent extends Event {
    private final ItemStack mod;
    private final int originalDrain;
    private int drain;

    public ModDrainEvent(ItemStack mod, int drain) {
        this.mod = mod;
        this.originalDrain = drain;
        this.drain = drain;
    }

    /** The mod item (an enchant mod or a tainted mod). Don't change it. */
    public ItemStack getMod() {
        return mod;
    }

    /** The drain the mod's data file and the config give it. */
    public int getOriginalDrain() {
        return originalDrain;
    }

    public int getDrain() {
        return drain;
    }

    public void setDrain(int drain) {
        this.drain = Math.max(0, drain);
    }
}