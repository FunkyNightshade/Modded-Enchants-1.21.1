package net.funky_nightshade.moddedenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Shows Destructive Sneak recharging in place of the experience bar, drawn the same way as the essence recharge bars
 * but in creeper green. The server sends the cooldown when the wearer explodes and the client counts it down.
 */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class DestructiveSneakBarClient {
    private static final int DARK_GREEN = 0xFF0B5E0B;
    private static final int LIGHT_GREEN = 0xFF5FE35F;

    private static int remaining;
    private static int total;

    private DestructiveSneakBarClient() {}

    static void start(int newRemaining, int newTotal) {
        remaining = newRemaining;
        total = Math.max(1, newTotal);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        remaining = 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        // Paused singleplayer stops the server's cooldown too
        if (remaining > 0 && !Minecraft.getInstance().isPaused()) remaining--;
    }

    // Low priority: an essence or Strider/Ghast bar already in this spot keeps it, since a cancelled event
    // never reaches this listener
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (remaining <= 0 || player == null || minecraft.gameMode == null || !minecraft.gameMode.hasExperience()
                || player.jumpableVehicle() != null) return;
        // Keeps counting down in the background, but only shows while the chestplate is worn
        if (DestructiveSneakEffect.getModLevel(player.getItemBySlot(EquipmentSlot.CHEST)) <= 0) return;

        event.setCanceled(true);
        if (bar) EnderTeleportBarClient.render(event.getGuiGraphics(), remaining, total, DARK_GREEN, LIGHT_GREEN);
    }
}
