package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.CageDye;
import net.funky_nightshade.funkysenchants.block.LargeHitbox;
import net.minecraft.world.level.block.state.BlockState;
import net.funky_nightshade.funkysenchants.block.ModdingBenchBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.funky_nightshade.funkysenchants.gui.ModScreen;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.event.entity.player.PlayerHeartTypeEvent;
import net.neoforged.neoforge.network.PacketDistributor;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = FunkysEnchants.MODID, dist = Dist.CLIENT)
// You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public class FunkysEnchantsClient {
    public FunkysEnchantsClient(ModContainer container) {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
    @EventBusSubscriber(modid = FunkysEnchants.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public class ClientEvents {
        @SubscribeEvent
        public static void registerScreens(RegisterMenuScreensEvent event) {
            event.register(FunkysEnchants.MOD_MENU.get(), ModScreen::new);
            event.register(FunkysEnchants.MODDING_BENCH_MENU.get(), ModdingBenchScreen::new);
            event.register(FunkysEnchants.RELIC_MENU.get(), net.funky_nightshade.funkysenchants.gui.RelicScreen::new);
            for (var menu : FunkysEnchants.CAPACITY_SHULKER_MENUS) {
                event.register(menu.get(), net.funky_nightshade.funkysenchants.gui.CapacityShulkerScreen::new);
            }
        }

        @SubscribeEvent
        public static void registerParticles(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(FunkysEnchants.ATTRACTION_MOTE.get(), AttractionMoteParticle.Provider::new);
        event.registerSpriteSet(FunkysEnchants.ATTRACTION_SEAL_MOTE.get(), AttractionMoteParticle.Provider::sealing);
        }

        @SubscribeEvent
        public static void registerItemProperties(FMLClientSetupEvent event) {
            // Picks the mod item's texture by rarity; see the overrides in models/item/enchant_mod.json
            event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                    FunkysEnchants.ENCHANT_MOD_ITEM.get(),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "rarity"),
                    (stack, level, entity, seed) -> {
                        var world = level != null ? level : Minecraft.getInstance().level;
                        return ModRarity.of(stack, world != null ? world.registryAccess() : null).modelValue();
                    }));
            // A dyed bench item shows the neutral, tinted model; see the override in models/item/modding_bench_block.json
            event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                    FunkysEnchants.MODDING_BENCH_ITEM.get(),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "dyed"),
                    (stack, level, entity, seed) -> benchDye(stack) != null ? 1.0F : 0.0F));
            // A tainted mod shows its unveiled texture once its traits are generated; see models/item/tainted_mod.json
            event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                    FunkysEnchants.TAINTED_MOD_ITEM.get(),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "unveiled"),
                    (stack, level, entity, seed) -> stack.has(FunkysEnchants.TAINTED_MOD.get()) ? 1.0F : 0.0F));
            // A cage held up to catch a remnant turns its cushion to face it; see models/item/transmuter_cage.json
            event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                    FunkysEnchants.TRANSMUTER_CAGE_ITEM.get(),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "held_up"),
                    (stack, level, entity, seed) ->
                            net.funky_nightshade.funkysenchants.item.TransmuterCageItem.isHeldUp(entity, stack) ? 1.0F : 0.0F));
        }

        /** The dye on a modding bench item, carried in its block state component when a dyed bench is broken. */
        @org.jetbrains.annotations.Nullable
        private static net.minecraft.world.item.DyeColor benchDye(net.minecraft.world.item.ItemStack stack) {
            var states = stack.get(net.minecraft.core.component.DataComponents.BLOCK_STATE);
            if (states == null) return null;
            ModdingBenchBlock.Color color = states.get(ModdingBenchBlock.COLOR);
            return color != null ? color.dye() : null;
        }

        @SubscribeEvent
        public static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
            // Tint 0 is the bench's cloth; undyed benches use the original red model, which isn't tinted
            event.register((state, level, pos, tint) -> {
                var dye = state.getValue(ModdingBenchBlock.COLOR).dye();
                return dye != null ? FastColor.ARGB32.opaque(dye.getTextureDiffuseColor()) : -1;
            }, FunkysEnchants.MODDING_BENCH_BLOCK.get());
            // Tint 0 is the cage's wool cushion
            event.register((state, level, pos, tint) -> CageDye.tint(state.getValue(CageDye.COLOR)),
                    FunkysEnchants.TRANSMUTER_CAGE_BLOCK.get(), FunkysEnchants.TAINTED_TRANSMUTER_BLOCK.get());
        }

        /** A status effect drawn as an item, in the inventory panel and on the HUD, instead of its texture. */
        private static net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions itemIcon(
                net.minecraft.world.item.ItemStack icon) {
            return new net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions() {
                @Override
                public boolean renderInventoryIcon(net.minecraft.world.effect.MobEffectInstance instance,
                                                   net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen<?> screen,
                                                   net.minecraft.client.gui.GuiGraphics guiGraphics, int x, int y, int blitOffset) {
                    // Where the 18x18 texture would go (y + 7), the 16x16 item centred in it
                    guiGraphics.renderItem(icon, x + 1, y + 8);
                    return true;
                }

                @Override
                public boolean renderGuiIcon(net.minecraft.world.effect.MobEffectInstance instance,
                                             net.minecraft.client.gui.Gui gui, net.minecraft.client.gui.GuiGraphics guiGraphics,
                                             int x, int y, float z, float alpha) {
                    guiGraphics.renderItem(icon, x + 4, y + 4);
                    return true;
                }
            };
        }

        @SubscribeEvent
        public static void registerClientExtensions(RegisterClientExtensionsEvent event) {
            // Stacking mods' status effects show an item as their icon (Lucky Lure keeps its clover texture)
            event.registerMobEffect(itemIcon(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE)),
                    FunkysEnchants.AUGMENTING_PROTECTION_STACKS.get());
            event.registerMobEffect(itemIcon(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE)),
                    FunkysEnchants.BERSERKERS_EDGE_STACKS.get());
            // The transmuter item is drawn with its skull in the cage, rather than as a plain block model
            event.registerItem(new IClientItemExtensions() {
                // Made on first use: this event fires before the game's own renderers exist
                private TransmuterItemRenderer renderer;

                @Override
                public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                    if (renderer == null) renderer = new TransmuterItemRenderer();
                    return renderer;
                }
            }, FunkysEnchants.TAINTED_TRANSMUTER_ITEM.get());
            // A cage held up to catch a remnant is held out in front in first person, rather than tilted like a bow
            event.registerItem(new IClientItemExtensions() {
                @Override
                public boolean applyForgeHandTransform(com.mojang.blaze3d.vertex.PoseStack poseStack,
                                                       net.minecraft.client.player.LocalPlayer player,
                                                       net.minecraft.world.entity.HumanoidArm arm,
                                                       net.minecraft.world.item.ItemStack itemInHand, float partialTick,
                                                       float equipProcess, float swingProcess) {
                    if (!net.funky_nightshade.funkysenchants.item.TransmuterCageItem.isHeldUp(player, itemInHand)) {
                        return false;
                    }
                    int side = arm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
                    // Trembles a little as the remnant fights it
                    float time = player.tickCount + partialTick;
                    poseStack.translate(side * RemnantCapture.HELD_SIDE + net.minecraft.util.Mth.sin(time * 2.3F) * 0.004F,
                            -RemnantCapture.HELD_DOWN + net.minecraft.util.Mth.sin(time * 2.9F) * 0.004F,
                            -RemnantCapture.HELD_FORWARD);
                    return true;
                }
            }, FunkysEnchants.TRANSMUTER_CAGE_ITEM.get());
        }

        @SubscribeEvent
        public static void registerRenderBuffers(net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent event) {
            // The coloured mod glints are drawn alongside the item under them, so each needs its own buffer
            ModGlints.ALL.forEach(event::registerRenderBuffer);
        }

        @SubscribeEvent
        public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
            // Layer 0 is the potion's liquid or the arrow's tip, layer 1 is the bottle or the shaft
            event.register((stack, layer) -> layer == 0 ? FastColor.ARGB32.opaque(FunkysEnchants.CURSING_POTION_COLOR) : -1,
                    FunkysEnchants.CURSING_POTION_ITEM.get(), FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get(),
                    FunkysEnchants.CURSING_ARROW_ITEM.get());
            event.register((stack, tint) -> {
                var dye = benchDye(stack);
                return dye != null ? FastColor.ARGB32.opaque(dye.getTextureDiffuseColor()) : -1;
            }, FunkysEnchants.MODDING_BENCH_ITEM.get());
            event.register((stack, tint) -> CageDye.tint(CageDye.colorOf(stack)), FunkysEnchants.TRANSMUTER_CAGE_ITEM.get());
        }

        @SubscribeEvent
        public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(FunkysEnchants.THROWN_CURSING_POTION.get(), ThrownItemRenderer::new);
            event.registerEntityRenderer(FunkysEnchants.REMNANT.get(), RemnantRenderer::new);
            event.registerEntityRenderer(FunkysEnchants.PLAYER_BODY.get(), PlayerBodyRenderer::new);
            event.registerEntityRenderer(FunkysEnchants.CURSING_ARROW.get(), CursingArrowRenderer::new);
            event.registerEntityRenderer(FunkysEnchants.CURSED_DRAGON_FIREBALL.get(), CursedDragonFireballRenderer::new);
            // Drawn entirely with particles, which SpectralSlash spawns itself
            event.registerEntityRenderer(FunkysEnchants.SPECTRAL_SLASH.get(), NoopRenderer::new);
            event.registerBlockEntityRenderer(FunkysEnchants.MOD_INFUSER_BE.get(), ModInfuserRenderer::new);
            event.registerBlockEntityRenderer(FunkysEnchants.TAINTED_TRANSMUTER_BE.get(), RemnantHeadRenderer::new);
        }
    }

    // Hits on entities are left to the server's own attack event, which sees the charge before the hit spends it
    @SubscribeEvent
    static void onAttackKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!event.isAttack() || minecraft.hitResult == null || minecraft.hitResult.getType() == HitResult.Type.ENTITY
                || !SpectralSlashEffect.canFire(minecraft.player)) return;

        PacketDistributor.sendToServer(new SpectralSlashSwingPayload());
        // Mining fires this event every tick without resetting the charge, so it has to be spent here
        minecraft.player.resetAttackStrengthTicker();
    }

    // Blocks aimed at with a larger, invisible box still outline just themselves, drawn the way vanilla draws block
    // outlines (see LevelRenderer#renderHitOutline)
    @SubscribeEvent
    static void onRenderHighlight(RenderHighlightEvent.Block event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        BlockPos pos = event.getTarget().getBlockPos();
        BlockState state = minecraft.level.getBlockState(pos);
        if (!(state.getBlock() instanceof LargeHitbox block)) return;
        event.setCanceled(true);
        Vec3 camera = event.getCamera().getPosition();
        double x = pos.getX() - camera.x;
        double y = pos.getY() - camera.y;
        double z = pos.getZ() - camera.z;
        VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        PoseStack.Pose pose = event.getPoseStack().last();
        block.outlineShape(state).forAllEdges((minX, minY, minZ, maxX, maxY, maxZ) -> {
            float dx = (float) (maxX - minX);
            float dy = (float) (maxY - minY);
            float dz = (float) (maxZ - minZ);
            float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= length;
            dy /= length;
            dz /= length;
            lines.addVertex(pose, (float) (minX + x), (float) (minY + y), (float) (minZ + z))
                    .setColor(0.0F, 0.0F, 0.0F, 0.4F).setNormal(pose, dx, dy, dz);
            lines.addVertex(pose, (float) (maxX + x), (float) (maxY + y), (float) (maxZ + z))
                    .setColor(0.0F, 0.0F, 0.0F, 0.4F).setNormal(pose, dx, dy, dz);
        });
    }

    // Lives here because the event's heart type is a client-only class
    @SubscribeEvent
    static void onPlayerHeartType(PlayerHeartTypeEvent event) {
        if (DeteriorationEffect.isDeteriorating(event.getEntity())) {
            event.setType(Gui.HeartType.WITHERED);
        } else if (event.getEntity().hasEffect(FunkysEnchants.SEPSIS)) {
            // Vanilla's green poisoned hearts (the misspelling is Mojang's)
            event.setType(Gui.HeartType.POISIONED);
        }
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Some client setup code
        FunkysEnchants.LOGGER.info("HELLO FROM CLIENT SETUP");
        FunkysEnchants.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
    }
}
