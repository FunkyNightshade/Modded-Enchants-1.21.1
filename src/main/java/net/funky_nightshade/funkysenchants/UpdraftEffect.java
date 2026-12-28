package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Updraft (elytra): a double jump, with a breeze charge in either hand, spends the charge to blast the player
 * straight up about 20 blocks, a breeze charge's burst where they took off and a trail of gusts behind them all the
 * way up. The client spots the double jump and moves the player (see UpdraftClient); the server checks it, takes the
 * charge and shows it to everyone.
 */
public final class UpdraftEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "updraft"));
    /** The upward speed, in blocks a tick, that carries a player about 20 blocks up against gravity and drag. */
    public static final double LAUNCH_SPEED = 2.0;
    /** How long the climb lasts at that speed: the gust trail runs this long. */
    static final int CLIMB_TICKS = 21;
    /** The least time between two launches, so a held or repeated jump can't chain them. */
    static final int COOLDOWN_TICKS = 20;

    /** When (the player's tick count) each player last launched. */
    private static final Map<Player, Integer> LAST_LAUNCH = new WeakHashMap<>();
    /** How high the launch carries a player, in blocks (what {@link #LAUNCH_SPEED} works out to). */
    static final double LAUNCH_HEIGHT = 20.0;
    /** The trail stops this far short of the top of the climb. */
    static final double TRAIL_SHORT_OF_TOP = 3.0;

    /** Ticks of gust trail each launching player has left. */
    private static final Map<Player, Integer> TRAIL = new WeakHashMap<>();
    /** The height each launching player took off from. */
    private static final Map<Player, Double> TAKEOFF_Y = new WeakHashMap<>();

    UpdraftEffect() {}

    /** Whether the player wears an elytra with Updraft. */
    public static boolean hasUpdraft(Player player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return ModdedGear.isElytra(chest) && ModdedGear.netLevel(chest, KEY) > 0;
    }

    /** The hand holding a breeze charge (the main hand first), or null with none in either. */
    static InteractionHand chargeHand(Player player) {
        if (player.getMainHandItem().is(Items.WIND_CHARGE)) return InteractionHand.MAIN_HAND;
        if (player.getOffhandItem().is(Items.WIND_CHARGE)) return InteractionHand.OFF_HAND;
        return null;
    }

    /** Whether the player can launch now: Updraft worn, a breeze charge to hand, and not just launched. */
    public static boolean canLaunch(Player player) {
        if (!hasUpdraft(player) || chargeHand(player) == null || player.isInWater()) return false;
        Integer last = LAST_LAUNCH.get(player);
        // A new player entity starts its count over
        return last == null || player.tickCount - last >= COOLDOWN_TICKS || player.tickCount < last;
    }

    /** The client says its player double jumped into a launch: checked again here, then paid for and shown. */
    private static void launched(ServerPlayer player) {
        if (!canLaunch(player)) return;
        LAST_LAUNCH.put(player, player.tickCount);
        InteractionHand hand = chargeHand(player);
        if (!player.hasInfiniteMaterials()) player.getItemInHand(hand).shrink(1);
        // Straight up, not gliding (vanilla opens the wings on that second jump)
        player.stopFallFlying();
        player.fallDistance = 0.0F;
        // A breeze charge's burst where they took off
        player.serverLevel().sendParticles(ParticleTypes.GUST_EMITTER_SMALL, player.getX(), player.getY(), player.getZ(),
                1, 0.0, 0.0, 0.0, 0.0);
        // And air blown out flat along the ground from under their feet, as from a Suction box sealing
        ShulkerBoxBehaviour.puffRing(player.serverLevel(), player.position().add(0, 0.1, 0),
                new net.minecraft.world.phys.Vec3(1, 0, 0), new net.minecraft.world.phys.Vec3(0, 0, 1), 0.3, 0.9);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP,
                SoundSource.PLAYERS, 1.0F, 1.0F);
        TRAIL.put(player, CLIMB_TICKS);
        TAKEOFF_Y.put(player, player.getY());
    }

    /** Gusts trail the player all the way up. */
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Integer left = TRAIL.get(player);
        if (left == null) return;
        // Ends with the climb, or a little before its top
        Double takeoff = TAKEOFF_Y.get(player);
        if (left <= 0 || takeoff != null && player.getY() - takeoff >= LAUNCH_HEIGHT - TRAIL_SHORT_OF_TOP) {
            TRAIL.remove(player);
            TAKEOFF_Y.remove(player);
            return;
        }
        TRAIL.put(player, left - 1);
        player.serverLevel().sendParticles(ParticleTypes.SMALL_GUST, player.getX(), player.getY(), player.getZ(),
                2, 0.25, 0.1, 0.25, 0.0);
        // Air drawn into the wake, as into a Suction box: white motes flying in to where they just passed
        ShulkerBoxBehaviour.motes(player.serverLevel(), player.position().add(0, player.getBbHeight() / 2, 0));
    }

    // ---------------------------------------------------------------- network

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(UpdraftPayload.TYPE, UpdraftPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) launched(player);
                });
    }

    /** The client telling the server its player launched. */
    public record UpdraftPayload() implements CustomPacketPayload {
        public static final Type<UpdraftPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "updraft"));
        public static final StreamCodec<ByteBuf, UpdraftPayload> STREAM_CODEC = StreamCodec.unit(new UpdraftPayload());

        @Override
        public Type<UpdraftPayload> type() {
            return TYPE;
        }
    }
}