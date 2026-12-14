package net.funky_nightshade.funkysenchants.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * A Capacity shulker box's screen: vanilla's chest background, with its row strip repeated for each row of the box.
 */
public class CapacityShulkerScreen extends AbstractContainerScreen<CapacityShulkerMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    /** In that texture: the title strip above the rows, one row, and where the player's inventory starts. */
    private static final int TOP = 17;
    private static final int ROW = 18;
    private static final int INVENTORY_V = 126;
    private static final int INVENTORY_HEIGHT = 96;

    public CapacityShulkerScreen(CapacityShulkerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = TOP + menu.rows() * ROW + INVENTORY_HEIGHT + 1;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;
        graphics.blit(BACKGROUND, x, y, 0, 0, imageWidth, TOP);
        for (int row = 0; row < menu.rows(); row++) {
            graphics.blit(BACKGROUND, x, y + TOP + row * ROW, 0, TOP, imageWidth, ROW);
        }
        graphics.blit(BACKGROUND, x, y + TOP + menu.rows() * ROW, 0, INVENTORY_V, imageWidth, INVENTORY_HEIGHT);
    }
}
