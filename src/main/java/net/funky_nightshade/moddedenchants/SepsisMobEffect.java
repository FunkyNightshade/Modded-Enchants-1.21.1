package net.funky_nightshade.moddedenchants;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * An infection that eats away at max health. Every 30 seconds it takes half a heart off both health and max health.
 * The entity can still heal, but only up to the shrinking max. When the last half heart goes, it dies.
 * Players see green hearts while infected (ModdedEnchantsClient).
 * <p>
 * Milk, totems (NeoForge's default cures) and Instant Health cure it, which gives the max health back.
 * See SepsisEffect for how it's caught.
 */
public class SepsisMobEffect extends MobEffect {
    public static final int COLOR = 0x7A8C2E;
    public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "sepsis"));
    // Both stored in persistent data so a save and reload picks up where the infection left off
    private static final String TICKS_TAG = ModdedEnchants.MODID + ":sepsis_ticks";
    private static final String LOST_TAG = ModdedEnchants.MODID + ":sepsis_lost_health";
    private static final ResourceLocation MAX_HEALTH_MODIFIER =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "sepsis_max_health");

    private static final int STEP_TICKS = 30 * 20;
    private static final float HALF_HEART = 1.0F;

    public SepsisMobEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
    }

    static void clearState(LivingEntity entity) {
        entity.getPersistentData().remove(TICKS_TAG);
        entity.getPersistentData().remove(LOST_TAG);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.level().isClientSide) return true;
        AttributeInstance maxHealth = entity.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) return true;

        int ticks = entity.getPersistentData().getInt(TICKS_TAG) + 1;
        entity.getPersistentData().putInt(TICKS_TAG, ticks);

        double lost = entity.getPersistentData().getDouble(LOST_TAG);
        // The modifier is transient, so it has to be put back after a reload
        if (!maxHealth.hasModifier(MAX_HEALTH_MODIFIER) && lost > 0.0) setLost(entity, maxHealth, lost);
        if (ticks % STEP_TICKS == 0) takeHalfHeart(entity, maxHealth, lost);
        return true;
    }

    private static void takeHalfHeart(LivingEntity entity, AttributeInstance maxHealth, double lost) {
        float health = entity.getHealth() - HALF_HEART;
        if (health <= 0.0F || maxHealth.getValue() - HALF_HEART <= 0.0) {
            // The last half heart. A totem can still save the entity, and also cures the infection.
            entity.hurt(entity.damageSources().source(DAMAGE_TYPE), Float.MAX_VALUE);
            return;
        }

        setLost(entity, maxHealth, lost + HALF_HEART);
        // Lowered directly rather than through real damage, so armor, absorption and damage cooldowns can't block
        // it. The damage event then plays the hurt animation and sound and flashes the hearts.
        entity.setHealth(Math.min(health, entity.getMaxHealth()));
        entity.level().broadcastDamageEvent(entity, entity.damageSources().source(DAMAGE_TYPE));
    }

    private static void setLost(LivingEntity entity, AttributeInstance maxHealth, double lost) {
        entity.getPersistentData().putDouble(LOST_TAG, lost);
        maxHealth.addOrUpdateTransientModifier(new AttributeModifier(
                MAX_HEALTH_MODIFIER, -lost, AttributeModifier.Operation.ADD_VALUE));
    }

    // Runs whenever the effect ends for any reason, which gives the max health back
    @Override
    public void removeAttributeModifiers(AttributeMap attributeMap) {
        super.removeAttributeModifiers(attributeMap);
        AttributeInstance maxHealth = attributeMap.getInstance(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(MAX_HEALTH_MODIFIER);
    }
}
