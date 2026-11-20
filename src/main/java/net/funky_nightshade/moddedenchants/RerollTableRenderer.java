package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.moddedenchants.block.entity.RerollTableEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SkeletonModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.phys.AABB;

/**
 * Floats a skeleton merchant's head, netherite helmet and all, above the Tainted Reroll Table. Like the merchants,
 * the skull is a plain or wither skeleton's depending on the table.
 */
public class RerollTableRenderer implements BlockEntityRenderer<RerollTableEntity> {
    private static final ResourceLocation SKELETON_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/skeleton/skeleton.png");
    private static final ResourceLocation WITHER_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/skeleton/wither_skeleton.png");
    private static final ResourceLocation HELMET_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/models/armor/netherite_layer_1.png");

    private static final float BOB_HEIGHT = 0.04F;
    private static final float BOB_SPEED = 0.08F;

    private final ModelPart head;
    private final ModelPart helmet;
    private final ItemRenderer itemRenderer;

    public RerollTableRenderer(BlockEntityRendererProvider.Context context) {
        SkeletonModel<AbstractSkeleton> skeleton = new SkeletonModel<>(context.bakeLayer(ModelLayers.SKELETON));
        HumanoidModel<AbstractSkeleton> armor = new HumanoidModel<>(context.bakeLayer(ModelLayers.SKELETON_OUTER_ARMOR));
        this.head = skeleton.head;
        this.helmet = armor.head;
        this.itemRenderer = context.getItemRenderer();
        // Posed entirely through the pose stack below
        this.head.resetPose();
        this.helmet.resetPose();
    }

    @Override
    public void render(RerollTableEntity table, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        float time = table.time + partialTick;
        // A faint, slow sway on top, so the head never sits perfectly still between looks
        float yaw = Mth.lerp(partialTick, table.oYaw, table.yaw) + Mth.sin(time * 0.031F) * 0.03F
                + table.renderExtraYaw(partialTick);
        float pitch = Mth.lerp(partialTick, table.oPitch, table.pitch) + Mth.sin(time * 0.047F + 1.3F) * 0.025F
                + table.renderExtraPitch(partialTick);
        Vec3 offset = table.renderOffset(partialTick);
        boolean wither = RandomSource.create(table.getBlockPos().asLong()).nextBoolean();

        poseStack.pushPose();
        poseStack.translate(0.5 + offset.x,
                RerollTableEntity.HEAD_CENTER_Y + Mth.sin(time * BOB_SPEED) * BOB_HEIGHT + offset.y, 0.5 + offset.z);
        // Turns and tilts around the middle of the head; the model's face points toward -Z
        poseStack.mulPose(Axis.YP.rotation(yaw));
        poseStack.mulPose(Axis.XP.rotation(pitch));

        // Anything it's carrying hangs from its jaw
        ItemStack carried = table.carriedItem();
        if (!carried.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.3F, -0.3F);
            poseStack.scale(0.6F, 0.6F, 0.6F);
            itemRenderer.renderStatic(carried, ItemDisplayContext.GROUND, packedLight, OverlayTexture.NO_OVERLAY,
                    poseStack, buffer, table.getLevel(), (int) table.getBlockPos().asLong());
            poseStack.popPose();
        }
        // Entity models are built upside down, with the head sitting on its neck at the origin
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.translate(0.0F, 0.25F, 0.0F);

        head.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(wither ? WITHER_TEXTURE : SKELETON_TEXTURE)),
                packedLight, OverlayTexture.NO_OVERLAY);
        helmet.render(poseStack, buffer.getBuffer(RenderType.armorCutoutNoCull(HELMET_TEXTURE)),
                packedLight, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(RerollTableEntity table) {
        return table.renderBounds();
    }
}
