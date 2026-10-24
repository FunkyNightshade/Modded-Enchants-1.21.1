package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.gui.EnchantmentLevelText;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.Util;
import net.minecraft.world.entity.player.Inventory;

public class RerollTableScreen extends AbstractContainerScreen<RerollTableMenu> {
    private static final ResourceLocation BACKGROUND =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation CARD_BACKGROUND =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/card_gui.png");
    private static final ResourceLocation EMPTY_CARD_BACKGROUND =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/card_gui_empty.png");
    private static final int CARD_X = 184;
    private static final int CARD_WIDTH = 118;
    private static final int CARD_HEIGHT = 166;
    private static final int TEXTURE_SIZE = 256;

    private Button rerollButton;

    public RerollTableScreen(RerollTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CARD_X + CARD_WIDTH;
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
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, 176, imageHeight, TEXTURE_SIZE, TEXTURE_SIZE);
        drawSlotFrame(graphics, leftPos + 61, topPos + 19);
        drawSlotFrame(graphics, leftPos + 103, topPos + 19);
        ResourceLocation cardTexture = menu.hasMod() ? CARD_BACKGROUND : EMPTY_CARD_BACKGROUND;
        graphics.blit(cardTexture, leftPos + CARD_X, topPos, 0, 0,
                CARD_WIDTH, CARD_HEIGHT, TEXTURE_SIZE, TEXTURE_SIZE);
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
        graphics.drawString(font, cost, (176 - font.width(cost)) / 2, 39, 0x404040, false);

        TaintedMod taintedMod = menu.modStack().get(ModdedEnchants.TAINTED_MOD.get());
        if (taintedMod == null) return;

        String target = taintedMod.targetTag().getPath();
        target = target.substring(target.lastIndexOf('/') + 1);
        Component title = Component.translatable("item.moddedenchants.tainted_mod");
        graphics.drawString(font, title, CARD_X + (CARD_WIDTH - font.width(title)) / 2, 18, 0x404040, false);

        Component targetLabel = Component.translatable("item.moddedenchants.tainted_mod.target." + target);
        graphics.drawString(font, targetLabel, CARD_X + (CARD_WIDTH - font.width(targetLabel)) / 2, 141, 0x606060, false);

        int y = 44;
        int wrapWidth = CARD_WIDTH - 24;
        y = drawTraits(graphics, taintedMod.positiveTraits(), true, y, wrapWidth);
        drawTraits(graphics, taintedMod.negativeTraits(), false, y, wrapWidth);
    }

    private int drawTraits(GuiGraphics graphics, java.util.List<TaintedMod.Trait> traits,
                           boolean positive, int y, int wrapWidth) {
        for (TaintedMod.Trait trait : traits) {
            Component line = Component.literal(positive ? "+ " : "- ")
                    .append(Component.translatable(
                            Util.makeDescriptionId("enchantment", trait.enchantment().location())))
                    .append(EnchantmentLevelText.suffix(trait.level()))
                    .withStyle(positive ? ChatFormatting.GREEN : ChatFormatting.RED);
            for (FormattedCharSequence part : font.split(line, wrapWidth)) {
                graphics.drawString(font, part, CARD_X + 12, y, positive ? 0x206020 : 0xFF5555, false);
                y += font.lineHeight + 1;
            }
        }
        return y;
    }

    public boolean hasMod() {
        return menu.hasMod();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
