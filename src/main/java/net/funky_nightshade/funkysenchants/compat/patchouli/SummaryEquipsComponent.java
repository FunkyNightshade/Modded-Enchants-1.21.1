package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * A mod entry's "Effects" bullets with its "Equips To" frames a line's break below them. Laid out with the game's own font, so that holds however the bullets wrap. Drawn the way
 * Patchouli draws its own list text, headers, separators and framed items. Named by class in the summary_equips
 * template, so only Patchouli ever loads it.
 */
public class SummaryEquipsComponent implements ICustomComponent {
    // From the template: the bullets, separated by "|", and the items to frame, separated by ","
    private String text = "";
    private String items = "";
    // "false" on a page carrying on another page's frames: no title, the frames from the top of the page
    private String title = "true";
    // Where to get it, separated by "|", drawn under everything else when the page has room (empty: none)
    private String acquisition = "";

    private static final int PAGE_WIDTH = 116;
    private static final int LINE_HEIGHT = 9;
    /** Where a bullet sits, as Patchouli's $(li) puts it. */
    private static final int BULLET_X = 4;
    /** Between the last bullet and the "Equips To" title: one line's break. */
    private static final int GAP = 9;
    private static final int COLS = 5, STEP = 24, ITEM = 16;
    /** How far a frame reaches past its item. */
    private static final int FRAME_MARGIN = 5;

    private transient int x, y;
    private transient List<String> bullets = List.of();
    private transient List<ItemStack> stacks = List.of();
    private transient boolean showTitle = true;
    private transient List<String> acquisitionLines = List.of();

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        String bulletText = lookup.apply(IVariable.wrap(text, registries)).asString();
        String itemText = lookup.apply(IVariable.wrap(items, registries)).asString();
        showTitle = !"false".equals(lookup.apply(IVariable.wrap(title, registries)).asString());
        bullets = List.of(bulletText.split("\\|"));
        List<ItemStack> found = new ArrayList<>();
        for (String id : itemText.split(",")) {
            ResourceLocation location = ResourceLocation.tryParse(id.trim());
            if (location == null) continue;
            BuiltInRegistries.ITEM.getOptional(location).ifPresent(item -> found.add(new ItemStack(item)));
        }
        stacks = found;
        String acquisitionText = lookup.apply(IVariable.wrap(acquisition, registries)).asString("");
        // A page with no acquisition variable leaves it as written
        acquisitionLines = acquisitionText.isBlank() || acquisitionText.startsWith("#") ? List.of()
                : List.of(acquisitionText.split("\\|"));
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        int lineY = drawBullets(graphics, context, font, bullets, y);

        if (!stacks.isEmpty()) {
            int itemsY;
            if (showTitle) {
                // "Equips To" a line's break below the bullets
                int titleY = lineY + GAP;
                drawHeading(graphics, context, font, "Equips To", titleY);
                itemsY = titleY + 22;
            } else {
                // Carrying on from the page before: straight from the top
                itemsY = lineY + FRAME_MARGIN;
            }

            // A framed item for each kind of gear, rows centered
            for (int i = 0; i < stacks.size(); i++) {
                int row = i / COLS, col = i % COLS;
                int inRow = Math.min(COLS, stacks.size() - row * COLS);
                int rowWidth = inRow * STEP - (STEP - ITEM);
                int itemX = x + (PAGE_WIDTH - rowWidth) / 2 + col * STEP;
                int itemY = itemsY + row * STEP;
                // Blending back on for every frame, as Patchouli does: drawing an item turns it off, and without
                // it the frame's soft edges come out solid
                RenderSystem.enableBlend();
                graphics.setColor(1F, 1F, 1F, 1F);
                graphics.blit(context.getCraftingTexture(), itemX - 5, itemY - 5, 20, 102, 26, 26, 128, 256);
                context.renderItemStack(graphics, itemX, itemY, mouseX, mouseY, stacks.get(i));
            }
            int rows = (stacks.size() + COLS - 1) / COLS;
            lineY = itemsY + (rows - 1) * STEP + ITEM + FRAME_MARGIN;
        }

        // Where to get it, when there's room for it under everything else
        if (!acquisitionLines.isEmpty()) {
            int titleY = lineY + GAP;
            drawHeading(graphics, context, font, "Acquisition", titleY);
            drawBullets(graphics, context, font, acquisitionLines, titleY + 22);
        }
    }

    /** Draws bullet points from {@code top} down, each wrapped under its own text; returns where they end. */
    private int drawBullets(GuiGraphics graphics, IComponentRenderContext context, Font font, List<String> lines, int top) {
        // In the book's own text font (the small uniform one, unless the book asks for the blocky one)
        net.minecraft.network.chat.Style style = context.getFont();
        Component bullet = Component.literal("•").withStyle(style);
        int textX = BULLET_X + font.width(bullet) + font.width(Component.literal(" ").withStyle(style));
        int lineY = top;
        for (String line : lines) {
            if (line.isBlank()) continue;
            graphics.drawString(font, bullet, x + BULLET_X, lineY, context.getTextColor(), false);
            for (FormattedCharSequence part : font.split(Component.literal(line.trim()).withStyle(style), PAGE_WIDTH - textX)) {
                graphics.drawString(font, part, x + textX, lineY, context.getTextColor(), false);
                lineY += LINE_HEIGHT;
            }
        }
        return lineY;
    }

    /** A centered title with the book's separator under it, as Patchouli draws its own. */
    private void drawHeading(GuiGraphics graphics, IComponentRenderContext context, Font font, String heading, int top) {
        graphics.drawString(font, heading, x + (PAGE_WIDTH - font.width(heading)) / 2, top, context.getHeaderColor(), false);
        RenderSystem.enableBlend();
        graphics.setColor(1F, 1F, 1F, 0.8F);
        graphics.blit(context.getBookTexture(), x + 3, top + 12, 140, 180, 110, 3, 512, 256);
        graphics.setColor(1F, 1F, 1F, 1F);
    }
}
