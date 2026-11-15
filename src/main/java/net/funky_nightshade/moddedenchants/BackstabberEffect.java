package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Melee hits landed from behind the target deal 5% more damage per level. */
public final class BackstabberEffect {
    private static final ResourceKey<Enchantment> BACKSTABBER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "backstabber")
    );
    private static final float BONUS_PER_LEVEL = 0.05F;
    // The attacker counts as behind when within 60 degrees of straight behind the target's body (a 120 degree cone)
    private static final double BEHIND_DOT = -0.5;

    BackstabberEffect() {}

    // Before armor, so the bonus scales the raw hit like Sharpness does
    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;

        DamageSource source = event.getSource();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        if (!melee || !(source.getDirectEntity() instanceof LivingEntity attacker)) return;

        int level = ModdedGear.netLevel(ModdedGear.attackGear(attacker), BACKSTABBER_KEY);
        if (level > 0 && isBehind(attacker, victim)) {
            event.setAmount(event.getAmount() * (1.0F + BONUS_PER_LEVEL * level));
        }
    }

    private static boolean isBehind(LivingEntity attacker, LivingEntity victim) {
        Vec3 toAttacker = new Vec3(attacker.getX() - victim.getX(), 0.0, attacker.getZ() - victim.getZ());
        if (toAttacker.lengthSqr() < 1.0E-6) return false;
        Vec3 facing = Vec3.directionFromRotation(0.0F, victim.yBodyRot);
        return facing.dot(toAttacker.normalize()) < BEHIND_DOT;
    }
}
