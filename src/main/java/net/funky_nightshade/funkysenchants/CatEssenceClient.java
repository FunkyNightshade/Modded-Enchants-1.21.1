package net.funky_nightshade.funkysenchants;

import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Brings back view and held-item bobbing for Cat essence players. The essence makes them count as discrete (sneaking)
 * all the time, and vanilla gives a discrete player on the ground no movement emission at all, which also stops
 * {@code walkDist}, the value the bobbing follows. Adding the walked distance back here, on the client only, restores
 * the bobbing while leaving the silent footsteps and the lack of sculk vibrations exactly as they were.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class CatEssenceClient {
    /** Anything further than this in one tick is a teleport, not a step. */
    private static final double MAX_STEP = 2.0;

    private CatEssenceClient() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        // Only the case where vanilla skipped walkDist because of the essence: on the ground, not flying, not riding,
        // and not really sneaking (real sneaking has no bobbing in vanilla either)
        if (!player.onGround() || player.getAbilities().flying || player.isPassenger() || player.isShiftKeyDown()
                || !MobEssence.is(player, MobEssence.CAT)) return;
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        double distance = Math.sqrt(dx * dx + dz * dz);
        // Same rate Entity.move uses
        if (distance < MAX_STEP) player.walkDist += (float) distance * 0.6F;
    }
}
