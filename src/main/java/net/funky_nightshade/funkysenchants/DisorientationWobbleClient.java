package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Drives the screen wobble directly, since vanilla only ramps it up slowly from zero.
 * The nausea effect has to stay active during the taper: without it, the game draws
 * the nether portal overlay and spins faster for the same intensity.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class DisorientationWobbleClient {
    private static int totalTicks;
    private static int remainingTicks;

    private DisorientationWobbleClient() {}

    static void start(int ticks) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || ticks <= 0) return;
        totalTicks = ticks;
        remainingTicks = ticks;
        player.oSpinningEffectIntensity = 1.0F;
        player.spinningEffectIntensity = 1.0F;
    }

    // Player ticks stop while the game is paused, so the taper pauses with it.
    // This runs after vanilla's update for the tick, so these values are what gets rendered.
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (remainingTicks <= 0 || !(event.getEntity() instanceof LocalPlayer player)) return;

        // Effect gone (milk, death, leaving the world): stop rather than show the portal overlay
        if (!player.hasEffect(MobEffects.CONFUSION)) {
            remainingTicks = 0;
            player.oSpinningEffectIntensity = 0.0F;
            player.spinningEffectIntensity = 0.0F;
            return;
        }

        player.oSpinningEffectIntensity = (float) remainingTicks / totalTicks;
        remainingTicks--;
        player.spinningEffectIntensity = (float) remainingTicks / totalTicks;
    }
}
