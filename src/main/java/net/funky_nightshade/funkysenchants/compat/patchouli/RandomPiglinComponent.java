package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.HolderLookup;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.function.UnaryOperator;

/**
 * The guide's piglin bartering picture: the book's entity frame with a piglin standing still in it, as the villager
 * acquisition pages show their villager. Each time the page opens it's a different piglin: a golden sword or a
 * crossbow, and some golden armor. Only Patchouli loads this (named by class in the acquisition_piglin template).
 */
public class RandomPiglinComponent implements ICustomComponent {
    // The entity frame in the book texture, as Patchouli's entity page draws it
    private static final int FRAME_U = 405, FRAME_V = 149, FRAME_SIZE = 106;
    /** Turned the same way as the villagers on their pages. */
    private static final float ROTATION = -30.0F;
    private static final float ARMOR_CHANCE = 0.35F;

    private transient int x, y;
    private transient Piglin piglin;
    private transient Level piglinLevel;
    private transient boolean reroll = true;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
        reroll = true; // a new piglin each time the page is opened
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
        if (reroll || piglinLevel != level || piglin == null) {
            piglin = randomPiglin(level);
            piglinLevel = level;
            reroll = false;
        }
        if (piglin == null) return;

        float size = Math.max(1F, Math.max(piglin.getBbWidth(), piglin.getBbHeight()));
        float scale = 100F / size * 0.8F;
        float offset = Math.max(piglin.getBbHeight(), size) * 0.5F;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + FRAME_SIZE / 2F, y + FRAME_SIZE / 2F, 50);
        pose.scale(scale, scale, scale);
        pose.translate(0, offset, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.mulPose(Axis.YP.rotationDegrees(ROTATION));
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        dispatcher.setRenderShadow(false);
        dispatcher.render(piglin, 0, 0, 0, 0, 1, pose, buffers, 0xF000F0);
        dispatcher.setRenderShadow(true);
        buffers.endBatch();
        pose.popPose();
    }

    private static Piglin randomPiglin(Level level) {
        Piglin piglin = EntityType.PIGLIN.create(level);
        if (piglin == null) return null;
        // No shaking, as a piglin about to zombify would in the Overworld
        piglin.setImmuneToZombification(true);
        piglin.setNoAi(true);
        RandomSource random = RandomSource.create();
        piglin.setItemSlot(EquipmentSlot.MAINHAND,
                new ItemStack(random.nextBoolean() ? Items.GOLDEN_SWORD : Items.CROSSBOW));
        if (random.nextFloat() < ARMOR_CHANCE) piglin.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        if (random.nextFloat() < ARMOR_CHANCE) piglin.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.GOLDEN_CHESTPLATE));
        if (random.nextFloat() < ARMOR_CHANCE) piglin.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.GOLDEN_LEGGINGS));
        if (random.nextFloat() < ARMOR_CHANCE) piglin.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.GOLDEN_BOOTS));
        return piglin;
    }
}
