package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.BlankModRecipe;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ModRarity;
import net.funky_nightshade.funkysenchants.Remnant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The second Duplicating Mods page, under its text: the sum blank mod + mod = mod + mod right below the text, and
 * under it a Remnant holding that blank and mod. Cycles through every mod a blank can copy, the common ones first,
 * then epic, then legendary, each with the blank of its rarity. Only Patchouli loads this (named by class in the
 * duplication_remnant template), so it never loads without Patchouli.
 */
public class DuplicationComponent implements ICustomComponent {
    static final int TICKS_PER_MOD = 30;
    /** Patchouli's page size and text line height, for finding where the page's text ends. */
    static final int PAGE_WIDTH = 116, PAGE_HEIGHT = 156, LINE_HEIGHT = 9;
    /** The lowest a page's contents can reach and stay clear of the book's bottom border. */
    static final int CONTENT_BOTTOM = 146;
    private static final int TEXT_COLOR = 0x000000;
    private static final int SUM_WIDTH = 102;

    /** The page's text (the template passes #text#), measured to place everything under it. */
    private String text = "";
    /** Where the page's text starts. */
    private int textY = 0;

    record Example(ItemStack blank, ItemStack mod) {}

    private transient int x, y;
    private transient String shownText = "";
    private transient List<Example> examples = List.of();
    private transient Level examplesLevel;
    private transient Remnant remnant;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        shownText = lookup.apply(IVariable.wrap(text, registries)).asString();
    }

    /** The first free line under text that starts at textY. */
    static int textBottom(String text, int textY) {
        Font font = Minecraft.getInstance().font;
        return textY + font.split(Component.literal(text), PAGE_WIDTH).size() * LINE_HEIGHT;
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (examplesLevel != level) {
            examplesLevel = level;
            examples = examples(level);
            remnant = createRemnant(level);
        }
        if (examples.isEmpty()) return;
        Example shown = examples.get(context.getTicksInBook() / TICKS_PER_MOD % examples.size());

        // The sum, right under the text
        int sumX = x + (PAGE_WIDTH - SUM_WIDTH) / 2;
        int textBottom = y + textBottom(shownText, textY);
        int sumY = textBottom - 11;
        Font font = Minecraft.getInstance().font;
        context.renderItemStack(graphics, sumX, sumY, mouseX, mouseY, shown.blank());
        graphics.drawString(font, "+", sumX + 20, sumY + 4, TEXT_COLOR, false);
        context.renderItemStack(graphics, sumX + 28, sumY, mouseX, mouseY, shown.mod());
        graphics.drawString(font, "=", sumX + 48, sumY + 4, TEXT_COLOR, false);
        context.renderItemStack(graphics, sumX + 58, sumY, mouseX, mouseY, shown.mod());
        graphics.drawString(font, "+", sumX + 78, sumY + 4, TEXT_COLOR, false);
        context.renderItemStack(graphics, sumX + 86, sumY, mouseX, mouseY, shown.mod());

        // The Remnant filling the rest of the page, holding the blank and the mod it's copying
        if (remnant == null) return;
        remnant.setItemSlot(EquipmentSlot.MAINHAND, shown.blank());
        remnant.setItemSlot(EquipmentSlot.OFFHAND, shown.mod());
        // Placed from the text rather than the sum, so each can be nudged on its own
        float height = y + CONTENT_BOTTOM - (textBottom + 21);
        int top = textBottom + 16;
        float scale = height / remnant.getBbHeight();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + PAGE_WIDTH / 2F, top + height / 2F, 50);
        pose.scale(scale, scale, scale);
        // Its feet half its height below the centre, so the middle of the body sits on the point above
        pose.translate(0, remnant.getBbHeight() / 2F, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        // Turned a little toward the reader, so it doesn't stand flat-on
        pose.mulPose(Axis.YP.rotationDegrees(-25));
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        dispatcher.setRenderShadow(false);
        dispatcher.render(remnant, 0, 0, 0, 0, 1, pose, buffers, 0xF000F0);
        dispatcher.setRenderShadow(true);
        buffers.endBatch();
        pose.popPose();
    }

    /** A Remnant as it's most often met: skeleton with wither skeleton on the head, right arm and left leg. */
    private static Remnant createRemnant(Level level) {
        if (!(FunkysEnchants.REMNANT.get().create(level) instanceof Remnant created)) return null;
        int wither = 1;
        CompoundTag tag = new CompoundTag();
        created.saveWithoutId(tag);
        tag.putInt("SkinParts", wither << 2 * Remnant.PART_HEAD | wither << 2 * Remnant.PART_RIGHT_ARM
                | wither << 2 * Remnant.PART_LEFT_LEG);
        created.load(tag);
        created.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        return created;
    }

    /** Every mod a blank can copy, common first, then epic, then legendary, alphabetical within each. */
    static List<Example> examples(Level level) {
        var registries = level.registryAccess();
        List<ItemStack> mods = new ArrayList<>(FunkysEnchants.allMods(registries));
        mods.sort(Comparator.comparing(mod -> mod.getHoverName().getString()));
        List<Example> examples = new ArrayList<>();
        addRarity(examples, mods, ModRarity.COMMON, FunkysEnchants.BLANK_COMMON_MOD_ITEM.get().getDefaultInstance(), registries);
        addRarity(examples, mods, ModRarity.EPIC, FunkysEnchants.BLANK_EPIC_MOD_ITEM.get().getDefaultInstance(), registries);
        addRarity(examples, mods, ModRarity.LEGENDARY, FunkysEnchants.BLANK_LEGENDARY_MOD_ITEM.get().getDefaultInstance(), registries);
        return examples;
    }

    private static void addRarity(List<Example> examples, List<ItemStack> mods, ModRarity rarity, ItemStack blank,
                                  HolderLookup.Provider registries) {
        for (ItemStack mod : mods) {
            if (BlankModRecipe.isModOfRarity(mod, rarity, registries)) examples.add(new Example(blank, mod));
        }
    }
}
