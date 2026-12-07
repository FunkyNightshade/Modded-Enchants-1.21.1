package net.funky_nightshade.funkysenchants.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.funky_nightshade.funkysenchants.ModGlints;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coloured glints for legendary and curse mods, see {@link ModGlints}. */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    private static final String RENDER = "render(Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V";

    // The glint helpers are static and aren't told the item, so remember which one is being drawn
    @Inject(method = RENDER, at = @At("HEAD"))
    private void funkysenchants$startItem(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose,
                                          MultiBufferSource buffers, int light, int overlay, BakedModel model,
                                          CallbackInfo ci) {
        ModGlints.setRendering(stack);
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void funkysenchants$endItem(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose,
                                        MultiBufferSource buffers, int light, int overlay, BakedModel model,
                                        CallbackInfo ci) {
        ModGlints.setRendering(ItemStack.EMPTY);
    }

    @Redirect(method = "getFoilBuffer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderType;glint()Lnet/minecraft/client/renderer/RenderType;"))
    private static RenderType funkysenchants$foilGlint() {
        return ModGlints.glintFor(RenderType.glint(), false);
    }

    @Redirect(method = "getFoilBuffer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderType;glintTranslucent()Lnet/minecraft/client/renderer/RenderType;"))
    private static RenderType funkysenchants$foilGlintTranslucent() {
        return ModGlints.glintFor(RenderType.glintTranslucent(), true);
    }

    @Redirect(method = "getFoilBufferDirect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderType;glint()Lnet/minecraft/client/renderer/RenderType;"))
    private static RenderType funkysenchants$directGlint() {
        return ModGlints.glintFor(RenderType.glint(), false);
    }
}
