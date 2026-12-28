package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Imprisoning Aspect: melee hits have a 25% chance to chain the target to the ground for 1, 2 or 4 seconds by level.
 * While chained ({@link ImprisonedMobEffect}) it can't walk, jump or be knocked back, and can only look within
 * {@link #LOOK_CONE_DEGREES} of where it was facing. Mobs are held here; a player's camera is held on their own
 * client (ImprisonmentClient), which is where they turn it.
 */
public final class ImprisoningAspectEffect {
    private static final ResourceKey<Enchantment> IMPRISONING_ASPECT_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "imprisoning_aspect")
    );
    public static final float LOOK_CONE_DEGREES = 10.0F;
    private static final int MIN_CHAINS = 2;
    private static final int MAX_CHAINS = 5;

    /** The direction a chained mob was facing, which its look is held near. */
    private record Facing(float yaw, float pitch) {}

    private static final Map<LivingEntity, Facing> FACINGS = new WeakHashMap<>();

    ImprisoningAspectEffect() {}

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getNewDamage() <= 0.0F || !victim.isAlive()) return;

        DamageSource source = event.getSource();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        if (!melee || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) return;
        int level = ModdedGear.netLevel(ModdedGear.attackGear(attacker), IMPRISONING_ASPECT_KEY);
        if (level <= 0 || victim.getRandom().nextFloat() >= FunkysConfig.TUNING_IMPRISONING_ASPECT_CHANCE.get()) return;

        imprison(victim, FunkysConfig.TUNING_IMPRISONING_ASPECT_BASE_DURATION.get() << Math.min(level - 1, 4));
    }

    /** Chains the target down for this many ticks, replacing any chains already on it. */
    public static void imprison(LivingEntity target, int ticks) {
        target.removeEffect(FunkysEnchants.IMPRISONED);
        // The chains themselves are set up as the effect lands (onEffectAdded)
        target.addEffect(new MobEffectInstance(FunkysEnchants.IMPRISONED, ticks, 0, false, false, true));
    }

    /**
     * However the effect lands (a hit, or a command), the target is chained: its facing held, its path dropped, and
     * the chains shown to everyone near, with their sound.
     */
    @SubscribeEvent
    public void onEffectAdded(MobEffectEvent.Added event) {
        MobEffectInstance effect = event.getEffectInstance();
        LivingEntity target = event.getEntity();
        if (effect == null || !effect.is(FunkysEnchants.IMPRISONED) || target.level().isClientSide) return;
        int ticks = effect.getDuration();
        FACINGS.put(target, new Facing(target.getYHeadRot(), target.getXRot()));
        if (target instanceof Mob mob) mob.getNavigation().stop();

        int chains = MIN_CHAINS + target.getRandom().nextInt(MAX_CHAINS - MIN_CHAINS + 1);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, new ImprisonmentPayload(
                target.getId(), target.getX(), target.getY(), target.getZ(), ticks, chains,
                target.getRandom().nextLong()));
        target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_PLACE,
                SoundSource.PLAYERS, 1.0F, 0.8F);
    }

    /** Every tick while chained, on the server: no sliding, and a mob's look stays inside the cone. */
    static void holdInPlace(LivingEntity entity) {
        Vec3 motion = entity.getDeltaMovement();
        entity.setDeltaMovement(0.0, Math.min(motion.y, 0.0), 0.0);
        if (!(entity instanceof Mob mob)) return;
        mob.getNavigation().stop();
        // Chained by the effect alone (a command, say): held to wherever it was facing as it took hold
        Facing facing = FACINGS.computeIfAbsent(entity, e -> new Facing(e.getYHeadRot(), e.getXRot()));
        float[] look = clampLook(mob.getYHeadRot(), mob.getXRot(), facing.yaw(), facing.pitch());
        mob.setYHeadRot(look[0]);
        mob.setYRot(look[0]);
        mob.yBodyRot = look[0];
        mob.setXRot(look[1]);
    }

    /**
     * Pulls a look direction back inside the {@link #LOOK_CONE_DEGREES} cone around the held one.
     * @return {yaw, pitch}
     */
    public static float[] clampLook(float yaw, float pitch, float heldYaw, float heldPitch) {
        float yawOff = Mth.wrapDegrees(yaw - heldYaw);
        float pitchOff = pitch - heldPitch;
        float off = Mth.sqrt(yawOff * yawOff + pitchOff * pitchOff);
        if (off <= LOOK_CONE_DEGREES) return new float[]{yaw, pitch};
        float scale = LOOK_CONE_DEGREES / off;
        return new float[]{heldYaw + yawOff * scale, Mth.clamp(heldPitch + pitchOff * scale, -90.0F, 90.0F)};
    }

    public static boolean isImprisoned(LivingEntity entity) {
        return entity.hasEffect(FunkysEnchants.IMPRISONED);
    }

    @SubscribeEvent
    public void onKnockBack(LivingKnockBackEvent event) {
        if (isImprisoned(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onEffectExpired(MobEffectEvent.Expired event) {
        MobEffectInstance effect = event.getEffectInstance();
        if (effect == null || !effect.is(FunkysEnchants.IMPRISONED)) return;
        LivingEntity entity = event.getEntity();
        FACINGS.remove(entity);
        if (!entity.level().isClientSide) {
            entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.CHAIN_BREAK,
                    entity instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE, 1.0F, 1.0F);
        }
    }

    @SubscribeEvent
    public void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect().is(FunkysEnchants.IMPRISONED)) FACINGS.remove(event.getEntity());
    }
}
