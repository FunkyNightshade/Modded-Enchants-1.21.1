package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.Remnant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The guide's Remnant page: the entity frame Patchouli's own entity pages use, with a Remnant in it that turns and
 * switches between its variants every couple of seconds, titled underneath. Only Patchouli loads this (named by
 * class in the remnant_variants template), so it never loads without Patchouli.
 */
public class RemnantVariantsComponent implements ICustomComponent {
    /** Each variant: its name and the skin of each body part, packed as Remnant's SkinParts. */
    private record Variant(String name, int skinParts) {}

    // The skeleton's skin mixed with another (wither 1, stray 2, bogged 3) on the head, right arm and left leg
    private static final List<Variant> VARIANTS = List.of(
            new Variant("Skeleton & Wither", mixed(1)),
            new Variant("Skeleton & Stray", mixed(2)),
            new Variant("Skeleton & Bogged", mixed(3)));
    private static final int TICKS_PER_VARIANT = 40;
    // Under the frame, the same whichever variant is showing
    private static final String TITLE = "Remnant Variants";
    // The entity frame in the book texture, as Patchouli's entity page draws it
    private static final int FRAME_U = 405, FRAME_V = 149, FRAME_SIZE = 106;

    private transient int x, y;
    private transient List<Remnant> remnants = List.of();
    private transient Level remnantsLevel;

    private static int mixed(int skin) {
        return skin << 2 * Remnant.PART_HEAD | skin << 2 * Remnant.PART_RIGHT_ARM | skin << 2 * Remnant.PART_LEFT_LEG;
    }

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {}

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        graphics.blit(context.getBookTexture(), x, y, FRAME_U, FRAME_V, FRAME_SIZE, FRAME_SIZE, 512, 256);

        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (remnantsLevel != level) createRemnants(level);
        if (remnants.isEmpty()) return;

        int index = context.getTicksInBook() / TICKS_PER_VARIANT % remnants.size();
        Remnant remnant = remnants.get(index);
        float size = Math.max(1F, Math.max(remnant.getBbWidth(), remnant.getBbHeight()));
        float scale = 100F / size * 0.8F;
        float offset = Math.max(remnant.getBbHeight(), size) * 0.5F;
        renderEntity(graphics, remnant, x + FRAME_SIZE / 2F, y + FRAME_SIZE / 2F,
                context.getTicksInBook() + pticks, scale, offset);

        Font font = Minecraft.getInstance().font;
        String name = TITLE;
        graphics.drawString(font, name, x + (FRAME_SIZE - font.width(name)) / 2, y + FRAME_SIZE + 3,
                context.getHeaderColor(), false);
    }

    private void createRemnants(Level level) {
        remnantsLevel = level;
        List<Remnant> made = new ArrayList<>();
        for (Variant variant : VARIANTS) {
            Remnant remnant = FunkysEnchants.REMNANT.get().create(level);
            if (remnant == null) continue;
            CompoundTag tag = new CompoundTag();
            remnant.saveWithoutId(tag);
            tag.putInt("SkinParts", variant.skinParts());
            remnant.load(tag);
            remnant.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            made.add(remnant);
        }
        remnants = made;
    }

    /** As Patchouli's entity page draws its entity. */
    private static void renderEntity(GuiGraphics graphics, Remnant entity, float x, float y, float rotation,
                                     float scale, float offset) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 50);
        pose.scale(scale, scale, scale);
        pose.translate(0, offset, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.mulPose(Axis.YP.rotationDegrees(rotation));
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        dispatcher.setRenderShadow(false);
        dispatcher.render(entity, 0, 0, 0, 0, 1, pose, buffers, 0xF000F0);
        dispatcher.setRenderShadow(true);
        buffers.endBatch();
        pose.popPose();
    }
}
