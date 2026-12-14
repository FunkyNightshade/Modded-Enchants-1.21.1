package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.CapacityShulker;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A shulker box with Capacity's extra rows open: 4 to 8 rows of box (no shulker boxes inside, as in vanilla's) above
 * the player's inventory. Each height is its own menu type, so the client knows it without being told.
 */
public class CapacityShulkerMenu extends AbstractContainerMenu {
    private final Container container;
    private final int rows;

    /** The menu type for a box this many rows tall (4 to 8). */
    public static MenuType<CapacityShulkerMenu> type(int rows) {
        return FunkysEnchants.CAPACITY_SHULKER_MENUS.get(rows - CapacityShulker.VANILLA_ROWS - 1).get();
    }

    public static CapacityShulkerMenu create(int rows, int id, Inventory inventory, Container container) {
        return new CapacityShulkerMenu(type(rows), rows, id, inventory, container);
    }

    /** The client's side, filled in by the server. */
    public static CapacityShulkerMenu client(int rows, int id, Inventory inventory) {
        return create(rows, id, inventory, new SimpleContainer(rows * CapacityShulker.COLUMNS));
    }

    private CapacityShulkerMenu(MenuType<CapacityShulkerMenu> type, int rows, int id, Inventory inventory, Container container) {
        super(type, id);
        checkContainerSize(container, rows * CapacityShulker.COLUMNS);
        this.container = container;
        this.rows = rows;
        container.startOpen(inventory.player);
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < CapacityShulker.COLUMNS; column++) {
                addSlot(new ShulkerBoxSlot(container, column + row * CapacityShulker.COLUMNS, 8 + column * 18, 18 + row * 18));
            }
        }
        int playerTop = 31 + rows * 18;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, playerTop + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, playerTop + 58));
        }
    }

    public int rows() {
        return rows;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int boxSlots = rows * CapacityShulker.COLUMNS;
        if (index < boxSlots) {
            if (!moveItemStackTo(stack, boxSlots, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, boxSlots, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        container.stopOpen(player);
    }
}
