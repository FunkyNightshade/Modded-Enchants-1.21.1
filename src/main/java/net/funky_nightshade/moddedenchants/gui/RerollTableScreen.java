package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public class RerollTableScreen extends AbstractContainerScreen<RerollTableMenu> {
    private static final ResourceLocation BACKGROUND =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/modding_bench.png");
    private static final int BENCH_W = 176;
    private static final int TEXTURE_SIZE = 256;
    // Same layout as the upgrade bench: the card area 8px right of the bench, centered on it vertically
    private static final int CARD_AREA_X = BENCH_W + 8;
    private static final int CARD_AREA_Y = -ModCardRenderer.PAD;

    private Button rerollButton;

    public RerollTableScreen(RerollTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CARD_AREA_X + ModCardRenderer.WIDTH;
        imageHeight = 166;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        rerollButton = addRenderableWidget(Button.builder(Component.translatable("gui.moddedenchants.reroll.button"),
                        button -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
                                RerollTableMenu.REROLL_BUTTON_ID))
                .bounds(leftPos + 67, topPos + 52, 42, 20)
                .build());
        updateRerollButton();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateRerollButton();
    }

    private void updateRerollButton() {
        if (rerollButton != null) rerollButton.active = menu.canReroll();
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, BENCH_W, imageHeight, TEXTURE_SIZE, TEXTURE_SIZE);
        drawSlotFrame(graphics, leftPos + 61, topPos + 19);
        drawSlotFrame(graphics, leftPos + 103, topPos + 19);

        // The same card right-clicking the mod shows
        int cardX = leftPos + CARD_AREA_X;
        int cardY = topPos + CARD_AREA_Y;
        ModCard card = menu.hasMod() && minecraft.level != null
                ? ModCard.of(menu.modStack(), minecraft.level.registryAccess())
                : null;
        if (card != null) {
            ModCardRenderer.render(graphics, font, card, cardX, cardY);
        } else if (menu.hasMod()) {
            ModCardRenderer.renderBlank(graphics, cardX, cardY);
        } else {
            ModCardRenderer.renderEmpty(graphics, cardX, cardY);
        }
    }

    private static void drawSlotFrame(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF8B8B8B);
        graphics.fill(x - 1, y - 1, x + 16, y, 0xFF373737);
        graphics.fill(x - 1, y - 1, x, y + 16, 0xFF373737);
        graphics.fill(x, y + 16, x + 17, y + 17, 0xFFFFFFFF);
        graphics.fill(x + 16, y, x + 17, y + 17, 0xFFFFFFFF);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderLabels(graphics, mouseX, mouseY);
        Component cost = Component.translatable("gui.moddedenchants.reroll.cost", menu.rerollCost());
        graphics.drawString(font, cost, (BENCH_W - font.width(cost)) / 2, 39, 0x404040, false);
    }

    public boolean hasMod() {
        return menu.hasMod();
    }

    // The card area pokes 2px above and below the screen; clicks there shouldn't count as outside (dropping items)
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton)
                && !(mouseX >= guiLeft + CARD_AREA_X && mouseX < guiLeft + CARD_AREA_X + ModCardRenderer.WIDTH
                && mouseY >= guiTop + CARD_AREA_Y && mouseY < guiTop + CARD_AREA_Y + ModCardRenderer.HEIGHT);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
