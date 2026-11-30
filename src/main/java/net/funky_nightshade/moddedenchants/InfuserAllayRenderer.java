package net.funky_nightshade.moddedenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AllayModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.allay.Allay;

/**
 * Draws the allay infuser's allay: vanilla's allay, except that while it infuses it holds its arms up over its head
 * the way an evoker does casting a spell.
 */
public class InfuserAllayRenderer extends MobRenderer<Allay, AllayModel> {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/allay/allay.png");

    /** The allay's model, with its arms raised whenever {@link #raised} is set. */
    public static class RaisedArmsModel extends AllayModel {
        public boolean raised;
        private final ModelPart rightArm, leftArm;

        public RaisedArmsModel(ModelPart root) {
            super(root);
            ModelPart body = root.getChild("root").getChild("body");
            rightArm = body.getChild("right_arm");
            leftArm = body.getChild("left_arm");
        }

        @Override
        public void setupAnim(Allay entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
                              float headPitch) {
            super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
            if (!raised) return;
            // The evoker's spellcasting arms: up and out, swaying a little
            float sway = Mth.cos(ageInTicks * 0.6662F) * 0.25F;
            rightArm.xRot = sway;
            leftArm.xRot = sway;
            rightArm.yRot = 0.0F;
            leftArm.yRot = 0.0F;
            rightArm.zRot = Mth.PI * 3.0F / 4.0F;
            leftArm.zRot = -Mth.PI * 3.0F / 4.0F;
        }
    }

    private final RaisedArmsModel raisedModel;

    private InfuserAllayRenderer(EntityRendererProvider.Context context, RaisedArmsModel model) {
        super(context, model, 0.0F);
        this.raisedModel = model;
        addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    /** Made from the game's own renderers and models, as the entity renderers are. */
    public static InfuserAllayRenderer create() {
        Minecraft minecraft = Minecraft.getInstance();
        EntityRendererProvider.Context context = new EntityRendererProvider.Context(
                minecraft.getEntityRenderDispatcher(), minecraft.getItemRenderer(), minecraft.getBlockRenderer(),
                minecraft.getEntityRenderDispatcher().getItemInHandRenderer(), minecraft.getResourceManager(),
                minecraft.getEntityModels(), minecraft.font);
        return new InfuserAllayRenderer(context, new RaisedArmsModel(context.bakeLayer(ModelLayers.ALLAY)));
    }

    public void setArmsRaised(boolean raised) {
        raisedModel.raised = raised;
    }

    @Override
    public ResourceLocation getTextureLocation(Allay allay) {
        return TEXTURE;
    }

    // Allays glow as brightly as vanilla draws them
    @Override
    protected int getBlockLightLevel(Allay allay, BlockPos pos) {
        return 15;
    }
}
