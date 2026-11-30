package net.funky_nightshade.moddedenchants.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** The card shown when right-clicking a mod. The card itself is drawn by {@link ModCardRenderer}. */
public class ModScreen extends AbstractContainerScreen<ModMenu> {
    private final ModCard card;

    public ModScreen(ModMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = ModCardRenderer.WIDTH;
        this.imageHeight = ModCardRenderer.HEIGHT;
        this.card = new ModCard(title, menu.art(), menu.level(), menu.maxLevel(), menu.drain(),
                menu.settings().withPerLevel(menu.settings().description()), menu.settings().overlays(),
                menu.cardLines(), menu.targetKey());
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        ModCardRenderer.render(g, font, card, leftPos, topPos);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // Everything is on the card
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
