package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.BoggedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SkeletonModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.armortrim.ArmorTrim;

import javax.annotation.Nullable;

/**
 * A remnant's head in its netherite helmet, as floated in the Tainted Transmuter's cage and drawn on its
 * item.
 */
public final class RemnantSkullModel {
    private static final ResourceLocation HELMET_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/models/armor/netherite_layer_1.png");

    private final ModelPart head;
    // The bogged's head, with its mushrooms
    private final ModelPart boggedHead;
    // The stray's and bogged's clothes over the head (head and hat), drawn on their slightly inflated outer layers
    private final ModelPart[] strayClothes;
    private final ModelPart[] boggedClothes;
    private final ModelPart helmet;

    public RemnantSkullModel(EntityModelSet models) {
        SkeletonModel<AbstractSkeleton> skeleton = new SkeletonModel<>(models.bakeLayer(ModelLayers.SKELETON));
        HumanoidModel<AbstractSkeleton> armor = new HumanoidModel<>(models.bakeLayer(ModelLayers.SKELETON_OUTER_ARMOR));
        this.head = skeleton.head;
        this.boggedHead = new BoggedModel(models.bakeLayer(ModelLayers.BOGGED)).head;
        this.strayClothes = headClothes(models, ModelLayers.STRAY_OUTER_LAYER);
        this.boggedClothes = headClothes(models, ModelLayers.BOGGED_OUTER_LAYER);
        this.helmet = armor.head;
        // Posed entirely through the pose stack
        this.head.resetPose();
        this.boggedHead.resetPose();
        this.helmet.resetPose();
    }

    private static ModelPart[] headClothes(EntityModelSet models, ModelLayerLocation layer) {
        SkeletonModel<AbstractSkeleton> clothes = new SkeletonModel<>(models.bakeLayer(layer));
        clothes.head.resetPose();
        clothes.hat.resetPose();
        return new ModelPart[] {clothes.head, clothes.hat};
    }

    /** Draws the head centred on the pose stack's origin, its face toward -Z. */
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, RemnantSkin skin,
                       @Nullable ArmorTrim trim) {
        poseStack.pushPose();
        // Entity models are built upside down, with the head sitting on its neck at the origin
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.translate(0.0F, 0.25F, 0.0F);
        ModelPart skull = skin == RemnantSkin.BOGGED ? boggedHead : head;
        skull.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(skin.texture())),
                packedLight, OverlayTexture.NO_OVERLAY);
        ModelPart[] clothes = skin == RemnantSkin.STRAY ? strayClothes : skin == RemnantSkin.BOGGED ? boggedClothes : null;
        if (clothes != null) {
            VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(skin.overlay()));
            for (ModelPart part : clothes) part.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        }
        helmet.render(poseStack, buffer.getBuffer(RenderType.armorCutoutNoCull(HELMET_TEXTURE)),
                packedLight, OverlayTexture.NO_OVERLAY);
        if (trim != null) {
            // The same way worn armor gets its trim (see HumanoidArmorLayer#renderTrim)
            TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET)
                    .getSprite(trim.outerTexture(ArmorMaterials.NETHERITE));
            VertexConsumer consumer = sprite.wrap(buffer.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal())));
            helmet.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }
}
