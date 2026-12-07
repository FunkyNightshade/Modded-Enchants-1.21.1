package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Draconic Overguard's aura: while a player's chestplate holds dragon hearts, a purple version of a charged creeper's crackling swirl
 * plays over them, in the world and in the inventory's preview (in first person, like the rest of your body, it isn't
 * drawn).
 */
public final class DraconicAuraClient {
    /** The charged creeper's swirl, tinted the effect's purple. */
    private static final ResourceLocation SWIRL =
            ResourceLocation.withDefaultNamespace("textures/entity/creeper/creeper_armor.png");
    private static final int COLOR = 0xFFB13CF0;
    /**
     * Its shape: the player's body, puffed out a little past worn armor (whose outer layer is 1 pixel out), so the
     * swirl plays over armor rather than inside it.
     */
    private static final ModelLayerLocation AURA_LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "draconic_aura"), "main");
    private static final float AURA_INFLATE = 1.5F;
    /** How fast the swirl scrolls, against a charged creeper's. */
    private static final float SWIRL_SPEED = 1.0F / 3.0F;

    private DraconicAuraClient() {}

    /** Whether the player's chestplate holds any dragon hearts (worn armor is seen by everyone, hearts and all). */
    private static boolean hasAura(AbstractClientPlayer player) {
        return DraconicOverguardEffect.stored(DraconicOverguardEffect.chestplate(player)) > 0.0F;
    }

    @EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
    public static final class Layers {
        private Layers() {}

        @SubscribeEvent
        public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
            event.registerLayerDefinition(AURA_LAYER, () -> LayerDefinition.create(
                    HumanoidModel.createMesh(new CubeDeformation(AURA_INFLATE), 0.0F), 64, 32));
        }

        @SubscribeEvent
        public static void addLayers(EntityRenderersEvent.AddLayers event) {
            for (PlayerSkin.Model skin : event.getSkins()) {
                if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                    renderer.addLayer(new AuraLayer(renderer, new HumanoidModel<>(
                            event.getContext().bakeLayer(AURA_LAYER))));
                }
            }
        }
    }

    private static final class AuraLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private final HumanoidModel<AbstractClientPlayer> model;

        AuraLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                  HumanoidModel<AbstractClientPlayer> model) {
            super(parent);
            this.model = model;
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                           float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                           float netHeadYaw, float headPitch) {
            if (!hasAura(player)) return;
            // A third as fast as a charged creeper's
            float time = (player.tickCount + partialTick) * SWIRL_SPEED;
            // Posed as the player is, as a charged creeper's swirl follows it
            getParentModel().copyPropertiesTo(model);
            model.setAllVisible(true);
            model.hat.visible = false;
            VertexConsumer consumer = buffer.getBuffer(RenderType.energySwirl(SWIRL, time * 0.01F % 1.0F,
                    time * 0.01F % 1.0F));
            model.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, COLOR);
        }
    }
}
