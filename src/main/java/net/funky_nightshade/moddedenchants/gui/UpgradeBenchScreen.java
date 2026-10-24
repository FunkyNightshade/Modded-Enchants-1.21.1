package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.entity.player.Inventory;

public class UpgradeBenchScreen extends AbstractContainerScreen<UpgradeBenchMenu> {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation MODBG =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/card_gui.png");
    private static final ResourceLocation MODBGEMPTY =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/card_gui_empty.png");
    private static final ResourceLocation LEVEL_EMPTY =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/mod_level_indicator_empty.png");
    private static final ResourceLocation LEVEL_FULL =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/mod_level_indicator_full.png");
    private static final ResourceLocation UPGRADE_BUTTON =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/widgets/upgrade_button.png");
    private static final ResourceLocation UPGRADE_BUTTON_HIGHLIGHTED =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/widgets/upgrade_button_highlighted.png");
    private static final ResourceLocation UPGRADE_BUTTON_DISABLED =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/widgets/upgrade_button_disabled.png");

    private static final int CARD_X = 184;
    private static final int BENCH_W = 176;
    private static final int CARD_W = 118;
    private static final int CARD_H = 166;
    private static final int TEX_SIZE = 256;
    private static final int UPGRADE_BUTTON_X = UpgradeBenchMenu.GEAR_X + 40;
    private static final int UPGRADE_BUTTON_Y = UpgradeBenchMenu.GEAR_Y - 2;
    private static final int UPGRADE_BUTTON_SIZE = 20;

    private UpgradeButton upgradeButton;

    public UpgradeBenchScreen(UpgradeBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = CARD_X + CARD_W;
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
        if (menu.hasMod()) {
            int cardX = leftPos + CARD_X;
            g.blit(MODBG, cardX, topPos, 0f, 0f, CARD_W, CARD_H, TEX_SIZE, TEX_SIZE);
            EnchantMod mod = menu.modStack().get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod != null) {
                ModSettings settings = ModSettingsManager.get(mod.enchantment());
                for (ModSettings.Overlay overlay : settings.overlays()) {
                    if (mod.level() >= overlay.minLevel()) {
                        g.blit(overlay.texture(), cardX + overlay.x(), topPos + overlay.y(),
                                0f, 0f, overlay.width(), overlay.height(), overlay.width(), overlay.height());
                    }
                }
            }
        } else {
            int cardX = leftPos + CARD_X;
            g.blit(MODBGEMPTY, cardX, topPos, 0f, 0f, CARD_W, CARD_H, TEX_SIZE, TEX_SIZE);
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

        if (minecraft.level == null) return;

        var lookup = minecraft.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var holder = lookup.get(mod.enchantment());
        SpecialModType special = menu.modStack().get(ModdedEnchants.SPECIAL_MOD.get());
        Component title = special != null
                ? Component.translatable(special.translationKey())
                : holder.map(enchantment -> Enchantment.getFullname(enchantment, mod.level()))
                .orElse(Component.literal(mod.enchantment().location().toString()));
        int titleX = CARD_X + (CARD_W - font.width(title)) / 2;
        g.drawString(font, title, titleX, 18, 0x404040, false);

        ModSettings settings = ModSettingsManager.get(mod.enchantment());
        int maxLevel = special != null ? special.maxLevel() : settings.maxLevel() > 0
                ? settings.maxLevel()
                : holder.map(enchantment -> enchantment.value().getMaxLevel()).orElse(1);
        int filled = Math.min(mod.level(), maxLevel);
        int iconSize = 9;
        int spacing = 10;
        int perRow = 15;
        for (int i = 0; i < maxLevel; i++) {
            int row = i / perRow;
            int col = i % perRow;
            int rowCount = Math.min(perRow, maxLevel - row * perRow);
            int rowWidth = rowCount * spacing - (spacing - iconSize);
            int x = CARD_X + CARD_W / 2 - rowWidth / 2 + col * spacing;
            int y = 152 + row * spacing;
            g.blit(i < filled ? LEVEL_FULL : LEVEL_EMPTY, x, y, 0f, 0f, iconSize, iconSize, iconSize, iconSize);
        }

        int y = 50;
        int wrapWidth = CARD_W - 24;
        for (String line : settings.description()) {
            for (FormattedCharSequence part : font.split(Component.literal(line), wrapWidth)) {
                int x = CARD_X + (CARD_W - font.width(part)) / 2;
                g.drawString(font, part, x, y, 0x404040, false);
                y += font.lineHeight + 1;
            }
        }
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
