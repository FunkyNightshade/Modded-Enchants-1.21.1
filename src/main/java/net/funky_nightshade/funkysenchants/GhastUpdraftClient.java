package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The Ghast essence's updraft: hold jump in the air (after a jump, or pressed mid-air) and a gentle updraft carries
 * the player up, at most 5 blocks above where they left the ground. It only starts with a full bar. The charge drains continuously while the
 * updraft runs, and a full bar lasts just long enough to rise 5 blocks. Letting go of jump or running dry ends it,
 * and it can't start again until the player lands. The bar recharges from empty to full in 15 seconds whenever the
 * updraft isn't running.
 * <p>
 * The client moves its own player, so the updraft and its bar live entirely on the client.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class GhastUpdraftClient {
    /** Blocks of rise in a full bar. */
    static final float MAX_CHARGE = 5.0F;
    private static final float RECHARGE_PER_TICK = MAX_CHARGE / (15 * 20);
    /** Upward speed of the updraft in blocks per tick, a slow, steady rise. */
    private static final double UPDRAFT_SPEED = 0.15;
    /** How long jump has to be held in the air before the updraft starts: 0.3 seconds, longer than a quick tap. */
    private static final int HOLD_TICKS = 6;

    private static final ResourceLocation BACKGROUND_SPRITE =
            ResourceLocation.withDefaultNamespace("hud/experience_bar_background");
    private static final int WIDTH = 182;
    private static final int HEIGHT = 5;
    private static final int BLUE = 0xFF2F6BFF;
    private static final int WHITE = 0xFFF2F8FF;

    private static float charge = MAX_CHARGE;
    /** Whether an updraft already ran since the player last touched the ground. */
    private static boolean used;
    /** Ticks jump has been held in the air without letting go. */
    private static int heldTicks;
    private static boolean active;
    private static double takeoffY;

    private GhastUpdraftClient() {}

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        charge = MAX_CHARGE;
        used = false;
        active = false;
    }

    /** Runs before the player moves this tick, so the velocity set here is used straight away. */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        if (!MobEssence.is(player, MobEssence.GHAST) || player.isCreative() || player.isSpectator()) {
            charge = MAX_CHARGE;
            used = false;
            active = false;
            return;
        }

        boolean jumpHeld = player.input.jumping;
        if (player.onGround()) {
            // Landing makes the updraft available again
            used = false;
            active = false;
            heldTicks = 0;
            takeoffY = player.getY();
        } else if (!jumpHeld || cantUpdraft(player)) {
            // Letting go ends the updraft, and it needs the ground again before it can come back
            if (active) used = true;
            active = false;
            heldTicks = 0;
        } else {
            Vec3 motion = player.getDeltaMovement();
            heldTicks++;
            // Starts once jump has been held in the air for a moment, so tapping it to jump-run doesn't set it
            // off: after a jump once it has slowed to the updraft's speed, or shortly after a press mid-air.
            // Only a full bar can start one.
            if (!active && !used && charge >= MAX_CHARGE && heldTicks >= HOLD_TICKS
                    && motion.y <= UPDRAFT_SPEED) {
                active = true;
                // Height already gained above the takeoff point is paid for too, so the cap stays 5 blocks above it
                charge = Math.max(0.0F, charge - (float) Math.max(0.0, player.getY() - takeoffY));
            }
            if (active) tickUpdraft(player, motion);
        }

        if (!active) charge = Math.min(MAX_CHARGE, charge + RECHARGE_PER_TICK);
    }

    private static void tickUpdraft(LocalPlayer player, Vec3 motion) {
        double y = player.getY();
        // Drains at a fixed rate whether or not the player actually rises, so bumping a ceiling or anything else
        // that holds them in place can't stretch it out. A full bar lasts exactly long enough to rise 5 blocks.
        charge = Math.max(0.0F, charge - (float) UPDRAFT_SPEED);
        if (charge <= 0.0F) {
            used = true;
            active = false;
            return;
        }
        // Never rise past what's left in the bar
        player.setDeltaMovement(motion.x, Math.min(UPDRAFT_SPEED, charge), motion.z);
        player.resetFallDistance();
        if (player.tickCount % 2 == 0) {
            player.level().addParticle(ParticleTypes.CLOUD,
                    player.getX() + (player.getRandom().nextDouble() - 0.5) * 0.6, y - 0.1,
                    player.getZ() + (player.getRandom().nextDouble() - 0.5) * 0.6,
                    0.0, -0.05, 0.0);
        }
    }

    /** Situations where an updraft would fight other movement, or make no sense. */
    private static boolean cantUpdraft(LocalPlayer player) {
        return player.getAbilities().flying || player.isFallFlying() || player.isPassenger()
                || player.isInWater() || player.isInLava() || player.onClimbable()
                || player.hasEffect(MobEffects.LEVITATION);
    }

    // ---------------------------------------------------------------- bar

    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        // Same conditions as the Strider's heat bar: only while it isn't full, and a horse's jump meter wins the spot
        if (charge >= MAX_CHARGE || player == null || minecraft.gameMode == null
                || !minecraft.gameMode.hasExperience() || player.jumpableVehicle() != null
                || !MobEssence.is(player, MobEssence.GHAST)) return;

        event.setCanceled(true);
        if (bar) render(event.getGuiGraphics());
    }

    private static void render(GuiGraphics graphics) {
        int x = graphics.guiWidth() / 2 - 91;
        int y = graphics.guiHeight() - 32 + 3;
        int filled = Math.round(Mth.clamp(charge / MAX_CHARGE, 0.0F, 1.0F) * WIDTH);

        RenderSystem.enableBlend();
        graphics.blitSprite(BACKGROUND_SPRITE, x, y, WIDTH, HEIGHT);
        RenderSystem.disableBlend();
        if (filled <= 2) return;

        // Blue at the left fading to white at the right, inset a pixel like the vanilla progress sprite, with a lit
        // top edge and a shaded bottom edge
        for (int column = 1; column < filled - 1; column++) {
            int color = FastColor.ARGB32.lerp((float) column / (WIDTH - 1), BLUE, WHITE);
            int left = x + column;
            graphics.fill(left, y + 1, left + 1, y + HEIGHT - 1, color);
            graphics.fill(left, y + 1, left + 1, y + 2, StriderHeatClient.lighten(color, 0.35F));
            graphics.fill(left, y + HEIGHT - 2, left + 1, y + HEIGHT - 1, StriderHeatClient.darken(color, 0.3F));
        }
    }
}
