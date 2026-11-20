package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public class UpgradeBenchScreen extends AbstractContainerScreen<UpgradeBenchMenu> {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation UPGRADE_BUTTON =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/widgets/upgrade_button.png");
    private static final ResourceLocation UPGRADE_BUTTON_HIGHLIGHTED =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/widgets/upgrade_button_highlighted.png");
    private static final ResourceLocation UPGRADE_BUTTON_DISABLED =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/widgets/upgrade_button_disabled.png");

    private static final int BENCH_W = 176;
    private static final int TEX_SIZE = 256;
    // The card area (sized for the bigger common card art), 8px right of the bench and centered on it vertically
    private static final int CARD_AREA_X = BENCH_W + 8;
    private static final int CARD_AREA_Y = -ModCardRenderer.PAD;
    private static final int UPGRADE_BUTTON_X = UpgradeBenchMenu.GEAR_X + 40;
    private static final int UPGRADE_BUTTON_Y = UpgradeBenchMenu.GEAR_Y - 2;
    private static final int UPGRADE_BUTTON_SIZE = 20;

    private UpgradeButton upgradeButton;

    public UpgradeBenchScreen(UpgradeBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = CARD_AREA_X + ModCardRenderer.WIDTH;
        this.imageHeight = 166;
        this.inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        upgradeButton = addRenderableWidget(new UpgradeButton(leftPos + UPGRADE_BUTTON_X, topPos + UPGRADE_BUTTON_Y));
        updateUpgradeButton();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateUpgradeButton();
    }

    private void updateUpgradeButton() {
        if (upgradeButton == null) return;
        upgradeButton.active = menu.canUpgrade();
    }

    private class UpgradeButton extends AbstractButton {
        private UpgradeButton(int x, int y) {
            super(x, y, UPGRADE_BUTTON_SIZE, UPGRADE_BUTTON_SIZE, Component.literal("Upgrade mod"));
        }

        @Override
        public void onPress() {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, UpgradeBenchMenu.UPGRADE_BUTTON_ID);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            ResourceLocation texture = !active
                    ? UPGRADE_BUTTON_DISABLED
                    : isHoveredOrFocused() ? UPGRADE_BUTTON_HIGHLIGHTED : UPGRADE_BUTTON;
            graphics.blit(texture, getX(), getY(), 0f, 0f, width, height, width, height);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
            defaultButtonNarrationText(narrationElementOutput);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.blit(BG, leftPos, topPos, 0f, 0f, BENCH_W, imageHeight, TEX_SIZE, TEX_SIZE);
        drawSlotFrame(g, leftPos + UpgradeBenchMenu.GEAR_X, topPos + UpgradeBenchMenu.GEAR_Y);

        // The same card right-clicking the mod shows
        int cardX = leftPos + CARD_AREA_X;
        int cardY = topPos + CARD_AREA_Y;
        ModCard card = menu.hasMod() && minecraft.level != null
                ? ModCard.of(menu.modStack(), minecraft.level.registryAccess())
                : null;
        if (card != null) {
            ModCardRenderer.render(g, font, card, cardX, cardY);
        } else if (menu.hasMod()) {
            ModCardRenderer.renderBlank(g, cardX, cardY);
        } else {
            ModCardRenderer.renderEmpty(g, cardX, cardY);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        if (!menu.hasMod()) {
            Component hint = Component.literal("Place a mod to start upgrading");
            g.drawString(font, hint, (BENCH_W - font.width(hint)) / 2, 46, 0x404040, false);
            return;
        }

        EnchantMod mod = menu.modStack().get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return;

        Component cost = mod.level() >= menu.maxModLevel()
                ? Component.literal("Maximum level reached")
                : Component.literal("Cost: " + menu.upgradeCost() + " levels");
        g.drawString(font, cost, (BENCH_W - font.width(cost)) / 2, 46, 0x404040, false);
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

    // The card area pokes 2px above and below the screen; clicks there shouldn't count as outside (dropping items)
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton)
                && !(mouseX >= guiLeft + CARD_AREA_X && mouseX < guiLeft + CARD_AREA_X + ModCardRenderer.WIDTH
                && mouseY >= guiTop + CARD_AREA_Y && mouseY < guiTop + CARD_AREA_Y + ModCardRenderer.HEIGHT);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
