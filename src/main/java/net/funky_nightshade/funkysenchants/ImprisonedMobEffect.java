package net.funky_nightshade.funkysenchants;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.EffectCure;

import java.util.Set;

/**
 * Chained to the ground by Imprisoning Aspect. Takes away all walking speed and jump strength, which also stops a
 * player moving on their own client since the attributes sync to it. ImprisoningAspectEffect blocks knockback and
 * holds the look direction. Milk and totems don't break chains.
 */
public class ImprisonedMobEffect extends MobEffect {
    public static final int COLOR = 0x4A4A52;
    private static final ResourceLocation MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "imprisoned");

    public ImprisonedMobEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, MODIFIER_ID, -1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        addAttributeModifier(Attributes.JUMP_STRENGTH, MODIFIER_ID, -1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // No cures: only time breaks the chains
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        ImprisoningAspectEffect.holdInPlace(entity);
        return true;
    }
}
