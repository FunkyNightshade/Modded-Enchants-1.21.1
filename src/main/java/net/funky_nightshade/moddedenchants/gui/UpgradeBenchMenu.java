package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public class UpgradeBenchMenu extends AbstractContainerMenu {
    // Layout, shared with the screen (relative to the card's top-left)
    public static final int GEAR_X = 80, GEAR_Y = 20;
    public static final int UPGRADE_BUTTON_ID = 0;

    private static final int MOD_SLOT = 0;
    private static final int INV_START = 1;
    private static final int HOTBAR_END = INV_START + 36;

    private final ContainerLevelAccess access;
    private final Player player;
    private final Container gearContainer = new SimpleContainer(1);

    // Client factory (MenuType)
    public UpgradeBenchMenu(int id, Inventory inv) {
        this(id, inv, ContainerLevelAccess.NULL);
    }

    public UpgradeBenchMenu(int id, Inventory inv, ContainerLevelAccess access) {
        super(ModdedEnchants.UPGRADE_BENCH_MENU.get(), id);
        this.access = access;
        this.player = inv.player;

        addSlot(new Slot(gearContainer, 0, GEAR_X, GEAR_Y) {
            @Override
            public boolean mayPlace(ItemStack s) {
                return isModItem(s);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 84 + r * 18));
        for (int c = 0; c < 9; c++)
            addSlot(new Slot(inv, c, 8 + c * 18, 142));
    }

    public boolean hasMod() {
        return !gearContainer.getItem(0).isEmpty();
    }

    public ItemStack modStack() {
        return gearContainer.getItem(0);
    }

    public int maxModLevel() {
        SpecialModType special = modStack().get(ModdedEnchants.SPECIAL_MOD.get());
        if (special != null) return special.maxLevel();
        EnchantMod mod = modStack().get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return 0;

        ModSettings settings = ModSettingsManager.get(mod.enchantment());
        if (settings.maxLevel() > 0) return settings.maxLevel();

        return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .get(mod.enchantment())
                .map(holder -> holder.value().getMaxLevel())
                .orElse(1);
    }

    public long upgradeCost() {
        EnchantMod mod = modStack().get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return 4L;
        if (mod.level() >= 62) return Long.MAX_VALUE;
        return 4L << (mod.level() - 1);
    }

    public boolean canUpgrade() {
        EnchantMod mod = modStack().get(ModdedEnchants.ENCHANT_MOD.get());
        return mod != null && mod.level() < maxModLevel() && player.experienceLevel >= upgradeCost();
    }

    private static boolean isModItem(ItemStack s) {
        return s.is(ModdedEnchants.ENCHANT_MOD_ITEM.get());
    }

    // ---- standard menu plumbing ----

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != UPGRADE_BUTTON_ID || player != this.player || player.level().isClientSide || !canUpgrade()) {
            return false;
        }

        ItemStack stack = modStack();
        EnchantMod mod = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return false;

        player.giveExperienceLevels(-(int) upgradeCost());
        stack.set(ModdedEnchants.ENCHANT_MOD.get(), mod.withLevel(mod.level() + 1));
        slots.get(MOD_SLOT).setChanged();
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

        if (index < INV_START) { // bench -> inventory
            if (!moveItemStackTo(stack, INV_START, HOTBAR_END, true)) return ItemStack.EMPTY;
        } else if (isModItem(stack)) { // inventory -> mod slot
            if (!moveItemStackTo(stack, MOD_SLOT, INV_START, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModdedEnchants.UPGRADE_BENCH_BLOCK.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, gearContainer)); // gear goes back to the player
    }
}
