package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.CreeperAccessor;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Melee hits on a hissing creeper have a 25% chance per level to reset its fuse. */
public final class DefuserEffect {
    private static final ResourceKey<Enchantment> DEFUSER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "defuser")
    );

    DefuserEffect() {}

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Creeper creeper) || creeper.level().isClientSide
                || event.getNewDamage() <= 0.0F || !creeper.isAlive() || !isFuseLit(creeper)) return;

        DamageSource source = event.getSource();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        if (!melee || !(source.getEntity() instanceof LivingEntity attacker)
                || source.getDirectEntity() != attacker) return;

        int level = getDefuserLevel(ModdedGear.attackGear(attacker));
        if (level <= 0 || creeper.getRandom().nextDouble() >= level * FunkysConfig.TUNING_DEFUSER_CHANCE_PER_LEVEL.get()) return;

        resetFuse(creeper);
    }

    // Only roll while the creeper is actually counting down, so idle creepers don't fizz on every hit
    private static boolean isFuseLit(Creeper creeper) {
        return creeper.isIgnited() || creeper.getSwellDir() > 0 || ((CreeperAccessor) creeper).funkysenchants$getSwell() > 0;
    }

    // The creeper can start hissing again if it's still close to its target, but the countdown starts from zero
    private static void resetFuse(Creeper creeper) {
        creeper.getEntityData().set(CreeperAccessor.funkysenchants$dataIsIgnited(), false);
        creeper.setSwellDir(-1);
        ((CreeperAccessor) creeper).funkysenchants$setSwell(0);
        ((CreeperAccessor) creeper).funkysenchants$setOldSwell(0);

        if (creeper.level() instanceof ServerLevel level) {
            // Clients swell it on their own count, which only shrinks a tick at a time: deflated there at once too
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntity(creeper, new DefusePayload(creeper.getId()));
            level.sendParticles(ParticleTypes.LARGE_SMOKE, creeper.getX(), creeper.getY() + creeper.getBbHeight() * 0.6,
                    creeper.getZ(), 12, 0.25, 0.3, 0.25, 0.02);
            level.playSound(null, creeper.getX(), creeper.getY(), creeper.getZ(), SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.HOSTILE, 1.0F, 1.0F + (creeper.getRandom().nextFloat() - 0.5F) * 0.4F);
        }
    }

    private static int getDefuserLevel(ItemStack weapon) {
        return ModdedGear.netLevel(weapon, DEFUSER_KEY);
    }

    static void register(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(DefusePayload.TYPE, DefusePayload.STREAM_CODEC, (payload, context) -> {
            // On the client, the player is the local one: their level is the one the creeper's in
            if (context.player().level().getEntity(payload.entityId()) instanceof Creeper creeper) {
                ((CreeperAccessor) creeper).funkysenchants$setSwell(0);
                ((CreeperAccessor) creeper).funkysenchants$setOldSwell(0);
            }
        });
    }

    /** Tells clients a creeper was defused, so it stops swelling at once. */
    public record DefusePayload(int entityId) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<DefusePayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "defuse"));
        public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, DefusePayload> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.composite(net.minecraft.network.codec.ByteBufCodecs.VAR_INT,
                        DefusePayload::entityId, DefusePayload::new);

        @Override
        public Type<DefusePayload> type() {
            return TYPE;
        }
    }
}
