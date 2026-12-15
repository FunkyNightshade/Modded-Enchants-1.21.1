package net.funky_nightshade.funkysenchants.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.ItemAbilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla mobs never raise a shield, so their models have no pose for it: a mob blocking with one (a conscript) holds
 * the arm up as a player's blocking arm is posed. Done after the model is posed and just before it's drawn, so the
 * held item and armor layers follow the arm.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, M extends EntityModel<T>> {
    @Shadow
    protected M model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void funkysenchants$raiseShield(T entity, float yaw, float partialTick, PoseStack pose,
                                           MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!(entity instanceof Mob mob) || !(model instanceof HumanoidModel<?> humanoid)) return;
        if (!mob.isUsingItem() || !mob.getUseItem().canPerformAction(ItemAbilities.SHIELD_BLOCK)) return;
        HumanoidArm side = mob.getUsedItemHand() == InteractionHand.MAIN_HAND ? mob.getMainArm() : mob.getMainArm().getOpposite();
        ModelPart arm = side == HumanoidArm.RIGHT ? humanoid.rightArm : humanoid.leftArm;
        arm.xRot = -0.9424779F;
        arm.yRot = side == HumanoidArm.RIGHT ? -0.5235988F : 0.5235988F;
        arm.zRot = 0.0F;
    }
}