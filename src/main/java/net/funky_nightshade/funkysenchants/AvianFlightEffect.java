package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Avian Flight (elytra): pressing jump while gliding flaps the wings, a push forward like a firework's on the power
 * stroke, after which the wings need 3 seconds before they can flap again. The second press of a double jump opens
 * the wings and flaps at once. Each flap comes with a high-pitched dragon flap that everyone nearby hears and wings
 * that beat for everyone who sees it. Fireworks can't be used to boost while it's worn.
 * <p>
 * The client pushes the player (a player's movement is theirs to move) and tells the server, which checks the flap
 * was allowed, plays the sound, sends the wing beat out and clears the fall so far.
 */
public final class AvianFlightEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "avian_flight"));
    /** Ticks from a flap to its power stroke (the wings starting to swing front to back), for the sound. */
    public static final int STROKE_TICKS = 5;
    /** Durability each flap's boost takes from the elytra (config). */
    private static int flapDurability() {
        return FunkysConfig.TUNING_AVIAN_FLIGHT_FLAP_DURABILITY.get();
    }
    /** Least time after a flap before the next, in ticks (3 seconds unless configured). */
    public static int cooldownTicks() {
        return Math.max(1, FunkysConfig.TUNING_AVIAN_FLIGHT_COOLDOWN.get());
    }
    /** Hunger a flap costs: a whole hunger point (4 is one). */
    private static final float EXHAUSTION = 4.0F;
    /** As with sprinting, too hungry (3 drumsticks or fewer) and the wings won't flap. */
    private static final int MIN_FOOD = 6;
    private static final float SOUND_PITCH = 1.7F;

    /**
     * Each player's last flap on the server: the tick count it can next flap at. Weak, so players who leave drop
     * out.
     */
    private static final Map<Player, Integer> NEXT_FLAP = new WeakHashMap<>();
    /** Players whose flap's power stroke is still to come: the tick count it comes at, for the sound. */
    private static final Map<Player, Integer> FLAP_SOUND = new WeakHashMap<>();

    AvianFlightEffect() {}

    /** Wearing an elytra with Avian Flight that can still fly. */
    public static boolean hasAvianFlight(Player player) {
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return ModdedGear.netLevel(chest, KEY) > 0 && chest.canElytraFly(player);
    }

    /** Whether the player is somewhere they could flap: in the air, not swimming, climbing, riding or flying. */
    public static boolean canFlap(Player player) {
        return hasAvianFlight(player) && !player.onGround() && !player.isInWater() && !player.isInLava()
                && !player.isPassenger() && !player.onClimbable() && !player.getAbilities().flying
                && !player.isSpectator()
                && (player.getFoodData().getFoodLevel() > MIN_FOOD || player.getAbilities().mayfly);
    }

    // ---------------------------------------------------------------- no fireworks

    @SubscribeEvent
    public void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getItemStack().is(Items.FIREWORK_ROCKET) || !hasAvianFlight(event.getEntity())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
    }

    // ---------------------------------------------------------------- the flap, on the server

    /** A flap while gliding. */
    private static void flapped(ServerPlayer player) {
        // Only the client ever sends this, so everything it claims is checked again here
        if (!canFlap(player) || !player.isFallFlying()) return;
        Integer next = NEXT_FLAP.get(player);
        // A couple of ticks' slack, since the client counts the cooldown too; a new player entity starts over
        if (next != null && player.tickCount < next - 2 && next - player.tickCount <= cooldownTicks()) return;
        NEXT_FLAP.put(player, player.tickCount + cooldownTicks());
        // A coated elytra leaves its potion behind on the boost
        CoatingEffect.onFlap(player);
        // Each flap wears the elytra down, though never past its last point, as gliding never takes an elytra past it
        ItemStack elytra = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
        int wear = Math.min(flapDurability(), elytra.getMaxDamage() - 1 - elytra.getDamageValue());
        if (elytra.isDamageableItem() && wear > 0) elytra.hurtAndBreak(wear, player, net.minecraft.world.entity.EquipmentSlot.CHEST);
        player.fallDistance = 0.0F;
        player.causeFoodExhaustion(EXHAUSTION);
        // The flap is heard on the power stroke, not the press
        FLAP_SOUND.put(player, player.tickCount + STROKE_TICKS);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new WingBeatPayload(player.getId()));
    }

    private static void playFlap(ServerPlayer player) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP,
                SoundSource.PLAYERS, 0.6F, SOUND_PITCH + (player.getRandom().nextFloat() - 0.5F) * 0.2F);
    }

    /** A flap is heard on its power stroke. */
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Integer soundAt = FLAP_SOUND.get(player);
        if (soundAt != null && (player.tickCount >= soundAt || soundAt - player.tickCount > STROKE_TICKS)) {
            FLAP_SOUND.remove(player);
            playFlap(player);
        }
    }

    // ---------------------------------------------------------------- network

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(FlapPayload.TYPE, FlapPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) flapped(player);
                });
        registrar.playToClient(WingBeatPayload.TYPE, WingBeatPayload.STREAM_CODEC, WingBeatPayload::handle);
    }

    /** The client telling the server its player flapped. */
    public record FlapPayload() implements CustomPacketPayload {
        public static final Type<FlapPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "avian_flap"));
        public static final StreamCodec<ByteBuf, FlapPayload> STREAM_CODEC = StreamCodec.unit(new FlapPayload());

        @Override
        public Type<FlapPayload> type() {
            return TYPE;
        }
    }

    /** Tells clients that this player's wings beat. */
    public record WingBeatPayload(int entityId) implements CustomPacketPayload {
        public static final Type<WingBeatPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "avian_wing_beat"));
        public static final StreamCodec<ByteBuf, WingBeatPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, WingBeatPayload::entityId, WingBeatPayload::new);

        @Override
        public Type<WingBeatPayload> type() {
            return TYPE;
        }

        // Only runs on the client, so the client-only class is never loaded on a dedicated server
        private static void handle(WingBeatPayload payload, IPayloadContext context) {
            AvianFlightClient.onOthersWingBeat(payload.entityId());
        }
    }
}
