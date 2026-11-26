package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import net.minecraft.client.model.BoggedModel;
import net.minecraft.client.model.SkeletonModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.SkeletonRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.model.geom.EntityModelSet;

/**
 * Draws each remnant as a patchwork of the vanilla skeleton, wither skeleton, stray and bogged skins: the normal pass
 * draws only the parts with the skeleton skin, then a layer redraws the same posed model once per other skin, showing
 * only that skin's parts. All four skins share one UV layout. Stray and bogged parts also get their clothes, and a
 * bogged head its mushrooms.
 */
public class RemnantRenderer extends SkeletonRenderer<Remnant> {
    // For drawing a remnant being caught, part by part (see renderCapture)
    private final SkeletonModel<Remnant> strayClothes;
    private final SkeletonModel<Remnant> boggedClothes;
    private final RemnantSkullModel skull;

    public RemnantRenderer(EntityRendererProvider.Context context) {
        super(context);
        addLayer(new SkinPartsLayer(this, context.getModelSet()));
        this.strayClothes = new SkeletonModel<>(context.getModelSet().bakeLayer(ModelLayers.STRAY_OUTER_LAYER));
        this.boggedClothes = new SkeletonModel<>(context.getModelSet().bakeLayer(ModelLayers.BOGGED_OUTER_LAYER));
        this.skull = new RemnantSkullModel(context.getModelSet());
    }

    @Override
    public void render(Remnant remnant, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        if (remnant.isBeingCaptured()) {
            renderCapture(remnant, partialTicks, poseStack, buffer, packedLight);
            return;
        }
        showParts(getModel(), remnant, RemnantSkin.SKELETON);
        super.render(remnant, entityYaw, partialTicks, poseStack, buffer, packedLight);
        getModel().setAllVisible(true);
    }

