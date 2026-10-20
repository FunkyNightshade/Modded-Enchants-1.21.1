package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class ModMenu extends AbstractContainerMenu {
    private final ModSettings settings;
    private final int level;
    private final int maxLevel;

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel) {
        super(ModdedEnchants.MOD_MENU.get(), id); // keep whatever your menu type holder is called
        this.settings = settings;
        this.level = level;
        this.maxLevel = maxLevel;
    }

    // Client side: rebuilds the menu from the data the server wrote
    public static ModMenu fromNetwork(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        ModSettings s = ModSettings.STREAM_CODEC.decode(buf);
        int level = buf.readVarInt();
        int max = buf.readVarInt();
        return new ModMenu(id, inv, s, level, max);
    }

    public ModSettings settings() { return settings; }
    public int level() { return level; }
    public int maxLevel() { return maxLevel; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) { return true; }
}
