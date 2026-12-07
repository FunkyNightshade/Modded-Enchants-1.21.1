package net.funky_nightshade.funkysenchants;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;

/**
 * Draws a {@link PlayerBody} like a player: the copied player's skin, with slim or wide arms to match it, their
 * armor and held items, and a player's arm poses when drawing a bow or crossbow.
 */
public class PlayerBodyRenderer extends EntityRenderer<PlayerBody> {
    private final Body wide;
    private final Body slim;

    public PlayerBodyRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.wide = new Body(context, false);
        this.slim = new Body(context, true);
        this.shadowRadius = 0.5F;
    }

    private static PlayerSkin skin(PlayerBody body) {
        GameProfile profile = body.profile();
        if (profile == null) return DefaultPlayerSkin.get(body.getUUID());
        return Minecraft.getInstance().getSkinManager().getInsecureSkin(profile);
    }

    @Override
    public void render(PlayerBody body, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        (skin(body).model() == PlayerSkin.Model.SLIM ? slim : wide)
                .render(body, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(PlayerBody body) {
        return skin(body).texture();
    }

    private static final class Body extends HumanoidMobRenderer<PlayerBody, PlayerModel<PlayerBody>> {
        private Body(EntityRendererProvider.Context context, boolean slim) {
            super(context, new PlayerModel<>(context.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim),
                    0.5F);
            addLayer(new HumanoidArmorLayer<>(this,
                    new HumanoidArmorModel<>(context.bakeLayer(
                            slim ? ModelLayers.PLAYER_SLIM_INNER_ARMOR : ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidArmorModel<>(context.bakeLayer(
                            slim ? ModelLayers.PLAYER_SLIM_OUTER_ARMOR : ModelLayers.PLAYER_OUTER_ARMOR)),
                    context.getModelManager()));
        }

        @Override
        public ResourceLocation getTextureLocation(PlayerBody body) {
            return skin(body).texture();
        }

        @Override
        public void render(PlayerBody body, float entityYaw, float partialTick, PoseStack poseStack,
                           MultiBufferSource buffer, int packedLight) {
            HumanoidModel.ArmPose main = armPose(body, InteractionHand.MAIN_HAND);
            HumanoidModel.ArmPose off = armPose(body, InteractionHand.OFF_HAND);
            if (main.isTwoHanded()) off = body.getOffhandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
            if (body.getMainArm() == HumanoidArm.RIGHT) {
                model.rightArmPose = main;
                model.leftArmPose = off;
            } else {
                model.rightArmPose = off;
                model.leftArmPose = main;
            }
            super.render(body, entityYaw, partialTick, poseStack, buffer, packedLight);
        }

        /** The same choices a player's renderer makes, minus the ones only players can do (spyglass, horn...). */
        private static HumanoidModel.ArmPose armPose(PlayerBody body, InteractionHand hand) {
            ItemStack stack = body.getItemInHand(hand);
            if (stack.isEmpty()) return HumanoidModel.ArmPose.EMPTY;
            if (body.isUsingItem() && body.getUsedItemHand() == hand) {
                UseAnim anim = stack.getUseAnimation();
                if (anim == UseAnim.BOW) return HumanoidModel.ArmPose.BOW_AND_ARROW;
                if (anim == UseAnim.CROSSBOW) return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                if (anim == UseAnim.BLOCK) return HumanoidModel.ArmPose.BLOCK;
            }
            if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) {
                return HumanoidModel.ArmPose.CROSSBOW_HOLD;
            }
            return HumanoidModel.ArmPose.ITEM;
        }
    }
}
