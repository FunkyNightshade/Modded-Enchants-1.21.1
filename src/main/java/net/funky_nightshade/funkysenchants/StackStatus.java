package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.Holder;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Stacking mods (Augmenting Protection, Berserker's Edge, Lucky Lure) show as a status effect while they have stacks:
 * an icon in the inventory and HUD with no particles, its level the stacks built up and its timer the time until the
 * last one runs out. Hovering it in the inventory lists what's active (see StackStatusClient), from lines the server
 * sends each second.
 */
public final class StackStatus {
    /** An effect that only shows the stacks: no particles, nothing of its own, and milk can't clear it. */
    public static final class StackEffect extends MobEffect {
        public StackEffect(int color) {
            super(MobEffectCategory.BENEFICIAL, color);
        }

        @Override
        public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
            // none: it goes when the stacks do
        }
    }

    private static final int UPDATE_TICKS = 20;

    /** What each player was last shown, so the effect is only redone when it changes. */
    private static final Map<Player, Map<Holder<MobEffect>, Shown>> shown = new WeakHashMap<>();

    private record Shown(int amplifier, long until) {}

    StackStatus() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % UPDATE_TICKS != 0) return;
        long now = player.level().getGameTime();
        Map<String, List<String>> lines = new HashMap<>();

        // Augmenting Protection: stacks by damage type
        var augmenting = AugmentingProtectionEffect.liveStacks(player);
        float perStack = AugmentingProtectionEffect.reductionPerStack(player);
        int most = 0;
        long lastEnds = 0;
        List<String> augmentingLines = new ArrayList<>();
        for (var entry : augmenting.entrySet()) {
            List<Long> timers = entry.getValue();
            most = Math.max(most, timers.size());
            long ends = timers.get(timers.size() - 1);
            lastEnds = Math.max(lastEnds, ends);
            float reduction = Math.min(AugmentingProtectionEffect.maxTotalReduction(), perStack * timers.size());
            augmentingLines.add(String.format("%s: %d stack%s, -%s%% (next ends in %ds)",
                    entry.getKey(), timers.size(), timers.size() == 1 ? "" : "s",
                    percent(reduction), seconds(timers.get(0) - now)));
        }
        show(player, FunkysEnchants.AUGMENTING_PROTECTION_STACKS, most, lastEnds, now);
        if (!augmentingLines.isEmpty()) lines.put(key(FunkysEnchants.AUGMENTING_PROTECTION_STACKS), augmentingLines);

        // Berserker's Edge and Lucky Lure: stacks on the gear itself
        timedStacks(player, SpecialModType.COMBAT_SHARPENING, "Sharpness", FunkysEnchants.BERSERKERS_EDGE_STACKS, now, lines);
        timedStacks(player, SpecialModType.LUCKY_LURE, "Lure", FunkysEnchants.LUCKY_LURE_STACKS, now, lines);

        // Scaling Efficiency: streak and ore stacks on the player, sharing one timer
        ScalingEfficiencyEffect.Stacks scaling = ScalingEfficiencyEffect.stacks(player);
        if (scaling != null) scaling.expire(now);
        int heldLevel = ScalingEfficiencyEffect.heldLevel(player);
        int scalingCap = ScalingEfficiencyEffect.cap(heldLevel > 0 ? heldLevel : ScalingEfficiencyEffect.MAX_LEVEL);
        int scalingLevel = scaling == null ? 0 : Math.min(scalingCap, scaling.count());
        show(player, FunkysEnchants.SCALING_EFFICIENCY_STACKS, scalingLevel,
                scalingLevel == 0 ? 0 : scaling.lastEnds(), now);
        if (scalingLevel > 0) {
            List<String> scalingLines = new ArrayList<>();
            scalingLines.add(heldLevel > 0
                    ? String.format("Efficiency %d (up to %d)", scalingLevel, scalingCap)
                    : String.format("Efficiency %d (while a tool with it is held)", scalingLevel));
            if (scaling.streak > 0) {
                scalingLines.add(String.format("Streak: %d %s", scaling.streak, scaling.block.getName().getString()));
            }
            if (scaling.ores > 0) {
                scalingLines.add(String.format("Ores: %d stack%s", scaling.ores, scaling.ores == 1 ? "" : "s"));
            }
            scalingLines.add(String.format("Next stack ends in %ds", seconds(scaling.nextDrop - now)));
            lines.put(key(FunkysEnchants.SCALING_EFFICIENCY_STACKS), scalingLines);
        }

        PacketDistributor.sendToPlayer(player, new Payload(lines));
    }

    private static void timedStacks(ServerPlayer player, SpecialModType type, String enchantment,
                                    Holder<MobEffect> effect, long now, Map<String, List<String>> lines) {
        List<ItemStack> gear = new ArrayList<>();
        gear.addAll(player.getInventory().items);
        gear.addAll(player.getInventory().armor);
        gear.addAll(player.getInventory().offhand);
        int most = 0;
        long lastEnds = 0;
        List<String> found = new ArrayList<>();
        for (ItemStack stack : gear) {
            TimedModStacks stacks = stack.get(FunkysEnchants.TIMED_MOD_STACKS.get());
            if (stacks == null) continue;
            List<Long> timers = stacks.timers(type).stream().filter(t -> t > now).sorted().toList();
            if (timers.isEmpty()) continue;
            most = Math.max(most, timers.size());
            lastEnds = Math.max(lastEnds, timers.get(timers.size() - 1));
            found.add(String.format("%s: +%d %s (next ends in %ds)", stack.getHoverName().getString(), timers.size(),
                    enchantment, seconds(timers.get(0) - now)));
        }
        show(player, effect, most, lastEnds, now);
        if (!found.isEmpty()) lines.put(key(effect), found);
    }

    /** Puts the effect on at this many stacks until the last runs out, or takes it off with none. */
    private static void show(ServerPlayer player, Holder<MobEffect> effect, int stacks, long until, long now) {
        Map<Holder<MobEffect>, Shown> mine = shown.computeIfAbsent(player, p -> new HashMap<>());
        if (stacks <= 0) {
            if (mine.remove(effect) != null || player.hasEffect(effect)) player.removeEffect(effect);
            return;
        }
        Shown next = new Shown(Math.min(255, stacks) - 1, until);
        if (next.equals(mine.get(effect)) && player.hasEffect(effect)) return;
        mine.put(effect, next);
        player.removeEffect(effect);
        player.addEffect(new MobEffectInstance(effect, (int) Math.max(1, until - now), next.amplifier(),
                false, false, true));
    }

    static String key(Holder<MobEffect> effect) {
        return effect.unwrapKey().map(k -> k.location().toString()).orElse("");
    }

    private static String percent(float fraction) {
        float value = fraction * 100.0F;
        return value == Math.round(value) ? String.valueOf(Math.round(value)) : String.format("%.1f", value);
    }

    private static long seconds(long ticks) {
        return Math.max(0, (ticks + 19) / 20);
    }

    // ---- syncing the lines ----

    public record Payload(Map<String, List<String>> lines) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "stack_status"));
        public static final StreamCodec<ByteBuf, Payload> STREAM_CODEC = ByteBufCodecs.<ByteBuf, String, List<String>, Map<String, List<String>>>map(
                        HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()))
                .map(Payload::new, Payload::lines);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(TYPE, STREAM_CODEC, Payload::handle);
        }

        private static void handle(Payload payload, IPayloadContext context) {
            context.enqueueWork(() -> StackStatusClient.update(payload.lines()));
        }
    }

    /** For registering the three effects. */
    static Supplier<StackEffect> effect(int color) {
        return () -> new StackEffect(color);
    }
}
