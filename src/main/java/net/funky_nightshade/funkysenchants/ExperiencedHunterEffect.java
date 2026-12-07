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
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Legendary weapon mod. Bonus Looting and bonus XP that grow with how many of the mob's type the player has killed
 * (the vanilla kill statistic), on top of the weapon's own Looting. Drops from the 100th, 1000th, 10000th... kill of
 * any mob type.
 */
public final class ExperiencedHunterEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "experienced_hunter"));
    /** The first kill count that drops the mod; every tenfold after it does too. */
    static final int FIRST_DROP_KILL = 100;
    private static final int FIRST_BONUS_PERCENT = 25; // at 10 kills, doubling every tenfold after

    /** The kill being processed, between the mob dying and its drops being rolled. Loot asks for Looting then. */
    private record Kill(ServerPlayer killer, EntityType<?> type) {}
    private Kill currentKill;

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
        return tier == 0 ? 0 : (long) FIRST_BONUS_PERCENT << (tier - 1);
    }

    /** Bonus Looting: 0 under 10 kills, then +1 for each tenfold: 1, 2, 3, 4... at 10, 100, 1000, 10000... */
    static int lootingBonus(int kills) {
        return tier(kills);
    }

    /** Whether this kill count drops the mod: 100, 1000, 10000... */
    static boolean isDropKill(int kills) {
        for (long threshold = FIRST_DROP_KILL; threshold <= kills; threshold *= 10) {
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

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        currentKill = null;
        if (event.isCanceled() || event.getEntity() instanceof Player
                || !(event.getSource().getEntity() instanceof ServerPlayer killer) || !isHolding(killer)) return;
        currentKill = new Kill(killer, event.getEntity().getType());
    }

    /**
     * Adds the bonus to the killer's weapon while its kill's loot is rolled, so vanilla loot and mod drops both
     * see it. Looting asked for at any other time, or on any other item, is left alone.
     */
    @SubscribeEvent
    public void onGetEnchantmentLevel(GetEnchantmentLevelEvent event) {
        Kill kill = currentKill;
        if (kill == null || !event.isTargetting(Enchantments.LOOTING)
                || event.getStack() != kill.killer().getMainHandItem()) return;
        int bonus = lootingBonus(kills(kill.killer(), kill.type()));
        if (bonus <= 0) return;
        event.getHolder(Enchantments.LOOTING).ifPresent(looting ->
                event.getEnchantments().set(looting, event.getEnchantments().getLevel(looting) + bonus));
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

    // Drops are the last thing rolled for a kill
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDropsDone(LivingDropsEvent event) {
        currentKill = null;
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        currentKill = null;
    }
}
