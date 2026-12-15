package net.funky_nightshade.funkysenchants.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.funky_nightshade.funkysenchants.Containment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Containment box shows a heavy core sitting in its middle while its lid is up. */
@Mixin(ShulkerBoxRenderer.class)
public abstract class ShulkerBoxRendererMixin {
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/ShulkerBoxBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("TAIL"))
    private void funkysenchants$heavyCore(ShulkerBoxBlockEntity box, float partialTick, PoseStack poses,
                                          MultiBufferSource buffers, int light, int overlay, CallbackInfo callback) {
        // Closed, the box hides it anyway
        if (box.getProgress(partialTick) <= 0.0F || box.getLevel() == null || !Containment.has(box)) return;
        poses.pushPose();
        // The heavy core is half a block tall, sitting on its block's floor: raised a quarter to sit in the middle
        poses.translate(0.0, 0.25, 0.0);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(Blocks.HEAVY_CORE.defaultBlockState(), poses,
                buffers, light, overlay);
        poses.popPose();
    }
}