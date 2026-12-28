package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Each consecutive crossbow shot that damages an enemy (or, from a Brew Blaster, gets its potion on one) shortens the next reload, halving it every two hits, down to an
 * eighth after six hits in a row. A shot that misses ends the streak, so the reload after it is back to normal speed. Every shot gets an id
 * that's stamped onto the projectiles it fires, so a stray bolt from an older volley landing late can't count as a hit.
 */
public final class SwiftReloadEffect {
    public static final ResourceKey<Enchantment> SWIFT_RELOAD_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "swift_reload")
    );
    private static final String SHOT_TAG = FunkysEnchants.MODID + ":swift_reload_shot";

    /**
     * Stored on the crossbow so the client sees the same charge time the server uses.
     *
     * @param shot   id of the most recent shot
     * @param streak consecutive shots that hit, counting the most recent one only once it has landed
     * @param hit    whether the most recent shot has damaged an enemy yet
     */
    public record State(int shot, int streak, boolean hit) {
        public static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("shot").forGetter(State::shot),
                Codec.intRange(0, FunkysConfig.TUNING_SWIFT_RELOAD_MAX_STREAK.get()).fieldOf("streak").forGetter(State::streak),
                Codec.BOOL.fieldOf("hit").forGetter(State::hit)
        ).apply(i, State::new));
        public static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, State::shot,
                ByteBufCodecs.VAR_INT, State::streak,
                ByteBufCodecs.BOOL, State::hit,
                State::new);
    }

    SwiftReloadEffect() {}

    /** Called right before a crossbow fires. If the shot before this one never hit anything, the streak is over. */
    public static void onShoot(ItemStack crossbow) {
        if (ModdedGear.netLevel(crossbow, SWIFT_RELOAD_KEY) <= 0) {
            crossbow.remove(FunkysEnchants.SWIFT_RELOAD_STATE.get());
            return;
        }
        State state = crossbow.get(FunkysEnchants.SWIFT_RELOAD_STATE.get());
        int shot = state == null ? 1 : state.shot() + 1;
        int streak = state != null && state.hit() ? state.streak() : 0;
        crossbow.set(FunkysEnchants.SWIFT_RELOAD_STATE.get(), new State(shot, streak, false));
    }

    /** Remembers which shot a projectile came from. Covers firework rockets too, which don't keep a weapon copy. */
    public static void tagProjectile(ItemStack crossbow, Projectile projectile) {
        State state = crossbow.get(FunkysEnchants.SWIFT_RELOAD_STATE.get());
        if (state != null) projectile.getPersistentData().putInt(SHOT_TAG, state.shot());
    }

    /** Only speeds up the reload once the last shot has landed, so a miss (or a shot still in the air) reloads normally. */
    public static int modifyChargeDuration(ItemStack crossbow, int duration) {
        State state = crossbow.get(FunkysEnchants.SWIFT_RELOAD_STATE.get());
        if (state == null || !state.hit() || state.streak() <= 0
                || ModdedGear.netLevel(crossbow, SWIFT_RELOAD_KEY) <= 0) return duration;
        // Every two hits in the streak halve the reload, reaching 1/8 of the normal time after six
        return Math.max(0, Mth.floor(duration * Math.pow(2.0, -state.streak() / 2.0)));
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || event.getNewDamage() <= 0.0F) return;

        DamageSource source = event.getSource();
        if (!(source.getDirectEntity() instanceof Projectile projectile)
                || !projectile.getPersistentData().contains(SHOT_TAG)
                || !(source.getEntity() instanceof LivingEntity shooter)
                || !isEnemy(target, shooter)) return;

        countHit(projectile.getPersistentData().getInt(SHOT_TAG), shooter, target);
    }

    /** The id of the crossbow's latest shot, or -1 without Swift Reload. */
    public static int currentShot(ItemStack crossbow) {
        State state = crossbow.get(FunkysEnchants.SWIFT_RELOAD_STATE.get());
        return state == null ? -1 : state.shot();
    }

    /** The shot a projectile (or what it left behind, like a lingering cloud) came from, or -1 for none. */
    public static int shotOf(net.minecraft.world.entity.Entity entity) {
        var data = entity.getPersistentData();
        return data.contains(SHOT_TAG) ? data.getInt(SHOT_TAG) : -1;
    }

    /** Marks something left behind by a shot (a lingering cloud) as from that shot. */
    public static void tagShot(net.minecraft.world.entity.Entity entity, int shot) {
        if (shot >= 0) entity.getPersistentData().putInt(SHOT_TAG, shot);
    }

    /**
     * Counts the shot as a hit, once, if it's the crossbow's latest and the target is an enemy: called when a bolt
     * damages one, and when a Brew Blaster's potion reaches one.
     */
    public static void countHit(int shot, LivingEntity shooter, LivingEntity target) {
        if (shot < 0 || target.level().isClientSide || !isEnemy(target, shooter)) return;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack crossbow = shooter.getItemInHand(hand);
            // Any crossbow, other mods' included
            if (!(crossbow.getItem() instanceof net.minecraft.world.item.CrossbowItem)) continue;
            State state = crossbow.get(FunkysEnchants.SWIFT_RELOAD_STATE.get());
            // Multishot bolts all share one shot id, so a volley only adds one to the streak
            if (state != null && state.shot() == shot && !state.hit()) {
                crossbow.set(FunkysEnchants.SWIFT_RELOAD_STATE.get(),
                        new State(shot, Math.min(FunkysConfig.TUNING_SWIFT_RELOAD_MAX_STREAK.get(), state.streak() + 1), true));
            }
        }
    }

    private static boolean isEnemy(LivingEntity target, LivingEntity shooter) {
        return target != shooter && !(target instanceof ArmorStand)
                && !(target instanceof OwnableEntity pet && shooter.getUUID().equals(pet.getOwnerUUID()))
                && !shooter.isAlliedTo(target) && !target.isAlliedTo(shooter);
    }
}
