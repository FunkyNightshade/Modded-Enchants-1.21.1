package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

/** Deterioration lasts until cured. Milk and totems cure it through NeoForge's default effect cures. */
public final class DeteriorationEffect {
    private static final ResourceKey<Enchantment> DETERIORATING_ASPECT_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "deteriorating_aspect")
    );

    DeteriorationEffect() {}

    public static boolean isDeteriorating(LivingEntity entity) {
        return entity.hasEffect(FunkysEnchants.DETERIORATION);
    }

    @SubscribeEvent
    public void onHeal(LivingHealEvent event) {
        if (isDeteriorating(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Player victim) || victim.level().isClientSide
                || event.getNewDamage() <= 0.0F) return;

        float chance = chanceFrom(event.getSource());
        if (chance > 0.0F && victim.getRandom().nextFloat() < chance) {
            victim.addEffect(new MobEffectInstance(
                    FunkysEnchants.DETERIORATION, MobEffectInstance.INFINITE_DURATION, 0), event.getSource().getEntity());
        }
    }

    private static float chanceFrom(DamageSource source) {
        // Covers direct hits and the skull's blast, which is most of the damage a skull does in a real fight
        if (source.getDirectEntity() instanceof WitherSkull) {
            return source.getEntity() instanceof WitherBoss && FunkysConfig.TUNING_DETERIORATING_ASPECT_FROM_WITHER.get() ? FunkysConfig.TUNING_DETERIORATING_ASPECT_WITHER_SKULL_CHANCE.get() : 0.0F;
        }
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        return melee && source.getEntity() instanceof LivingEntity attacker
                && ModdedGear.netLevel(attacker.getMainHandItem(), DETERIORATING_ASPECT_KEY) > 0
                ? FunkysConfig.TUNING_DETERIORATING_ASPECT_CHANCE.get() : 0.0F;
    }
}
