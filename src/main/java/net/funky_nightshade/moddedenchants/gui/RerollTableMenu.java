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
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public class RerollTableMenu extends AbstractContainerMenu {
    public static final int REROLL_BUTTON_ID = 0;

    private static final int MOD_SLOT = 0;
    private static final int LAPIS_SLOT = 1;
    private static final int INV_START = 2;
    private static final int INV_END = INV_START + 36;

    /**
     * Ticks between consecutive mod changes during a reroll spin, in order. Fast cycling
     * eases from 1 to 2 ticks, then the last changes ramp down sharply before landing.
     * Total: 113 ticks (~5.65 seconds) from click to final result.
     */
    public static final int[] SPIN_INTERVALS = {
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            3, 3, 3, 4, 6, 7, 9, 12, 15, 18
    };
    /** Ticks the final mod sits on screen before the level-up sound plays and the slot unlocks. */
    public static final int SETTLE_TICKS = 10;
    /** Number of mods shown during a spin (first one at the click); the last is the real result. */
    private static final int SPIN_STEPS = SPIN_INTERVALS.length + 1;
    /** Tick (relative to the click) at which each spin frame is shown. */
    public static final int[] SPIN_SCHEDULE = buildSpinSchedule();

    private static int[] buildSpinSchedule() {
        int[] schedule = new int[SPIN_STEPS];
        for (int k = 1; k < SPIN_STEPS; k++) {
            schedule[k] = schedule[k - 1] + SPIN_INTERVALS[k - 1];
        }
        return schedule;
    }

    private final ContainerLevelAccess access;
    private final Player player;
    private final Container container = new SimpleContainer(2);

    // Spin state. Server-authoritative; `spinning` is synced to the client via a DataSlot.
    private int spinning;
    private final List<TaintedMod> spinFrames = new ArrayList<>();
    private int spinStep;
    private int spinElapsed;
    private int pendingRollCount;
    private long lastSpinTick = Long.MIN_VALUE;

    public RerollTableMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    public RerollTableMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(ModdedEnchants.REROLL_TABLE_MENU.get(), id);
        this.access = access;
        this.player = inventory.player;

        addSlot(new Slot(container, MOD_SLOT, 61, 19) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !isSpinning()
                        && stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())
                        && stack.has(ModdedEnchants.TAINTED_MOD.get());
            }

            @Override
            public boolean mayPickup(Player player) {
                return !isSpinning();
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addSlot(new Slot(container, LAPIS_SLOT, 103, 19) {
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
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return spinning;
            }

            @Override
            public void set(int value) {
                spinning = value;
            }
        });
    }

    public boolean isSpinning() {
        return spinning != 0;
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
        return !isSpinning()
                && !card.isEmpty()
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
        pendingRollCount = Math.min(4,
                input.getOrDefault(ModdedEnchants.TAINTED_MOD_REROLLS.get(), 0) + 1);
        container.removeItem(LAPIS_SLOT, cost);
        slots.get(LAPIS_SLOT).setChanged();

        // Build the spin: random filler mods, ending on the real result.
        spinFrames.clear();
        for (int i = 0; i < SPIN_STEPS - 1; i++) {
            spinFrames.add(TaintedModSettingsManager
                    .generate(player.level().registryAccess(), current.targetTag())
                    .orElse(replacement.get()));
        }
        spinFrames.add(replacement.get());
        spinStep = 0;
        spinElapsed = 0;
        lastSpinTick = Long.MIN_VALUE;
        spinning = 1;
        return true;
    }

    @Override
    public void broadcastChanges() {
        // Called every server tick for the open menu (and also after clicks), so advance
        // the spin at most once per game tick.
        if (isSpinning() && !player.level().isClientSide) {
            long now = player.level().getGameTime();
            if (now != lastSpinTick) {
                lastSpinTick = now;
                tickSpin();
            }
        }
        super.broadcastChanges();
    }

    private void tickSpin() {
        ItemStack card = container.getItem(MOD_SLOT);
        if (card.isEmpty() || spinFrames.size() != SPIN_STEPS) {
            spinning = 0;
            spinFrames.clear();
            return;
        }

        // Advance to the latest frame that is due by now (normally at most one per tick).
        int shown = -1;
        while (spinStep < SPIN_STEPS && SPIN_SCHEDULE[spinStep] <= spinElapsed) {
            shown = spinStep++;
        }

        if (shown >= 0) {
            card.set(ModdedEnchants.TAINTED_MOD.get(), spinFrames.get(shown));
            slots.get(MOD_SLOT).setChanged();
            player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5F, 1.0F);
        }

        // Once the final mod has been on screen for SETTLE_TICKS, finish and play the level-up.
        if (spinStep == SPIN_STEPS && spinElapsed >= SPIN_SCHEDULE[SPIN_STEPS - 1] + SETTLE_TICKS) {
            finishSpin(card);
            player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        spinElapsed++;
    }

    private void finishSpin(ItemStack card) {
        card.set(ModdedEnchants.TAINTED_MOD.get(), spinFrames.get(spinFrames.size() - 1));
        card.set(ModdedEnchants.TAINTED_MOD_REROLLS.get(), pendingRollCount);
        slots.get(MOD_SLOT).setChanged();
        ModAdvancements.award(player, ModAdvancements.REROLL_TAINTED);
        spinning = 0;
        spinFrames.clear();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        if (index == MOD_SLOT && isSpinning()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < INV_START) {
            if (!moveItemStackTo(stack, INV_START, INV_END, true)) return ItemStack.EMPTY;
        } else if (stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())
                && stack.has(ModdedEnchants.TAINTED_MOD.get())) {
            if (isSpinning() || !moveItemStackTo(stack, MOD_SLOT, MOD_SLOT + 1, false)) return ItemStack.EMPTY;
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
        // Closing mid-spin still grants the rolled result.
        if (isSpinning() && !player.level().isClientSide) {
            ItemStack card = container.getItem(MOD_SLOT);
            if (!card.isEmpty() && !spinFrames.isEmpty()) finishSpin(card);
            spinning = 0;
        }
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, container));
    }
}
