package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The creative tabs are built once and kept until the world, feature flags or op status change, so flipping mods as
 * books mid-game would leave them showing the old items. When the setting changes, the cached build is dropped and the
 * tabs (and creative search) are rebuilt the next time the creative inventory opens.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class ModBooksClient {
    private static Boolean lastEnabled;

    private ModBooksClient() {}

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null || !FunkysConfig.loaded()) {
            lastEnabled = null;
            return;
        }
        boolean enabled = ModBooks.enabled();
        if (lastEnabled != null && lastEnabled != enabled) forgetCreativeTabs();
        lastEnabled = enabled;
    }

    private static void forgetCreativeTabs() {
        try {
            java.lang.reflect.Field cached = CreativeModeTabs.class.getDeclaredField("CACHED_PARAMETERS");
            cached.setAccessible(true);
            cached.set(null, null);
        } catch (ReflectiveOperationException e) {
            FunkysEnchants.LOGGER.warn("Couldn't refresh the creative tabs after mods as books changed", e);
        }
    }
}
