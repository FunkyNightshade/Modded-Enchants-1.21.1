package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.Remnant;
import net.minecraft.client.Minecraft;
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

import java.util.function.UnaryOperator;

/**
 * A mob standing still, centred on the component's position and fitted to {@code height} pixels tall and
 * {@code width} wide. A Remnant is shown as it's most often met: skeleton mixed with wither skeleton, in its
 * netherite helmet. Named by class in the model_section template, so only Patchouli ever loads it.
 */
public class EntityModelComponent implements ICustomComponent {
    private String entity = "funkysenchants:remnant";
    private float height = 64F;
    private float width = 104F;
    /** Turned a little toward the reader, so it doesn't stand flat-on. */
    private float rotation = -25F;

    private transient int x, y;
    private transient String shownEntity = "funkysenchants:remnant";
    private transient net.minecraft.world.entity.Entity remnant;
    private transient Level remnantLevel;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        String id = lookup.apply(IVariable.wrap(entity, registries)).asString();
        if (!id.isEmpty()) shownEntity = id;
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (remnantLevel != level) {
            remnantLevel = level;
            remnant = net.minecraft.world.entity.EntityType.byString(shownEntity).map(type -> type.create(level)).orElse(null);
            if (remnant instanceof Remnant caught) {
                // The skeleton's skin with the wither skeleton's on the head, right arm and left leg
                int wither = 1;
                CompoundTag tag = new CompoundTag();
                remnant.saveWithoutId(tag);
                tag.putInt("SkinParts", wither << 2 * Remnant.PART_HEAD | wither << 2 * Remnant.PART_RIGHT_ARM
                        | wither << 2 * Remnant.PART_LEFT_LEG);
                remnant.load(tag);
                caught.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            }
        }
        if (remnant == null) return;

        // Some models reach past their hitbox: a witch's hat sticks up above hers, so she's drawn smaller to keep it
        // clear of the title (and centred a little lower, under the hat)
        boolean witch = remnant instanceof net.minecraft.world.entity.monster.Witch;
        float fit = witch ? 0.8F : 1.0F;
        float scale = Math.min(height / remnant.getBbHeight(), width / remnant.getBbWidth()) * fit;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y + (witch ? 4 : 0), 50);
        pose.scale(scale, scale, scale);
        // Its feet half its height below the centre, so the middle of the body sits on (x, y)
        pose.translate(0, remnant.getBbHeight() / 2F, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        // The dragon's model is built facing the other way from other mobs'
        boolean dragon = remnant instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon;
        pose.mulPose(Axis.YP.rotationDegrees(rotation + (dragon ? 180 : 0)));
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        dispatcher.setRenderShadow(false);
        dispatcher.render(remnant, 0, 0, 0, 0, 1, pose, buffers, 0xF000F0);
        dispatcher.setRenderShadow(true);
        buffers.endBatch();
        pose.popPose();
    }
}
