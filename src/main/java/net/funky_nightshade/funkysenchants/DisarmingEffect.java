package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

public final class DisarmingEffect {
    private static final ResourceKey<Enchantment> DISARMING_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath("funkysenchants", "disarming")
    );

    DisarmingEffect() {}

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;

        DamageSource source = event.getSource();

        // Only trigger for melee attacks from living entities
        // Exclude projectile damage (arrows/tridents) to avoid interfering with ranged attacker AI
        if (source.is(DamageTypeTags.IS_PROJECTILE)) return;

        Entity attackerEntity = source.getDirectEntity();
        if (!(attackerEntity instanceof LivingEntity attacker)) return;

        // Only a player blocking with a shield (any shield, other mods' included)
        if (!(victim instanceof Player player) || !player.isUsingItem()
                || !player.getUseItem().canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)) return;
        tryDisarm(player, player.getUseItem(), attacker);
    }

    /**
     * Rolls {@code shield}'s Disarming against {@code attacker}: a chance per level (5% by default, so 15% at level 3)
     * to knock the item out of its main hand. For a melee hit on the raised shield, and a Shield Bash.
     */
    static void tryDisarm(Player player, ItemStack shield, LivingEntity attacker) {
        int disarmingLevel = getDisarmingLevel(shield);
        if (disarmingLevel <= 0) return;

        double chance = disarmingLevel * FunkysConfig.TUNING_DISARMING_CHANCE_PER_LEVEL.get();
        if (player.getRandom().nextDouble() >= chance) return;

        // Disarm the attacker: drop the item in their main hand
        ItemStack weapon = attacker.getMainHandItem();
        if (weapon.isEmpty()) return;

        // Copy the weapon BEFORE shrinking, so the drop has the correct item
        ItemStack drop = weapon.copy();
        attacker.getMainHandItem().shrink(1);
        if (attacker instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute) {
            ModAdvancements.award(player, ModAdvancements.DISARM_PIGLIN_BRUTE);
        }
        // A Curse of Duplication copy or a summon holds a copied weapon, so it's destroyed rather than dropped
        if (CurseOfDuplicationEffect.isDuplicate(attacker) || SummonerEffect.isSummon(attacker)) return;
        var dropped = new net.minecraft.world.entity.item.ItemEntity(
                attacker.level(),
                attacker.getX(),
                attacker.getY() + 0.5,
                attacker.getZ(),
                drop
        );
        // Disarmed weapons don't count as thrown, so a Loyal Retriever wolf can fetch its owner's back
        LoyalRetrieverEffect.markRetrievable(dropped);
        attacker.level().addFreshEntity(dropped);
    }

    // Includes Disarming rolled as a positive trait on a tainted shield mod
    private static int getDisarmingLevel(ItemStack shield) {
        return ModdedGear.netLevel(shield, DISARMING_KEY);
    }
}
