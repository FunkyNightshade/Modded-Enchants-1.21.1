package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Legendary weapon mod. Bonus damage and bonus XP against a mob type that grow with how many of it the player has
 * killed (the vanilla kill statistic). Drops from the 100th, 1000th, 10000th... kill of any mob type.
 */
public final class ExperiencedHunterEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "experienced_hunter"));

    ExperiencedHunterEffect() {}

    /** How many tenfold steps from 10 kills: 0 under 10, 1 at 10, 2 at 100, 3 at 1000... */
    static int tier(int kills) {
        int tier = 0;
        for (long threshold = 10; threshold <= kills; threshold *= 10) tier++;
        return tier;
    }

    /** Bonus XP percent: 0 under 10 kills, then 25, 50, 100, 200... at 10, 100, 1000, 10000... */
    static long bonusPercent(int kills) {
        int tier = tier(kills);
        return tier == 0 ? 0 : (long) FunkysConfig.TUNING_EXPERIENCED_HUNTER_FIRST_BONUS_PERCENT.get() << (tier - 1);
    }

    /** Bonus damage percent: 0 under 10 kills, then 5 more for each tenfold: 5, 10, 15, 20... at 10, 100, 1000, 10000... */
    static long damageBonusPercent(int kills) {
        return (long) tier(kills) * FunkysConfig.TUNING_EXPERIENCED_HUNTER_DAMAGE_PERCENT_PER_TENFOLD.get();
    }

    /** Whether this kill count drops the mod: 100, 1000, 10000... */
    static boolean isDropKill(int kills) {
        for (long threshold = FunkysConfig.DROPS_CONDITIONAL_EXPERIENCED_HUNTER_FIRST_KILL.get(); threshold <= kills; threshold *= 10) {
            if (threshold == kills) return true;
        }
        return false;
    }

    private static boolean isHolding(Player player) {
        return ModdedGear.netLevel(player.getMainHandItem(), KEY) > 0;
    }

    private static int kills(ServerPlayer player, EntityType<?> type) {
        return player.getStats().getValue(Stats.ENTITY_KILLED.get(type));
    }

    /** Hits on a mob type you've killed at least 10 of, with this weapon (or an arrow or trident fired from it). */
    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim instanceof Player || !(event.getSource().getEntity() instanceof ServerPlayer attacker)) return;
        ItemStack weapon = event.getSource().getWeaponItem();
        if (weapon == null) weapon = attacker.getMainHandItem();
        if (ModdedGear.netLevel(weapon, KEY) <= 0) return;
        long percent = damageBonusPercent(kills(attacker, victim.getType()));
        if (percent > 0) event.setAmount(event.getAmount() * (1 + percent / 100F));
    }

    @SubscribeEvent
    public void onExperienceDrop(LivingExperienceDropEvent event) {
        if (!(event.getAttackingPlayer() instanceof ServerPlayer player) || !isHolding(player)) return;
        long percent = bonusPercent(kills(player, event.getEntity().getType()));
        if (percent <= 0) return;
        long xp = event.getDroppedExperience();
        event.setDroppedExperience((int) Math.min(Integer.MAX_VALUE, xp + xp * percent / 100)); // rounds down
    }

    /** The kill statistic already counts this kill by the time drops are rolled. */
    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim instanceof Player || !(event.getSource().getEntity() instanceof ServerPlayer killer)
                || !isDropKill(kills(killer, victim.getType()))) return;
        ItemEntity item = new ItemEntity(victim.level(), victim.getX(), victim.getY(), victim.getZ(),
                ModdedGear.modFor(KEY, 1));
        item.setDefaultPickUpDelay();
        event.getDrops().add(item);
    }
}
