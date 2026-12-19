package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.Remnant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Misc category's front page in the guide: under its title, a Remnant standing still (as on the Bartering page),
 * switching between its variants every few seconds. Drawn by GuiBookCategoryMixin.
 */
public final class CategoryRemnants {
    /** Each variant: its name and the skin mixed with the skeleton's (wither 1, stray 2, bogged 3). */
    private record Variant(String name, int skin) {}

    private static final List<Variant> VARIANTS = List.of(
            new Variant("Skeleton & Wither", 1),
            new Variant("Skeleton & Stray", 2),
            new Variant("Skeleton & Bogged", 3));
    private static final int TICKS_PER_VARIANT = 60;
    /** Turned a little toward the reader, as on the Bartering page. */
    private static final float ROTATION = -25F;
    // Below the title: the Remnant's middle, and its height
    private static final int CENTER_Y = 82;
    private static final float HEIGHT = 90F;

    private static List<Remnant> remnants = List.of();
    @Nullable
    private static Level remnantsLevel;

    private CategoryRemnants() {}

    /** Draws on the left page; (pageX, pageY) is the page's top-left corner. */
    public static void render(GuiGraphics g, int pageX, int pageY, int pageWidth, int ticksInBook, int nameColor) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (remnantsLevel != level) create(level);
        if (remnants.isEmpty()) return;

        int index = ticksInBook / TICKS_PER_VARIANT % remnants.size();
        Remnant remnant = remnants.get(index);
        float scale = HEIGHT / remnant.getBbHeight();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(pageX + pageWidth / 2F, pageY + CENTER_Y, 50);
        pose.scale(scale, scale, scale);
        pose.translate(0, remnant.getBbHeight() / 2F, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.mulPose(Axis.YP.rotationDegrees(ROTATION));
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        dispatcher.setRenderShadow(false);
        dispatcher.render(remnant, 0, 0, 0, 0, 1, pose, buffers, 0xF000F0);
        dispatcher.setRenderShadow(true);
        buffers.endBatch();
        pose.popPose();
    }

    private static void create(Level level) {
        remnantsLevel = level;
        List<Remnant> made = new ArrayList<>();
        for (Variant variant : VARIANTS) {
            Remnant remnant = FunkysEnchants.REMNANT.get().create(level);
            if (remnant == null) continue;
            int skin = variant.skin();
            CompoundTag tag = new CompoundTag();
            remnant.saveWithoutId(tag);
            tag.putInt("SkinParts", skin << 2 * Remnant.PART_HEAD | skin << 2 * Remnant.PART_RIGHT_ARM
                    | skin << 2 * Remnant.PART_LEFT_LEG);
            remnant.load(tag);
            remnant.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            made.add(remnant);
        }
        remnants = made;
    }
}
