package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.gui.ModScreen;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchScreen;
import net.funky_nightshade.moddedenchants.gui.UpgradeBenchScreen;
import net.funky_nightshade.moddedenchants.gui.RerollTableScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = ModdedEnchants.MODID, dist = Dist.CLIENT)
// You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public class ModdedEnchantsClient {
    public ModdedEnchantsClient(ModContainer container) {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
    @EventBusSubscriber(modid = ModdedEnchants.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public class ClientEvents {
        @SubscribeEvent
        public static void registerScreens(RegisterMenuScreensEvent event) {
            event.register(ModdedEnchants.MOD_MENU.get(), ModScreen::new);
            event.register(ModdedEnchants.MODDING_BENCH_MENU.get(), ModdingBenchScreen::new);
            event.register(ModdedEnchants.UPGRADE_BENCH_MENU.get(), UpgradeBenchScreen::new);
            event.register(ModdedEnchants.REROLL_TABLE_MENU.get(), RerollTableScreen::new);
        }

        @SubscribeEvent
        public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
            // Layer 0 is the potion's liquid, layer 1 is the bottle
            event.register((stack, layer) -> layer == 0 ? FastColor.ARGB32.opaque(ModdedEnchants.CURSING_POTION_COLOR) : -1,
                    ModdedEnchants.CURSING_POTION_ITEM.get(), ModdedEnchants.CURSING_SPLASH_POTION_ITEM.get());
        }

        @SubscribeEvent
        public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModdedEnchants.THROWN_CURSING_POTION.get(), ThrownItemRenderer::new);
        }
    }
    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Some client setup code
        ModdedEnchants.LOGGER.info("HELLO FROM CLIENT SETUP");
        ModdedEnchants.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
    }
}
