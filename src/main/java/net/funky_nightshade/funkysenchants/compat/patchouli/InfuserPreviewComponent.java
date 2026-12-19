package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.function.UnaryOperator;

/**
 * A Mod Infuser in the guide, standing still and seen a little from above, with what's caught on it hovering over it
 * where it would in the world: {@code creature} "allay" or "vex" (holding its iron sword, as the infuser shows it).
 * Centred on the component's position. Named by class in the infuser_preview template, so only Patchouli loads it.
 */
public class InfuserPreviewComponent implements ICustomComponent {
    private String creature = "allay";
    /** Pixels a block takes up. */
    private float blockSize = 44F;

    private transient int x, y;
    private transient String shownCreature = "allay";
    private transient Mob mob;
    private transient Level mobLevel;

    /** Turned a little toward the reader, and tipped to show the top of the infuser. */
    private static final float YAW = -30F, PITCH = 20F;
    /** The creature's height, for centring the whole picture: the block and what hovers over it. */
    private static final float CREATURE_HEIGHT = 0.6F;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        String value = lookup.apply(IVariable.wrap(creature, registries)).asString();
        if (!value.isEmpty()) shownCreature = value;
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null) return;
        if (mobLevel != level) {
            mobLevel = level;
            mob = shownCreature.equals("vex") ? EntityType.VEX.create(level) : EntityType.ALLAY.create(level);
            if (mob != null && shownCreature.equals("vex")) {
                mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            }
        }

        float hover = (float) ModInfuserEntity.HOME_HEIGHT;
        float middle = (hover + CREATURE_HEIGHT) / 2F;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 100);
        // The book's y runs downward, which mirrors the model: flipped back left to right, so its faces aren't drawn
        // inside out (the game hides the faces it takes for the back ones)
        pose.scale(-1F, 1F, 1F);
        pose.scale(blockSize, blockSize, blockSize);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.mulPose(Axis.XP.rotationDegrees(PITCH));
        pose.mulPose(Axis.YP.rotationDegrees(YAW));
        pose.translate(0, -middle, 0);

        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        // The infuser, its corner moved so it stands centred under the creature
        pose.pushPose();
        pose.translate(-0.5F, 0, -0.5F);
        minecraft.getBlockRenderer().renderSingleBlock(FunkysEnchants.MOD_INFUSER_BLOCK.get().defaultBlockState(),
                pose, buffers, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();

        if (mob != null) {
            EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
            dispatcher.setRenderShadow(false);
            dispatcher.render(mob, 0, hover, 0, 0, 1, pose, buffers, 0xF000F0);
            dispatcher.setRenderShadow(true);
        }
        buffers.endBatch();
        pose.popPose();
    }
}
