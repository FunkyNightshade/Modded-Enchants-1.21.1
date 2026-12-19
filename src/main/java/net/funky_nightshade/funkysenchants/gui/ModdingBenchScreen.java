package net.funky_nightshade.funkysenchants.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public class ModdingBenchScreen extends AbstractContainerScreen<ModdingBenchMenu> {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation LOCK_SPRITE =
            ResourceLocation.withDefaultNamespace("container/cartography_table/locked");
    private static final int LOCK_WIDTH = 10, LOCK_HEIGHT = 14; // the sprite's size
    // Drawn at a third of its size
    private static final float LOCK_SCALE = 1.0F / 3.0F;
    // How far below the chains' crossing the lock hangs
    private static final float LOCK_DROP = 1.5F;
    private static final ResourceLocation CHAIN_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/item/chain.png");
    // The chain in the chain item's icon: a column 3 pixels wide, from y 1 to 14
    private static final int CHAIN_U = 6, CHAIN_V = 1, CHAIN_W = 3, CHAIN_H = 14;
    /** Each chain runs corner to corner across the slot's 16x16, made of this many of the icon's chains end to end. */
    private static final int CHAIN_LENGTHS = 2;
    private static final float CHAIN_SCALE = 16.0F * Mth.SQRT_OF_TWO / (CHAIN_H * CHAIN_LENGTHS);
    private static final int LOCK_Z = 300;
    private static final ResourceLocation XP_ORB_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");
    // The smallest orb: the 8x8 pixels at the middle of the sheet's first 16x16 frame, drawn as wide as the lock
    private static final int ORB_U = 4, ORB_V = 4, ORB_PIXELS = 8;
    private static final int ORB_SIZE = 5;

    // A mod that can't go in the slot it was clicked into flashes red, with any installed mods it clashes with
    private static final int FLASHES = 3;
    private static final long FLASH_MS = 450; // each flash fades in and back out over this long
    /** How much green and blue are left at the height of a flash. */
    private static final float FLASH_GREEN_BLUE = 0.25F;
    // Slot items are drawn 100 up (and the item itself 150 more); the red copy goes just over them, under the chains
    private static final float SLOT_RED_Z = 110.0F;
    private long flashStart = -1;
    private java.util.List<Integer> flashSlots = java.util.List.of();
    /**
     * What each flashed slot held as the flash began: only that is flashed, so a mod that comes into one of those
     * slots mid-flash (another taken out or put in quickly, the server catching up) isn't caught up in it.
     */
    private java.util.Map<Integer, ItemStack> flashItems = java.util.Map.of();

    public ModdingBenchScreen(ModdingBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = TEXTURE_HEIGHT + ModdingBenchMenu.EXTRA_HEIGHT;
        this.inventoryLabelY = imageHeight - 94;
    }

    // The background texture is vanilla-sized: its plain top panel is stretched to fit the ring of mod slots by
    // drawing it in three pieces, a strip of the plain grey repeated between the top and the inventory
    private static final int TEXTURE_HEIGHT = 166;
    /** Where the texture is cut: below it, the inventory; above it, plain panel. */
    private static final int SPLIT_Y = 76;
    /** Where the plain strip drawn into the gap is taken from. */
    private static final int FILLER_V = 16;

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int extra = ModdingBenchMenu.EXTRA_HEIGHT;
        g.blit(BG, leftPos, topPos, 0f, 0f, imageWidth, SPLIT_Y, 256, 256);
        g.blit(BG, leftPos, topPos + SPLIT_Y, 0f, FILLER_V, imageWidth, extra, 256, 256);
        g.blit(BG, leftPos, topPos + SPLIT_Y + extra, 0f, SPLIT_Y, imageWidth, TEXTURE_HEIGHT - SPLIT_Y, 256, 256);

        drawSlotFrame(g, leftPos + ModdingBenchMenu.GEAR_X, topPos + ModdingBenchMenu.GEAR_Y);
        if (menu.hasGear()) {
            for (int i = 0; i < menu.slotCount(); i++) {
                drawSlotFrame(g, leftPos + slotX(i), topPos + slotY(i));
            }
        }
    }

    /** The points counter's y: centred between the lowest mod slot's frame and the inventory's top row of frames. */
    private int pointsY() {
        int lowest = ModdingBenchMenu.GEAR_Y;
        for (int i = 0; i < menu.slotCount(); i++) lowest = Math.max(lowest, slotY(i));
        int above = lowest + 17;                        // bottom edge of that slot's frame
        int below = ModdingBenchMenu.INVENTORY_Y - 1;   // top edge of the inventory's frames
        return (above + below - font.lineHeight) / 2;
    }

    private int slotX(int slot) {
        return ModdingBenchMenu.modSlotX(slot, menu.slotCount());
    }

    private int slotY(int slot) {
        return ModdingBenchMenu.modSlotY(slot, menu.slotCount());
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        if (!menu.hasGear()) {
            Component hint = Component.literal("Place gear to upgrade");
            g.drawString(font, hint, (imageWidth - font.width(hint)) / 2, ModdingBenchMenu.GEAR_Y + 22, 0x404040, false);
        } else {
            Component points = Component.translatable(
                    "gui.funkysenchants.points", menu.pointUsage(), menu.pointCapacity());
            // Under the ring of mod slots
            drawXpText(g, points, (imageWidth - font.width(points)) / 2, pointsY(),
                    fullnessColor(menu.pointUsage(), menu.pointCapacity()));
        }
    }

    /**
     * Green when the gear has all its points free, through yellow at half, to red when it's full. Goes by the share
     * used rather than the count, so 20/40 on upgraded gear is the same yellow as 10/20.
     */
    private static int fullnessColor(int used, int capacity) {
        float full = capacity > 0 ? Mth.clamp((float) used / capacity, 0.0F, 1.0F) : 1.0F;
        // Hue 1/3 is green and 0 is red, passing through yellow, so the middle stays bright rather than muddy
        return Mth.hsvToRgb((1.0F - full) / 3.0F, 0.85F, 1.0F);
    }

    /** Draws text the way the hotbar draws the player's experience level: black-outlined, in the given colour. */
    private void drawXpText(GuiGraphics g, Component text, int x, int y, int color) {
        g.drawString(font, text, x + 1, y, 0x000000, false);
        g.drawString(font, text, x - 1, y, 0x000000, false);
        g.drawString(font, text, x, y + 1, 0x000000, false);
        g.drawString(font, text, x, y - 1, 0x000000, false);
        g.drawString(font, text, x, y, color, false);
    }

    /**
     * The drain reducer badge: an experience orb in the slot's top-right corner. The orb texture is gray, so it's
     * tinted and pulsed green-yellow the same way the game draws real orbs.
     */
    private static void drawXpOrb(GuiGraphics g, int x, int y) {
        // A tenth of the speed real orbs pulse at
        float time = (net.minecraft.Util.getMillis() % 10_000_000L) / 1000.0F;
        float red = (Mth.sin(time) + 1.0F) * 0.5F;
        float blue = (Mth.sin(time + 4.1887903F) + 1.0F) * 0.1F;
        g.setColor(red, 1.0F, blue, 1.0F);
        g.blit(XP_ORB_TEXTURE, x, y, ORB_SIZE, ORB_SIZE, ORB_U, ORB_V, ORB_PIXELS, ORB_PIXELS, 64, 64);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * A bound slot: two chains crossing over it corner to corner, with a lock where they cross, all above the
     * slot's item and below the tooltip.
     */
    public static void drawBound(GuiGraphics g, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(x + 8.0F, y + 8.0F, LOCK_Z);
        drawChain(g, 45.0F);
        drawChain(g, -45.0F);
        // Just above the chains, centered across and hanging a little below where they cross
        g.pose().translate(-LOCK_WIDTH * LOCK_SCALE / 2.0F, -LOCK_HEIGHT * LOCK_SCALE / 2.0F + LOCK_DROP, 1);
        g.pose().scale(LOCK_SCALE, LOCK_SCALE, 1.0F);
        g.blitSprite(LOCK_SPRITE, 0, 0, LOCK_WIDTH, LOCK_HEIGHT);
        g.pose().popPose();
    }

    /** The chain item's chain, a few lengths of it end to end, centered on the current origin and turned {@code degrees} from upright. */
    private static void drawChain(GuiGraphics g, float degrees) {
        g.pose().pushPose();
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        g.pose().scale(CHAIN_SCALE, CHAIN_SCALE, 1.0F);
        g.pose().translate(-CHAIN_W / 2.0F, -CHAIN_H * CHAIN_LENGTHS / 2.0F, 0);
        for (int i = 0; i < CHAIN_LENGTHS; i++) {
            g.blit(CHAIN_TEXTURE, 0, i * CHAIN_H, CHAIN_W, CHAIN_H, CHAIN_U, CHAIN_V, CHAIN_W, CHAIN_H, 16, 16);
        }
        g.pose().popPose();
    }

    // Draws a vanilla-style slot frame around a slot's 16x16 item area
    private static void drawSlotFrame(GuiGraphics g, int x, int y) {
        int l = x - 1, t = y - 1;
        g.fill(l, t, l + 18, t + 18, 0xFF8B8B8B);
        g.fill(l, t, l + 17, t + 1, 0xFF373737);
        g.fill(l, t, l + 1, t + 17, 0xFF373737);
        g.fill(l + 1, t + 17, l + 18, t + 18, 0xFFFFFFFF);
        g.fill(l + 17, t + 1, l + 18, t + 18, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Clicking a mod into a slot it can't go in: flash it, and the installed mods it clashes with
        Slot slot = hoveredSlot;
        ItemStack carried = menu.getCarried();
        // Only for mods: other items (a Drain Reducer, say, which is used by clicking a slot) are left alone
        boolean isMod = carried.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) || carried.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || net.funky_nightshade.funkysenchants.ModBooks.isModBook(carried);
        if (slot != null && slot.isActive()) {
            int modSlot = menu.modSlotIndex(slot);
            if (modSlot >= 0 && slot.hasItem() && (menu.isSlotBound(modSlot) || menu.capacityLocked(modSlot))
                    && (isMod || carried.isEmpty())) {
                // A bound slot's mod can't be taken out or swapped, nor a shulker box's Capacity while the rows it
                // gives hold items: flash the slot itself
                reject(java.util.List.of(modSlot));
            } else if (modSlot >= 0 && carried.is(FunkysEnchants.UNBINDING_COMPOUND_ITEM.get())
                    && !menu.isSlotBound(modSlot)) {
                // An Unbinding Compound only unbinds, so a slot that isn't bound turns it away
                reject(java.util.List.of(modSlot));
            } else if (modSlot >= 0 && isMod && !menu.canInstallAt(carried, modSlot)
                    // Not enough points isn't flashed: the points counter already shows that
                    && !menu.blockedOnlyByPoints(carried, modSlot)) {
                reject(menu.conflictingSlots(carried, modSlot));
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Flashes these mod slots red, with a villager's "hm-mm" heard only by this player. */
    private void reject(java.util.List<Integer> slots) {
        flashSlots = slots;
        java.util.Map<Integer, ItemStack> items = new java.util.HashMap<>();
        for (Slot slot : menu.slots) {
            int index = menu.modSlotIndex(slot);
            if (slots.contains(index) && slot.hasItem()) items.put(index, slot.getItem().copy());
        }
        flashItems = items;
        flashStart = Util.getMillis();
        net.minecraft.client.Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0F, 0.6F));
    }

    /** How red the flash is right now, from 0 to 1: each flash eases in and back out. */
    private float flashRedness() {
        if (flashStart < 0) return 0.0F;
        long elapsed = Util.getMillis() - flashStart;
        if (elapsed >= FLASH_MS * FLASHES) {
            flashStart = -1;
            return 0.0F;
        }
        float phase = (float) (elapsed % FLASH_MS) / FLASH_MS;
        return Mth.sin(phase * Mth.PI);
    }

    /** The item drawn again over itself, tinted red by {@code redness}. */
    private static void drawRed(GuiGraphics g, ItemStack stack, int x, int y, float z, float redness) {
        float greenBlue = 1.0F - redness * (1.0F - FLASH_GREEN_BLUE);
        g.flush();
        RenderSystem.setShaderColor(1.0F, greenBlue, greenBlue, 1.0F);
        g.pose().pushPose();
        g.pose().translate(0, 0, z);
        g.renderItem(stack, x, y);
        g.flush();
        g.pose().popPose();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        float redness = flashRedness();
        boolean red = redness > 0.0F;
        if (red && menu.hasGear()) {
            // The installed mods it clashes with, under any chains
            for (Slot slot : menu.slots) {
                ItemStack flashed = flashItems.get(menu.modSlotIndex(slot));
                if (flashed != null && slot.hasItem() && ItemStack.isSameItemSameComponents(flashed, slot.getItem())) {
                    drawRed(g, slot.getItem(), leftPos + slot.x, topPos + slot.y, SLOT_RED_Z, redness);
                }
            }
        }
        if (menu.hasGear()) {
            for (int i = 0; i < menu.slotCount(); i++) {
                if (menu.isSlotBound(i)) {
                    drawBound(g, leftPos + slotX(i), topPos + slotY(i));
                }
                if (menu.slotReductions(i) > 0) {
                    int x = leftPos + slotX(i) + 16 - ORB_SIZE;
                    int y = topPos + slotY(i);
                    g.pose().pushPose();
                    g.pose().translate(0, 0, LOCK_Z + 2); // above the slot's item and any chains, below the tooltip
                    drawXpOrb(g, x, y);
                    g.pose().popPose();
                }
            }
        }
        // The mod in hand, over where the game draws it under the cursor
        if (red && !menu.getCarried().isEmpty()) {
            drawRed(g, menu.getCarried(), mouseX - 8, mouseY - 8, 240.0F, redness);
        }
        renderTooltip(g, mouseX, mouseY);
    }
}
