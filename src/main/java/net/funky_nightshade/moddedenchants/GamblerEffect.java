package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/** Each hit multiplies its final damage by a random x0.25 to x1.75 in steps of 0.25, which averages out to x1. */
public final class GamblerEffect {
    private static final ResourceKey<Enchantment> GAMBLER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "gambler")
    );
    private static final float MULTIPLIER_STEP = 0.25F;
    private static final int MULTIPLIER_STEPS = 7;
    private static final double TEXT_HEIGHT = 0.3;

    GamblerEffect() {}

    // Armor and protection have already been applied here. Absorption hearts haven't, so they soak the rolled amount.
    // Lowest priority so any other listener's changes are part of what gets multiplied.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDamage(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        // Nothing to multiply or show when armor or a shield already stopped the hit
        if (victim.level().isClientSide || event.getNewDamage() <= 0.0F) return;

        ItemStack weapon = weaponFrom(event.getSource());
        if (weapon != null && ModdedGear.netLevel(weapon, GAMBLER_KEY) > 0) {
            float multiplier = rollMultiplier(victim.getRandom());
            event.setNewDamage(event.getNewDamage() * multiplier);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(victim, new GamblerHitPayload(
                    victim.getX(), victim.getY() + victim.getBbHeight() + TEXT_HEIGHT, victim.getZ(), multiplier));
        }
    }

    private static float rollMultiplier(RandomSource random) {
        return MULTIPLIER_STEP * (1 + random.nextInt(MULTIPLIER_STEPS));
    }

    /** @return the weapon behind a hit, or null if it wasn't dealt by one. Thorns and magic don't count. */
    @Nullable
    private static ItemStack weaponFrom(DamageSource source) {
        if (source.getDirectEntity() instanceof AbstractArrow projectile) return projectile.getWeaponItem();
        if (source.getDirectEntity() instanceof SpectralSlash slash) return slash.weapon();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        return melee && source.getEntity() instanceof LivingEntity attacker ? attacker.getMainHandItem() : null;
    }
}
