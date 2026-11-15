package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModAdvancements;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.TaintedModSettingsManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class RerollTableMenu extends AbstractContainerMenu {
    public static final int REROLL_BUTTON_ID = 0;

    private static final int MOD_SLOT = 0;
    private static final int LAPIS_SLOT = 1;
    private static final int INV_START = 2;
    private static final int INV_END = INV_START + 36;

    private final ContainerLevelAccess access;
    private final Player player;
    private final Container container = new SimpleContainer(2);

    public RerollTableMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    public RerollTableMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(ModdedEnchants.REROLL_TABLE_MENU.get(), id);
        this.access = access;
        this.player = inventory.player;

        addSlot(new Slot(container, MOD_SLOT, 62, 20) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())
                        && stack.has(ModdedEnchants.TAINTED_MOD.get());
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addSlot(new Slot(container, LAPIS_SLOT, 104, 20) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.LAPIS_LAZULI);
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, 84 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, 142));
        }
    }

    public int rerollCost() {
        ItemStack card = container.getItem(MOD_SLOT);
        int completedRolls = card.getOrDefault(ModdedEnchants.TAINTED_MOD_REROLLS.get(), 0);
        return 1 << Math.min(completedRolls, 4);
    }

    public boolean hasMod() {
        return container.getItem(MOD_SLOT).has(ModdedEnchants.TAINTED_MOD.get());
    }

    public ItemStack modStack() {
        return container.getItem(MOD_SLOT);
    }

    public boolean canReroll() {
        ItemStack card = container.getItem(MOD_SLOT);
        ItemStack lapis = container.getItem(LAPIS_SLOT);
        return !card.isEmpty()
                && card.has(ModdedEnchants.TAINTED_MOD.get())
                && lapis.getCount() >= rerollCost();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != REROLL_BUTTON_ID || player != this.player || player.level().isClientSide || !canReroll()) {
            return false;
        }

        ItemStack input = container.getItem(MOD_SLOT);
        TaintedMod current = input.get(ModdedEnchants.TAINTED_MOD.get());
        if (current == null) return false;

        var replacement = TaintedModSettingsManager.generate(player.level().registryAccess(), current.targetTag());
        if (replacement.isEmpty()) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("gui.moddedenchants.reroll.no_config"), true);
            return false;
        }

        int cost = rerollCost();
        int newRollCount = Math.min(4,
                input.getOrDefault(ModdedEnchants.TAINTED_MOD_REROLLS.get(), 0) + 1);
        input.set(ModdedEnchants.TAINTED_MOD.get(), replacement.get());
        input.set(ModdedEnchants.TAINTED_MOD_REROLLS.get(), newRollCount);
        ModAdvancements.award(player, ModAdvancements.REROLL_TAINTED);
        container.removeItem(LAPIS_SLOT, cost);
        slots.get(MOD_SLOT).setChanged();
        slots.get(LAPIS_SLOT).setChanged();
        access.execute((level, pos) ->
                level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.0F));
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < INV_START) {
            if (!moveItemStackTo(stack, INV_START, INV_END, true)) return ItemStack.EMPTY;
        } else if (stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())
                && stack.has(ModdedEnchants.TAINTED_MOD.get())) {
            if (!moveItemStackTo(stack, MOD_SLOT, MOD_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (stack.is(Items.LAPIS_LAZULI)) {
            if (!moveItemStackTo(stack, LAPIS_SLOT, LAPIS_SLOT + 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModdedEnchants.REROLL_TABLE_BLOCK.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, container));
    }
}
