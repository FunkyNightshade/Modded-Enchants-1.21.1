package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

/**
 * A shield's strike-back mods, Ignition and Thorns (incompatible with each other). Both go off when the shield takes a
 * melee hit, blocking it, and when it bashes a creature with Shield Bash's dash:
 * <ul>
 *     <li>Ignition: the shield's Fire Aspect, setting the attacker alight for 4 seconds a level. Arrows it blocks
 *     bounce off on fire too, as a Flame bow's do.</li>
 *     <li>Thorns: armor's Thorns on a shield, a 15% chance a level to deal 1-5 damage back, costing the shield 2
 *     durability. Vanilla's own Thorns is kept to armor slots (see data/minecraft/enchantment/thorns.json), so a
 *     shield in hand doesn't also go off on every hit its holder takes.</li>
 * </ul>
 */
public final class ShieldRetaliationEffect {
    public static final ResourceKey<Enchantment> IGNITION = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "ignition"));

    ShieldRetaliationEffect() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onShieldBlock(LivingShieldBlockEvent event) {
        LivingEntity holder = event.getEntity();
        DamageSource source = event.getDamageSource();
        // An arrow blocked by an Ignition shield bounces off alight, as a Flame bow's arrow flies (burning whatever
        // it goes on to hit)
        if (event.getBlocked() && !holder.level().isClientSide
                && source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow
                && ModdedGear.netLevel(holder.getUseItem(), IGNITION) > 0) {
            arrow.igniteForSeconds(100.0F);
            return;
        }
        // Melee only: struck by the attacker itself, not a projectile, spell or explosion
        if (!event.getBlocked() || holder.level().isClientSide || source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_EXPLOSION)
                || !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker
                || attacker == holder) return;
        retaliate(holder, holder.getUseItem(), attacker);
    }

    /** The shield's Ignition and Thorns on {@code target}, from {@code holder}: a blocked melee hit, or a bash. */
    static void retaliate(LivingEntity holder, ItemStack shield, LivingEntity target) {
        if (shield.isEmpty() || !target.isAlive()) return;
        int ignition = ModdedGear.netLevel(shield, IGNITION);
        if (ignition > 0 && !target.fireImmune()) {
            target.igniteForSeconds(FunkysConfig.TUNING_IGNITION_SECONDS.get() * ignition);
        }
        int thorns = ModdedGear.netLevel(shield, Enchantments.THORNS);
        if (thorns > 0 && holder.getRandom().nextFloat() < FunkysConfig.TUNING_SHIELD_THORNS_CHANCE.get() * thorns) {
            float damage = 1.0F + holder.getRandom().nextFloat() * 4.0F;
            target.hurt(holder.damageSources().thorns(holder), damage);
            shield.hurtAndBreak(2, holder, holder.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND
                    ? net.minecraft.world.entity.EquipmentSlot.OFFHAND : net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        }
    }
}
