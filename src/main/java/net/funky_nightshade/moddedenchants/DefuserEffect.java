package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.funky_nightshade.moddedenchants.mixin.CreeperAccessor;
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
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "defuser")
    );
    private static final double CHANCE_PER_LEVEL = 0.25;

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
        if (level <= 0 || creeper.getRandom().nextDouble() >= level * CHANCE_PER_LEVEL) return;

        resetFuse(creeper);
    }

    // Only roll while the creeper is actually counting down, so idle creepers don't fizz on every hit
    private static boolean isFuseLit(Creeper creeper) {
        return creeper.isIgnited() || creeper.getSwellDir() > 0 || ((CreeperAccessor) creeper).moddedenchants$getSwell() > 0;
    }

    // The creeper can start hissing again if it's still close to its target, but the countdown starts from zero
    private static void resetFuse(Creeper creeper) {
        creeper.getEntityData().set(CreeperAccessor.moddedenchants$dataIsIgnited(), false);
        creeper.setSwellDir(-1);
        ((CreeperAccessor) creeper).moddedenchants$setSwell(0);

        if (creeper.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, creeper.getX(), creeper.getY() + creeper.getBbHeight() * 0.6,
                    creeper.getZ(), 12, 0.25, 0.3, 0.25, 0.02);
            level.playSound(null, creeper.getX(), creeper.getY(), creeper.getZ(), SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.HOSTILE, 1.0F, 1.0F + (creeper.getRandom().nextFloat() - 0.5F) * 0.4F);
        }
    }

    private static int getDefuserLevel(ItemStack weapon) {
        return ModdedGear.netLevel(weapon, DEFUSER_KEY);
    }
}
