package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.SkeletonModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.SkeletonRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws each merchant as a patchwork of the two vanilla skins: the normal pass draws only the
 * parts with the skeleton skin, then a layer redraws the same posed model with the wither
 * skeleton skin, showing only the remaining parts. Both skins share one UV layout.
 */
public class SkeletonMerchantRenderer extends SkeletonRenderer<SkeletonMerchant> {
    private static final ResourceLocation WITHER_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/skeleton/wither_skeleton.png");

    public SkeletonMerchantRenderer(EntityRendererProvider.Context context) {
        super(context);
        addLayer(new WitherPartsLayer(this));
    }

    @Override
    public void render(SkeletonMerchant merchant, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        showParts(getModel(), merchant, false);
        super.render(merchant, entityYaw, partialTicks, poseStack, buffer, packedLight);
        getModel().setAllVisible(true);
    }

    /** Shows only the parts whose skin is wither ({@code wither} true) or normal (false). */
    private static void showParts(SkeletonModel<SkeletonMerchant> model, SkeletonMerchant merchant, boolean wither) {
        model.head.visible = merchant.isWitherPart(SkeletonMerchant.PART_HEAD) == wither;
        model.hat.visible = model.head.visible;
        model.body.visible = merchant.isWitherPart(SkeletonMerchant.PART_BODY) == wither;
        model.rightArm.visible = merchant.isWitherPart(SkeletonMerchant.PART_RIGHT_ARM) == wither;
        model.leftArm.visible = merchant.isWitherPart(SkeletonMerchant.PART_LEFT_ARM) == wither;
        model.rightLeg.visible = merchant.isWitherPart(SkeletonMerchant.PART_RIGHT_LEG) == wither;
        model.leftLeg.visible = merchant.isWitherPart(SkeletonMerchant.PART_LEFT_LEG) == wither;
    }

    private static final class WitherPartsLayer extends RenderLayer<SkeletonMerchant, SkeletonModel<SkeletonMerchant>> {
        private WitherPartsLayer(RenderLayerParent<SkeletonMerchant, SkeletonModel<SkeletonMerchant>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, SkeletonMerchant merchant,
                           float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                           float netHeadYaw, float headPitch) {
            if (merchant.isInvisible()) return;
            SkeletonModel<SkeletonMerchant> model = getParentModel();
            showParts(model, merchant, true);
            model.renderToBuffer(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(WITHER_TEXTURE)),
                    packedLight, LivingEntityRenderer.getOverlayCoords(merchant, 0.0F));
            // Restore the normal pass's visibility for any layer drawn after this one
            showParts(model, merchant, false);
        }
    }
}
