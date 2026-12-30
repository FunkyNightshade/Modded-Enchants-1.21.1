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
    /** The bench in its original red cloth. */
    private static final ResourceLocation BG_RED =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/modding_bench_red.png");
    private static final ResourceLocation LOCK_SPRITE =
            ResourceLocation.withDefaultNamespace("container/cartography_table/locked");
    private static final int LOCK_WIDTH = 10, LOCK_HEIGHT = 14; // the sprite's size
    // Drawn at a third of its size
    private static final float LOCK_SCALE = 1.0F / 3.0F;
    // How far below the chains' crossing the lock hangs
    private static final float LOCK_DROP = 1.5F;
    private static final ResourceLocation CHAIN_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/item/chain.png");
    // The chain in the chain item's icon: a column 3 pixels wide, x 6 to 8
    private static final int CHAIN_U = 6, CHAIN_W = 3;
    /**
     * The chain drawn over a bound slot, row by row from the icon: only half loops (the icon's rows 1-2, its prongs
     * and the bar closing them), joined by its narrow side-on links (row 3, rows 8-9). The first four open toward the
     * near end and the last four, turned over, toward the far end, so the chain ends on prongs at both ends.
     */
    private static final int[] CHAIN_ROWS = {1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 2, 8, 9, 2, 1, 3, 2, 1, 3, 2, 1, 3, 2, 1};
    /** Scaled so the chain runs corner to corner across the slot's 16x16. */
    private static final float CHAIN_SCALE = 16.0F * Mth.SQRT_OF_TWO / CHAIN_ROWS.length;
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
    /** Whether the flash is for a mod that needs more points than are free: the points counter flashes with it. */
    private boolean flashPoints;
    /** A mod shift-clicked from the inventory that couldn't go in, flashed in its slot, and what it held then. */
    private Slot flashInventorySlot;
    private ItemStack flashInventoryItem = ItemStack.EMPTY;

    public ModdingBenchScreen(ModdingBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = TEXTURE_HEIGHT + ModdingBenchMenu.EXTRA_HEIGHT;
        this.inventoryLabelY = imageHeight - 94;
    }

    /** Vanilla's container height; the bench is {@link ModdingBenchMenu#EXTRA_HEIGHT} taller, to fit the ring of mods. */
    private static final int TEXTURE_HEIGHT = 166;

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        // The texture is the whole bench at full size (176 x 232), drawn in one piece, in the bench's colour (red
        // when undyed; sheared benches keep theirs)
        ResourceLocation bg = colouredBg();
        g.blit(bg != null ? bg : BG, leftPos, topPos, 0f, 0f, imageWidth, imageHeight, 256, 256);

        if (bg != null) {
            // The bench's own frames, beside its panel in the texture: the gear's in the middle, and a frame for
            // every mod slot always, each covered over until gear is put in
            drawFrame(g, bg, GEAR_FRAME_V, leftPos + ModdingBenchMenu.GEAR_X, topPos + ModdingBenchMenu.GEAR_Y);
            for (int i = 0; i < menu.slotCount(); i++) {
                int x = leftPos + slotX(i), y = topPos + slotY(i);
                drawFrame(g, bg, MOD_FRAME_V, x, y);
                if (!menu.hasGear()) {
                    g.blit(bg, x - 1, y - 1, COVER_U, COVER_V, COVER_SIZE, COVER_SIZE, 256, 256);
                } else if (menu.slotReductions(i) > 0) {
                    // A slot given a drain reducer is ringed in its own frame: off for now
                    // g.blit(bg, x - REDUCER_INSET, y - REDUCER_INSET, REDUCER_U, REDUCER_V, REDUCER_SIZE, REDUCER_SIZE, 256, 256);
                    // The blue glint over its item area, behind the mod
                    drawReducerGlint(g, x, y);
                    // A faded drain reducer in the middle: off for now
                    // drawReducerOrb(g, x, y);
                }
            }
            return;
        }
        drawSlotFrame(g, leftPos + ModdingBenchMenu.GEAR_X, topPos + ModdingBenchMenu.GEAR_Y);
        if (menu.hasGear()) {
            for (int i = 0; i < menu.slotCount(); i++) {
                drawSlotFrame(g, leftPos + slotX(i), topPos + slotY(i));
            }
        }
    }

    // The red bench's sprites, to the right of its panel in modding_bench_red.png
    /** The frames: 26 x 26 (a cloth-coloured shadow round them), their 16 x 16 middle over the slot's item area. */
    private static final int FRAME_U = 178, FRAME_SIZE = 26, FRAME_INSET = 5;
    private static final int GEAR_FRAME_V = 0, MOD_FRAME_V = 27;
    /** The cover over an empty bench's mod slots: 18 x 18, one pixel out from the item area. */
    private static final int COVER_U = 182, COVER_V = 54, COVER_SIZE = 18;
    /** The ring round a slot given a drain reducer: 20 x 20, two pixels out from the item area. */
    private static final int REDUCER_U = 181, REDUCER_V = 69, REDUCER_SIZE = 20, REDUCER_INSET = 2;

    private static void drawFrame(GuiGraphics g, ResourceLocation bg, int v, int x, int y) {
        g.blit(bg, x - FRAME_INSET, y - FRAME_INSET, FRAME_U, v, FRAME_SIZE, FRAME_SIZE, 256, 256);
    }

    /** Each colour's texture, by {@link net.funky_nightshade.funkysenchants.block.ModdingBenchBlock.Color} ordinal. */
    private static final ResourceLocation[] COLOURED_BG = java.util.Arrays.stream(
                    net.funky_nightshade.funkysenchants.block.ModdingBenchBlock.Color.values())
            .map(color -> color.dye() == null ? BG_RED : ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID,
                    "textures/gui/modding_bench_" + color.dye().getSerializedName() + ".png"))
            .toArray(ResourceLocation[]::new);

    /** The bench's coloured texture, or null before the server has said which (then the plain one is drawn). */
    @org.jetbrains.annotations.Nullable
    private ResourceLocation colouredBg() {
        int cloth = menu.cloth();
        return cloth >= 0 && cloth < COLOURED_BG.length ? COLOURED_BG[cloth] : null;
    }

    /** The top of the inventory panel's black border in the bench texture. */
    private static final int INVENTORY_BORDER_Y = 135;
    /** How tall the font's letters are, without the gap below them that its line height adds. */
    private static final int LETTER_HEIGHT = 7;

    /**
     * The points counter's y: its letters centred between the bottom of the lowest mod slot's frame and the top of
     * the inventory's border.
     */
    private int pointsY() {
        if (colouredBg() != null && menu.slotCount() >= POINTS_UNDER_GEAR_FROM) return pointsUnderGearY(menu.slotCount());
        int lowest = ModdingBenchMenu.GEAR_Y;
        for (int i = 0; i < menu.slotCount(); i++) lowest = Math.max(lowest, slotY(i));
        // The first row below the frame: the coloured benches' frames reach further out than the plain ones
        int above = colouredBg() != null ? lowest - FRAME_INSET + FRAME_SIZE : lowest + 17;
        return (above + INVENTORY_BORDER_Y - LETTER_HEIGHT) / 2;
    }

    /** From this many mod slots the ring reaches down to the inventory, so the points counter goes inside it. */
    public static final int POINTS_UNDER_GEAR_FROM = 9;
    /** How far either side of the middle the counter's letters reach, for finding the frame below them. */
    private static final int POINTS_HALF_WIDTH = 20;

    /**
     * With a big ring, the points counter's y under the gear's frame: its letters centred between the bottom of the
     * gear's frame and the top of the first mod frame below it (or the inventory's border, with none in the way).
     */
    public static int pointsUnderGearY(int slotCount) {
        int gearCentre = ModdingBenchMenu.GEAR_X + 8;
        int top = ModdingBenchMenu.GEAR_Y - FRAME_INSET + FRAME_SIZE;
        int bottom = INVENTORY_BORDER_Y;
        for (int i = 0; i < slotCount; i++) {
            int x = ModdingBenchMenu.modSlotX(i, slotCount), y = ModdingBenchMenu.modSlotY(i, slotCount);
            int frameTop = y - FRAME_INSET;
            boolean below = frameTop >= top;
            boolean underLetters = Math.abs(x + 8 - gearCentre) < FRAME_SIZE / 2 + POINTS_HALF_WIDTH;
            if (below && underLetters) bottom = Math.min(bottom, frameTop);
        }
        return (top + bottom - LETTER_HEIGHT) / 2;
    }

    private int slotX(int slot) {
        return ModdingBenchMenu.modSlotX(slot, menu.slotCount());
    }

    private int slotY(int slot) {
        return ModdingBenchMenu.modSlotY(slot, menu.slotCount());
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // No title: only the inventory's label, in vanilla's grey
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
        if (menu.hasGear()) {
            Component points = Component.translatable(
                    "gui.funkysenchants.points", menu.pointUsage(), menu.pointCapacity());
            // Under the ring of mod slots
            int color = fullnessColor(menu.pointUsage(), menu.pointCapacity());
            // Fades to white and back with a mod that needs more points than are free
            if (flashPoints) color = lerpColor(color, POINTS_FLASH_COLOR, flashRedness());
            drawXpText(g, points, (imageWidth - font.width(points)) / 2, pointsY(), color);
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

    /** The points counter's colour at the height of a flash. */
    private static final int POINTS_FLASH_COLOR = 0xFFFFFF;

    /** {@code from} moved {@code t} (0 to 1) of the way to {@code to}, channel by channel. */
    private static int lerpColor(int from, int to, float t) {
        int r = (int) Mth.lerp(t, (from >> 16) & 0xFF, (to >> 16) & 0xFF);
        int gr = (int) Mth.lerp(t, (from >> 8) & 0xFF, (to >> 8) & 0xFF);
        int b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
        return (r << 16) | (gr << 8) | b;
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
     * The old orb in the middle of a reduced slot, now a small faded drain reducer instead (see drawReducerOrb). Kept
     * for now: the sheet's second orb (10 x 10, its cell at 16, 0, the orb 3 in from the cell's corner).
     */
    // private static final int REDUCER_ORB_U = 19, REDUCER_ORB_V = 3, REDUCER_ORB_PIXELS = 10, REDUCER_ORB_SIZE = 10;
    /** The drain reducer's own item texture, drawn small and faded in the middle of a reduced slot. */
    private static final ResourceLocation DRAIN_REDUCER_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/item/drain_reducer.png");
    /**
     * The drain reducer's art within its 16 x 16 texture (a 10 x 10 square, 3 in from the corner): just that is drawn,
     * at its own size, so it sits exactly in the middle of the slot with its pixels crisp.
     */
    private static final int REDUCER_ICON_ART_START = 3, REDUCER_ICON_SIZE = 10;
    /** How faded it is. */
    private static final float REDUCER_ICON_ALPHA = 0.35F;

    /** The drain reducer's blue glint, shimmering across a reduced slot's item area. */
    private static final ResourceLocation REDUCER_GLINT_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/misc/drain_reducer_glint_item.png");
    private static final int REDUCER_GLINT_TEXTURE_SIZE = 128;
    /** How much of the glint texture spans the slot: a window this many texels across, as an item's glint shows. */
    private static final int REDUCER_GLINT_WINDOW = 32;
    private static final float REDUCER_GLINT_ALPHA = 0.35F;
    /** How fast it drifts, as a share of an item glint's speed: slow and lazy. */
    private static final double REDUCER_GLINT_SPEED = 0.2;

    /**
     * The blue enchanted glint over a reduced slot's item area ({@code x}, {@code y} its corner): inside the grey slot
     * frame, behind the mod, at REDUCER_GLINT_ALPHA. It's added on as an item's glint is, and scrolls the way it does.
     */
    public static void drawReducerGlint(GuiGraphics g, int x, int y) {
        // The way an item's glint scrolls, but lazily, at REDUCER_GLINT_SPEED of its speed (its texture repeats, so
        // the window just slides across it)
        long time = (long) (net.minecraft.Util.getMillis() * 8.0 * REDUCER_GLINT_SPEED);
        float u = (time % 110000L) / 110000.0F * REDUCER_GLINT_TEXTURE_SIZE;
        float v = (time % 30000L) / 30000.0F * REDUCER_GLINT_TEXTURE_SIZE;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        g.setColor(1.0F, 1.0F, 1.0F, REDUCER_GLINT_ALPHA);
        g.blit(REDUCER_GLINT_TEXTURE, x, y, 16, 16, u, v, REDUCER_GLINT_WINDOW, REDUCER_GLINT_WINDOW,
                REDUCER_GLINT_TEXTURE_SIZE, REDUCER_GLINT_TEXTURE_SIZE);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /**
     * A small, faded drain reducer in the middle of a slot given one ({@code x}, {@code y} its item area's corner),
     * drawn before the slot's mod so it sits behind it.
     */
    public static void drawReducerOrb(GuiGraphics g, int x, int y) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.setColor(1.0F, 1.0F, 1.0F, REDUCER_ICON_ALPHA);
        int offset = (16 - REDUCER_ICON_SIZE) / 2;
        g.blit(DRAIN_REDUCER_TEXTURE, x + offset, y + offset, REDUCER_ICON_SIZE, REDUCER_ICON_SIZE, REDUCER_ICON_ART_START,
                REDUCER_ICON_ART_START, REDUCER_ICON_SIZE, REDUCER_ICON_SIZE, 16, 16);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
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

    /** The chain (see {@link #CHAIN_ROWS}), centered on the current origin and turned {@code degrees} from upright. */
    private static void drawChain(GuiGraphics g, float degrees) {
        g.pose().pushPose();
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        g.pose().scale(CHAIN_SCALE, CHAIN_SCALE, 1.0F);
        g.pose().translate(-CHAIN_W / 2.0F, -CHAIN_ROWS.length / 2.0F, 0);
        for (int i = 0; i < CHAIN_ROWS.length; i++) {
            g.blit(CHAIN_TEXTURE, 0, i, CHAIN_W, 1, CHAIN_U, CHAIN_ROWS[i], CHAIN_W, 1, 16, 16);
        }
        g.pose().popPose();
    }

    /** A slot frame, 18 x 18: drawn one pixel out from a slot's 16 x 16 item area. */
    private static final ResourceLocation SLOT_FRAME =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/slot.png");

    // Draws a slot frame around a slot's 16x16 item area
    private static void drawSlotFrame(GuiGraphics g, int x, int y) {
        g.blit(SLOT_FRAME, x - 1, y - 1, 0f, 0f, 18, 18, 18, 18);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Clicking a mod into a slot it can't go in: flash it, and the installed mods it clashes with
        Slot slot = hoveredSlot;
        ItemStack carried = menu.getCarried();
        // Only for mods: other items (a Drain Reducer, say, which is used by clicking a slot) are left alone
        boolean isMod = carried.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) || carried.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || net.funky_nightshade.funkysenchants.ModBooks.isModBook(carried);
        if (slot != null && slot.isActive() && hasShiftDown() && carried.isEmpty() && menu.hasGear()
                && slot.container instanceof net.minecraft.world.entity.player.Inventory && isMod(slot.getItem())) {
            rejectShiftClick(slot);
        } else if (slot != null && slot.isActive()) {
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
            } else if (modSlot >= 0 && isMod && !menu.canInstallAt(carried, modSlot)) {
                if (menu.blockedOnlyByPoints(carried, modSlot)) {
                    // Not enough points: the mod in hand flashes with the points counter
                    reject(java.util.List.of());
                    flashPoints = true;
                } else {
                    reject(menu.conflictingSlots(carried, modSlot));
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private static boolean isMod(ItemStack stack) {
        return stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) || stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || net.funky_nightshade.funkysenchants.ModBooks.isModBook(stack);
    }

    /**
     * A mod shift-clicked in from the inventory goes in the first empty mod slot that takes it. When none does, it
     * flashes where it sits: with the points counter if points are all that stop it, otherwise with the installed
     * mods it clashes with.
     */
    private void rejectShiftClick(Slot from) {
        ItemStack mod = from.getItem();
        boolean anyEmpty = false;
        boolean onlyPoints = true;
        int firstEmpty = -1;
        for (int i = 0; i < menu.slotCount(); i++) {
            if (!menu.getSlot(ModdingBenchMenu.MOD_START + i).getItem().isEmpty()) continue;
            if (menu.canInstallAt(mod, i)) return; // it goes in: nothing to flash
            if (!anyEmpty) firstEmpty = i;
            anyEmpty = true;
            if (!menu.blockedOnlyByPoints(mod, i)) onlyPoints = false;
        }
        if (anyEmpty && onlyPoints) {
            reject(java.util.List.of());
            flashPoints = true;
        } else {
            reject(anyEmpty ? menu.conflictingSlots(mod, firstEmpty) : java.util.List.of());
        }
        flashInventorySlot = from;
        flashInventoryItem = mod.copy();
    }

    /** Flashes these mod slots red, with a villager's "hm-mm" heard only by this player. */
    private void reject(java.util.List<Integer> slots) {
        flashSlots = slots;
        flashPoints = false;
        flashInventorySlot = null;
        flashInventoryItem = ItemStack.EMPTY;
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

    /** An installed item mod is drawn as the item it came from. */
    @Override
    protected void renderSlotContents(GuiGraphics g, ItemStack stack, Slot slot, @javax.annotation.Nullable String countString) {
        super.renderSlotContents(g, net.funky_nightshade.funkysenchants.ItemMods.displayed(stack), slot, countString);
    }

    /** The item drawn again over itself, tinted red by {@code redness}. */
    private static void drawRed(GuiGraphics g, ItemStack stack, int x, int y, float z, float redness) {
        stack = net.funky_nightshade.funkysenchants.ItemMods.displayed(stack);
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
                // The old drain reducer badge, an experience orb in the slot's corner: off for now (the slot's ringed
                // in the reducer frame instead, in renderBg)
                // if (menu.slotReductions(i) > 0) {
                //     int x = leftPos + slotX(i) + 16 - ORB_SIZE;
                //     int y = topPos + slotY(i);
                //     g.pose().pushPose();
                //     g.pose().translate(0, 0, LOCK_Z + 2); // above the slot's item and any chains, below the tooltip
                //     drawXpOrb(g, x, y);
                //     g.pose().popPose();
                // }
            }
        }
        // A shift-clicked mod that couldn't go in, where it sits in the inventory
        if (red && flashInventorySlot != null && ItemStack.isSameItemSameComponents(flashInventoryItem, flashInventorySlot.getItem())) {
            drawRed(g, flashInventorySlot.getItem(), leftPos + flashInventorySlot.x, topPos + flashInventorySlot.y,
                    SLOT_RED_Z, redness);
        }
        // The mod in hand, over where the game draws it under the cursor
        if (red && !menu.getCarried().isEmpty()) {
            drawRed(g, menu.getCarried(), mouseX - 8, mouseY - 8, 240.0F, redness);
        }
        renderTooltip(g, mouseX, mouseY);
    }
}
