package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import javax.annotation.Nullable;

/**
 * How Sepsis is caught: melee hits from an Infecting Aspect weapon, zombie attacks, and eating poisonous potatoes.
 * Also keeps the infection's timer in step with the effect itself.
 */
public final class SepsisEffect {
    private static final ResourceKey<Enchantment> INFECTING_ASPECT_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "infecting_aspect")
    );

    SepsisEffect() {}

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getNewDamage() <= 0.0F) return;

        DamageSource source = event.getSource();
        float chance = 0.0F;
        ItemStack weapon = weaponFrom(source);
        if (weapon != null && ModdedGear.netLevel(weapon, INFECTING_ASPECT_KEY) > 0) chance = FunkysConfig.TUNING_INFECTING_ASPECT_CHANCE.get();
        // Only a zombie's own bite or swing, not a drowned's thrown trident
        if (FunkysConfig.TUNING_INFECTING_ASPECT_FROM_ZOMBIES.get()
                && source.getEntity() instanceof Zombie zombie && source.getDirectEntity() == zombie) {
            chance = Math.max(chance, FunkysConfig.TUNING_INFECTING_ASPECT_ZOMBIE_CHANCE.get());
        }
        if (chance > 0.0F && victim.getRandom().nextFloat() < chance) infect(victim, source.getEntity());
    }

    @SubscribeEvent
    public void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide && event.getItem().is(Items.POISONOUS_POTATO)
                && entity.getRandom().nextFloat() < FunkysConfig.TUNING_INFECTING_ASPECT_POISONOUS_POTATO_CHANCE.get()) {
            infect(entity, null);
        }
    }

    // A fresh infection starts from the beginning
    @SubscribeEvent
    public void onEffectAdded(MobEffectEvent.Added event) {
        if (event.getOldEffectInstance() == null && event.getEffectInstance().is(FunkysEnchants.SEPSIS)) {
            SepsisMobEffect.clearState(event.getEntity());
        }
    }

    @SubscribeEvent
    public void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect().is(FunkysEnchants.SEPSIS)) {
            SepsisMobEffect.clearState(event.getEntity());
        }
    }

    @SubscribeEvent
    public void onEffectExpired(MobEffectEvent.Expired event) {
        MobEffectInstance effect = event.getEffectInstance();
        if (effect != null && effect.is(FunkysEnchants.SEPSIS)) {
            SepsisMobEffect.clearState(event.getEntity());
        }
    }

    /** Undead can't be infected, and catching it again doesn't reset an infection already in progress. */
    public static void infect(LivingEntity target, @Nullable Entity source) {
        if (target.isInvertedHealAndHarm() || target.hasEffect(FunkysEnchants.SEPSIS)) return;
        target.addEffect(new MobEffectInstance(FunkysEnchants.SEPSIS, MobEffectInstance.INFINITE_DURATION, 0), source);
    }

    /** @return the weapon behind a melee hit, or null for anything else (arrows and thrown tridents don't count) */
    @Nullable
    private static ItemStack weaponFrom(DamageSource source) {
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        return melee && source.getEntity() instanceof LivingEntity attacker
                && source.getDirectEntity() == attacker ? attacker.getMainHandItem() : null;
    }
}
