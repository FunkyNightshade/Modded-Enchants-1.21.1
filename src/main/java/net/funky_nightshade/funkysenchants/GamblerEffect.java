package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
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

/**
 * Each hit multiplies its final damage by a random x-2 to x3 in steps of 0.25 (all configurable). The rolls above x1
 * are weighted up just enough that it averages out to x1, normal damage. Below x0, the hit heals its target for that
 * much of its damage instead.
 */
public final class GamblerEffect {
    private static final ResourceKey<Enchantment> GAMBLER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "gambler")
    );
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
            float rolled = event.getNewDamage() * multiplier;
            if (rolled < 0.0F) {
                // A losing roll: the strike mends what it hit, by that much
                event.setNewDamage(0.0F);
                victim.heal(-rolled);
            } else {
                event.setNewDamage(rolled);
            }
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(victim, new GamblerHitPayload(
                    victim.getX(), victim.getY() + victim.getBbHeight() + TEXT_HEIGHT, victim.getZ(), multiplier));
        }
    }

    private static float rollMultiplier(RandomSource random) {
        float step = FunkysConfig.TUNING_GAMBLER_MULTIPLIER_STEP.get();
        float min = FunkysConfig.TUNING_GAMBLER_MIN_MULTIPLIER.get();
        float max = Math.max(min, FunkysConfig.TUNING_GAMBLER_MAX_MULTIPLIER.get());
        // Every step from the lowest to the highest, both ends included
        int steps = step <= 0.0F ? 0 : (int) Math.floor((max - min) / step + 1.0E-4);
        // The rolls above x1 are each weighted up so their pull above it matches the lower rolls' pull below it:
        // the average comes out at x1. (A range all on one side of x1 can't average it; it's left even.)
        double below = 0.0, above = 0.0;
        for (int i = 0; i <= steps; i++) {
            float roll = min + step * i;
            if (roll < 1.0F) below += 1.0F - roll;
            else if (roll > 1.0F) above += roll - 1.0F;
        }
        double upWeight = below > 0.0 && above > 0.0 ? below / above : 1.0;
        double total = 0.0;
        for (int i = 0; i <= steps; i++) total += min + step * i > 1.0F ? upWeight : 1.0;
        double pick = random.nextDouble() * total;
        for (int i = 0; i <= steps; i++) {
            float roll = min + step * i;
            pick -= roll > 1.0F ? upWeight : 1.0;
            if (pick < 0.0) return roll;
        }
        return max;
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
