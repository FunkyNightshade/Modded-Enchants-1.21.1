package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.mixin.client.WolfModelAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.WolfModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws the item a Loyal Retriever wolf is fetching in its mouth. It's only drawn: the stack stays out of the wolf's
 * equipment, so it never changes the wolf's attributes or attacks.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RetrievedItemClient {
    // Weak so wolves that unload or die don't linger
    private static final Map<Entity, ItemStack> CARRIED = new WeakHashMap<>();

    private RetrievedItemClient() {}

    static void update(int wolfId, ItemStack stack) {
        var level = Minecraft.getInstance().level;
        Entity entity = level == null ? null : level.getEntity(wolfId);
        if (!(entity instanceof Wolf)) return;
        if (stack.isEmpty()) CARRIED.remove(entity);
        else CARRIED.put(entity, stack);
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        if (event.getRenderer(EntityType.WOLF) instanceof LivingEntityRenderer<?, ?> renderer) {
            @SuppressWarnings("unchecked")
            var wolfRenderer = (LivingEntityRenderer<Wolf, WolfModel<Wolf>>) renderer;
            wolfRenderer.addLayer(new HeldItemLayer(wolfRenderer, event.getContext().getItemInHandRenderer()));
        }
    }

    private static final class HeldItemLayer extends RenderLayer<Wolf, WolfModel<Wolf>> {
        private final ItemInHandRenderer itemRenderer;

        private HeldItemLayer(RenderLayerParent<Wolf, WolfModel<Wolf>> parent, ItemInHandRenderer itemRenderer) {
            super(parent);
            this.itemRenderer = itemRenderer;
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, Wolf wolf,
                           float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                           float netHeadYaw, float headPitch) {
            ItemStack stack = CARRIED.get(wolf);
            if (stack == null || stack.isEmpty()) return;
            WolfModelAccessor model = (WolfModelAccessor) getParentModel();

            poseStack.pushPose();
            // Same offset the model gives a puppy's head
            if (wolf.isBaby()) poseStack.translate(0.0F, 5.0F / 16.0F, 2.0F / 16.0F);
            // Follows the head through looking around, begging and shaking off water
            model.funkysenchants$getHead().translateAndRotate(poseStack);
            model.funkysenchants$getRealHead().translateAndRotate(poseStack);
            // Under the snout, which spans x -0.5..2.5, y 0..3, z -5..-1 in model pixels
            poseStack.translate(1.0F / 16.0F, 3.0F / 16.0F, -4.0F / 16.0F);
            // Lie flat across the jaw, the way a fox holds things
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
            itemRenderer.renderItem(wolf, stack, ItemDisplayContext.GROUND, false, poseStack, buffer, packedLight);
            poseStack.popPose();
        }
    }
}
