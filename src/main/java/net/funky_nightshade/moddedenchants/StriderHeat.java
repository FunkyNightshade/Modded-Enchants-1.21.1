package net.funky_nightshade.moddedenchants;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Strider essence's heat tolerance: 10 seconds of continuous contact with lava or fire before it gives out.
 * Standing on solid ground away from the heat recharges it; in the air it neither drains nor recharges. If it runs out the player overheats and takes fire and lava damage like anyone else
 * until the bar has fully recharged, so stepping out for a moment isn't enough to become immune again.
 * Lives on the server; the client only gets the numbers to draw the bar.
 */
public final class StriderHeat {
    public static final int MAX_HEAT = 10 * 20;
    /** Heat lost per tick on solid ground out of contact, so a full bar refills in 5 seconds. */
    private static final int COOLING_PER_TICK = 2;

    private static final Map<Player, State> STATES = new WeakHashMap<>();

    private StriderHeat() {}

    /** Whether fire and lava can't hurt this Strider player right now. */
    static boolean isProtected(Player player) {
        State state = STATES.get(player);
        return state == null || !state.overheated;
    }

    /**
     * Fire damage counts as contact so magma blocks, campfires and fireballs drain the bar too. Burning after leaving
     * the heat doesn't, or the fire left over from lava would stop the bar from ever recharging.
     */
    static void noteFireDamage(Player player, DamageSource source) {
        if (!source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.ON_FIRE)) return;
        STATES.computeIfAbsent(player, p -> new State()).lastFireDamageTick = player.level().getGameTime();
    }

    /** Runs at the end of every server player tick, after this tick's fire and lava damage has been dealt. */
    static void tick(ServerPlayer player, boolean hasStriderEssence) {
        State state = STATES.computeIfAbsent(player, p -> new State());
        if (!hasStriderEssence || player.isCreative() || player.isSpectator()) {
            state.heat = 0;
            state.overheated = false;
        } else if (inContact(player, state)) {
            state.heat = Math.min(MAX_HEAT, state.heat + 1);
            if (state.heat >= MAX_HEAT) state.overheated = true;
        } else if (onSolidGround(player)) {
            state.heat = Math.max(0, state.heat - COOLING_PER_TICK);
            if (state.heat == 0) state.overheated = false;
        }
        // In the air the heat holds where it is, so hopping on lava can't recharge the bar between touches

        if (state.heat != state.sentHeat || state.overheated != state.sentOverheated) {
            state.sentHeat = state.heat;
            state.sentOverheated = state.overheated;
            PacketDistributor.sendToPlayer(player, new StriderHeatPayload(state.heat, state.overheated));
        }
    }

    private static boolean inContact(ServerPlayer player, State state) {
        if (player.isInLava() || state.lastFireDamageTick >= player.level().getGameTime()) return true;
        return player.level().getBlockStatesIfLoaded(player.getBoundingBox().deflate(1.0E-3))
                .anyMatch(blockState -> blockState.is(BlockTags.FIRE));
    }

    /**
     * On the ground and not standing on lava. Striders stand half a block down into the lava block's top, so both the
     * block at their feet and the one they're resting on are checked.
     */
    private static boolean onSolidGround(ServerPlayer player) {
        if (!player.onGround()) return false;
        Level level = player.level();
        return !level.getFluidState(player.blockPosition()).is(FluidTags.LAVA)
                && !level.getFluidState(player.getOnPos()).is(FluidTags.LAVA);
    }

    private static final class State {
        private int heat;
        private boolean overheated;
        private long lastFireDamageTick = Long.MIN_VALUE;
        // What the client was last told, starting at values that force the first send
        private int sentHeat = -1;
        private boolean sentOverheated;
    }
}