    /**
     * Draws a remnant being caught in a Transmuter Cage (see {@link RemnantCapture}): risen up, its bones drifting
     * apart and shaking, then flying off and shrinking away, while its head, helmet and all, is pulled into the cage.
     * Each part is drawn on its own, in its own skin, so it can move separately.
     */
    private void renderCapture(Remnant remnant, float partialTicks, PoseStack poseStack, MultiBufferSource buffer,
                               int packedLight) {
        float time = remnant.captureTime(partialTicks);
        int seed = remnant.getId();
        float bodyYaw = Mth.rotLerp(partialTicks, remnant.yBodyRotO, remnant.yBodyRot);
        SkeletonModel<Remnant> model = getModel();

        if (RemnantCapture.bonesShown(time)) {
            model.setAllVisible(true);
            model.setupAnim(remnant, 0.0F, 0.0F, remnant.tickCount + partialTicks, 0.0F, 0.0F);
            poseStack.pushPose();
            // The same placing as LivingEntityRenderer#render, raised by however far it has risen
            poseStack.translate(0.0F, RemnantCapture.rise(time), 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            poseStack.translate(0.0F, -1.501F, 0.0F);
            for (int part = Remnant.PART_BODY; part < Remnant.PART_COUNT; part++) {
                float scale = RemnantCapture.partScale(part, time, seed);
                if (scale <= 0.0F) continue;
                RemnantSkin skin = remnant.partSkin(part);
                ModelPart bone = part(model, part);
                PartPose pose = bone.storePose();
                Vector3f offset = RemnantCapture.partOffset(part, time, seed);
                Vector3f spin = RemnantCapture.partSpin(part, time, seed);
                bone.x += offset.x;
                bone.y += offset.y;
                bone.z += offset.z;
                bone.xRot += spin.x;
                bone.yRot += spin.y;
                bone.zRot += spin.z;
                bone.xScale = bone.yScale = bone.zScale = scale;
                bone.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(skin.texture())),
                        packedLight, OverlayTexture.NO_OVERLAY);
                SkeletonModel<Remnant> clothes = skin == RemnantSkin.STRAY ? strayClothes
                        : skin == RemnantSkin.BOGGED ? boggedClothes : null;
                if (clothes != null) {
                    ModelPart cloth = part(clothes, part);
                    cloth.copyFrom(bone);
                    cloth.xScale = cloth.yScale = cloth.zScale = scale;
                    cloth.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(skin.overlay())),
                            packedLight, OverlayTexture.NO_OVERLAY);
                    cloth.xScale = cloth.yScale = cloth.zScale = 1.0F;
                }
                bone.loadPose(pose);
                bone.xScale = bone.yScale = bone.zScale = 1.0F;
            }
            poseStack.popPose();
        }

        // The head, in its netherite helmet, turned the way the body faces and rattling with the rest; gone once
        // it's in the cage, while the last bones finish vanishing
        if (time >= RemnantCapture.HEAD_ARRIVE_TICK) return;
        Vec3 head = RemnantCapture.headPosition(time, seed, bodyYaw, remnant.captureHandOffset(partialTicks));
        Vector3f spin = RemnantCapture.partSpin(Remnant.PART_HEAD, time, seed);
        float scale = RemnantCapture.partScale(Remnant.PART_HEAD, time, seed);
        poseStack.pushPose();
        poseStack.translate(head.x, head.y, head.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        poseStack.mulPose(Axis.YP.rotation(spin.y));
        poseStack.mulPose(Axis.XP.rotation(spin.x));
        poseStack.mulPose(Axis.ZP.rotation(spin.z));
        poseStack.scale(scale, scale, scale);
        skull.render(poseStack, buffer, packedLight, remnant.partSkin(Remnant.PART_HEAD), null);
        poseStack.popPose();
    }

    private static ModelPart part(SkeletonModel<Remnant> model, int part) {
        return switch (part) {
            case Remnant.PART_HEAD -> model.head;
            case Remnant.PART_BODY -> model.body;
            case Remnant.PART_RIGHT_ARM -> model.rightArm;
            case Remnant.PART_LEFT_ARM -> model.leftArm;
            case Remnant.PART_RIGHT_LEG -> model.rightLeg;
            default -> model.leftLeg;
        };
    }

    /** Shows only the parts wearing this skin. Returns whether any part is shown. */
    private static boolean showParts(SkeletonModel<Remnant> model, Remnant remnant, RemnantSkin skin) {
        model.head.visible = remnant.partSkin(Remnant.PART_HEAD) == skin;
        model.hat.visible = model.head.visible;
        model.body.visible = remnant.partSkin(Remnant.PART_BODY) == skin;
        model.rightArm.visible = remnant.partSkin(Remnant.PART_RIGHT_ARM) == skin;
        model.leftArm.visible = remnant.partSkin(Remnant.PART_LEFT_ARM) == skin;
        model.rightLeg.visible = remnant.partSkin(Remnant.PART_RIGHT_LEG) == skin;
        model.leftLeg.visible = remnant.partSkin(Remnant.PART_LEFT_LEG) == skin;
        return model.head.visible || model.body.visible || model.rightArm.visible || model.leftArm.visible
                || model.rightLeg.visible || model.leftLeg.visible;
    }

    private static final class SkinPartsLayer extends RenderLayer<Remnant, SkeletonModel<Remnant>> {
        // Slightly inflated copies of the skeleton model that the stray's and bogged's clothes are drawn on
        private final SkeletonModel<Remnant> strayClothes;
        private final SkeletonModel<Remnant> boggedClothes;
        // The bogged's head, which carries its mushrooms
        private final ModelPart boggedHead;

        private SkinPartsLayer(RenderLayerParent<Remnant, SkeletonModel<Remnant>> parent, EntityModelSet models) {
            super(parent);
            this.strayClothes = new SkeletonModel<>(models.bakeLayer(ModelLayers.STRAY_OUTER_LAYER));
            this.boggedClothes = new SkeletonModel<>(models.bakeLayer(ModelLayers.BOGGED_OUTER_LAYER));
            this.boggedHead = new BoggedModel(models.bakeLayer(ModelLayers.BOGGED)).head;
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, Remnant remnant,
                           float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                           float netHeadYaw, float headPitch) {
            if (remnant.isInvisible()) return;
            SkeletonModel<Remnant> model = getParentModel();
            int overlay = LivingEntityRenderer.getOverlayCoords(remnant, 0.0F);

            for (RemnantSkin skin : RemnantSkin.values()) {
                if (skin == RemnantSkin.SKELETON || !showParts(model, remnant, skin)) continue;
                if (skin == RemnantSkin.BOGGED && model.head.visible) {
                    // Drawn from the bogged model instead, mushrooms and all
                    model.head.visible = false;
                    model.hat.visible = false;
                    boggedHead.copyFrom(model.head);
                    boggedHead.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(skin.texture())),
                            packedLight, overlay);
                }
                model.renderToBuffer(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(skin.texture())),
                        packedLight, overlay);
            }

            renderClothes(strayClothes, RemnantSkin.STRAY, model, remnant, poseStack, buffer, packedLight, overlay);
            renderClothes(boggedClothes, RemnantSkin.BOGGED, model, remnant, poseStack, buffer, packedLight, overlay);

            // Restore the normal pass's visibility for any layer drawn after this one
            showParts(model, remnant, RemnantSkin.SKELETON);
        }

        /** Draws a skin's clothes over just the parts wearing that skin, posed like the remnant. */
        private static void renderClothes(SkeletonModel<Remnant> clothes, RemnantSkin skin, SkeletonModel<Remnant> model,
                                          Remnant remnant, PoseStack poseStack, MultiBufferSource buffer,
                                          int packedLight, int overlay) {
            model.copyPropertiesTo(clothes);
            if (!showParts(clothes, remnant, skin)) return;
            clothes.renderToBuffer(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(skin.overlay())),
                    packedLight, overlay);
        }
    }
}
