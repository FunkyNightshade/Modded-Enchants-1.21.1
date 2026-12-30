package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Shows Spectral Stride's stamina in place of the experience bar, drawn the same way as the other bars, from soul
 * fire at the left to diamond at the right. It shows while the bar isn't full: draining while standing on the
 * supports, then recharging. The server sends the stamina as it changes.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class SpectralStrideBarClient {
    private static final int SOUL_FIRE = 0xFF0B7C8C;
    private static final int DIAMOND = 0xFF9DF7EC;
    /** Resolution the stamina is drawn at. */
    private static final int STEPS = 1000;

    private static float stamina = 1.0F;

    private SpectralStrideBarClient() {}

    static void update(float newStamina) {
        stamina = newStamina;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        stamina = 1.0F;
    }

    // Low priority: an essence or Strider/Ghast bar already in this spot keeps it, since a cancelled event
    // never reaches this listener
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (stamina >= 1.0F || player == null || minecraft.gameMode == null || !minecraft.gameMode.hasExperience()
                || player.jumpableVehicle() != null) return;
        // Only while the boots are worn
        if (!SpectralStrideEffect.hasSpectralStride(player.getItemBySlot(EquipmentSlot.FEET))) return;

        event.setCanceled(true);
        if (bar) {
            int remaining = Math.round((1.0F - stamina) * STEPS);
            EnderTeleportBarClient.render(event.getGuiGraphics(), remaining, STEPS, SOUL_FIRE, DIAMOND);
        }
    }
}
