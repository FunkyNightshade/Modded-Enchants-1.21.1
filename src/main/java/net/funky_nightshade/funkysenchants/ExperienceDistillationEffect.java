package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.CompositeEntryBase;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Experience Distillation (epic, weapons, pickaxes and fishing rods; not with Mending): each item a mob killed with the weapon would drop becomes
 * experience instead: 1 for each item, or {@link #RARE_XP} for a rare drop. A stack of three counts as three items.
 * The mob's own experience drops as usual. Dismemberment's extra drops from severed parts are distilled the same way
 * where they land (see {@link DismembermentEffect}). Bosses are left alone.
 * <p>
 * A rare drop is one the mob's loot table only gives by chance: from a pool or entry with a random chance on it, like
 * a zombie's iron ingot or a wither skeleton's skull. Mods (and tainted mods) and a severed head's mob head count as
 * rare too.
 * <p>
 * Runs late, so the other mods' changes to the drops come first, but before Stowing, which would otherwise take the
 * items into the inventory.
 */
public final class ExperienceDistillationEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "experience_distillation"));

    /** Each loot table's rare drops, worked out once. A data pack reload makes new tables, so old ones drop out. */
    private static final Map<LootTable, Set<Item>> RARE_DROPS = new WeakHashMap<>();

    ExperienceDistillationEffect() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onLivingDrops(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || !distills(victim, event.getSource())) return;
        Set<Item> rare = rareDrops(level, victim);
        var iterator = event.getDrops().iterator();
        while (iterator.hasNext()) {
            ItemEntity drop = iterator.next();
            ItemStack stack = drop.getItem();
            if (stack.isEmpty()) continue;
            award(level, drop.position(), stack, isMod(stack) || rare.contains(stack.getItem()));
            iterator.remove();
        }
    }

    /**
     * Ores mined with an Experience Distillation pickaxe: each item they'd drop becomes experience instead, rare for
     * diamond, emerald and ancient debris. The ore's own experience still drops. Runs before Stowing.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onBlockDrops(BlockDropsEvent event) {
        if (!event.getState().is(Tags.Blocks.ORES) || !(event.getBreaker() instanceof ServerPlayer)) return;
        ItemStack tool = event.getTool();
        if (tool.isEmpty() || ModdedGear.netLevel(tool, KEY) <= 0) return;
        var state = event.getState();
        boolean rare = state.is(Tags.Blocks.ORES_DIAMOND) || state.is(Tags.Blocks.ORES_EMERALD)
                || state.is(Tags.Blocks.ORES_NETHERITE_SCRAP);
        ServerLevel level = event.getLevel();
        var iterator = event.getDrops().iterator();
        while (iterator.hasNext()) {
            ItemEntity drop = iterator.next();
            ItemStack stack = drop.getItem();
            if (stack.isEmpty()) continue;
            award(level, drop.position(), stack, rare || isMod(stack));
            iterator.remove();
        }
    }

    /**
     * Fishing with an Experience Distillation rod: each item caught becomes experience instead, rare for treasure (and
     * mods). The catch's own experience still drops. Incompatible with Live Reel. Runs late, so other mods see the
     * catch first.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onItemFished(net.neoforged.neoforge.event.entity.player.ItemFishedEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)) return;
        ItemStack rod = LiveReelEffect.rod(player);
        if (rod.isEmpty() || ModdedGear.netLevel(rod, KEY) <= 0) return;
        event.setCanceled(true);
        distillCatch(level, player, event.getDrops());
        LiveReelEffect.catchRewards(level, player, rod, event.getHookEntity(), event.getDrops());
    }


    /** Turns caught items into experience at the player, rare for treasure and mods. */
    private static void distillCatch(ServerLevel level, ServerPlayer player, List<ItemStack> caught) {
        Set<Item> treasure = fishingTreasure(level);
        for (ItemStack stack : caught) {
            if (stack.isEmpty()) continue;
            // A fishing rod or boots is treasure only when enchanted: plain ones are junk
            boolean rare = isMod(stack) || treasure.contains(stack.getItem())
                    && (!stack.is(LiveReelEffect.FISHING_JUNK) || stack.isEnchanted());
            award(level, player.position().add(0, 0.5, 0), stack, rare);
        }
    }

    /** Every item fishing's treasure table can give. */
    private static Set<Item> fishingTreasure(ServerLevel level) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.FISHING_TREASURE);
        synchronized (FISHING_TREASURE) {
            return FISHING_TREASURE.computeIfAbsent(table, t -> {
                Set<Item> items = new HashSet<>();
                for (LootPool pool : t.pools) for (LootPoolEntryContainer entry : pool.entries) collect(entry, false, items, items);
                return Set.copyOf(items);
            });
        }
    }

    private static final Map<LootTable, Set<Item>> FISHING_TREASURE = new WeakHashMap<>();

    /** Whether this kill was made with an Experience Distillation weapon by a player (not of a player or a boss). */
    static boolean distills(LivingEntity victim, DamageSource source) {
        if (victim instanceof Player || victim.getType().is(Tags.EntityTypes.BOSSES)
                || !(source.getEntity() instanceof ServerPlayer player)) return false;
        // The weapon the kill was made with: the bow or crossbow for an arrow, otherwise what's in hand
        ItemStack weapon = source.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) weapon = player.getMainHandItem();
        return ModdedGear.netLevel(weapon, KEY) > 0;
    }

    /**
     * Distills drops that never went through the kill's drop list (Dismemberment's): every item becomes experience
     * where they'd have dropped. {@code alwaysRare} counts every one of them as rare (a severed head's mob head).
     */
    static void distill(ServerLevel level, LivingEntity victim, Vec3 at, List<ItemStack> drops, boolean alwaysRare) {
        Set<Item> rare = alwaysRare ? Set.of() : rareDrops(level, victim);
        for (ItemStack stack : drops) {
            if (stack.isEmpty()) continue;
            award(level, at, stack, alwaysRare || isMod(stack) || rare.contains(stack.getItem()));
        }
    }

    /** One orb per item, worth {@link #RARE_XP} for a rare drop and {@link #COMMON_XP} otherwise. */
    private static void award(ServerLevel level, Vec3 at, ItemStack stack, boolean rare) {
        int xp = rare ? FunkysConfig.TUNING_EXPERIENCE_DISTILLATION_RARE_XP.get() : FunkysConfig.TUNING_EXPERIENCE_DISTILLATION_COMMON_XP.get();
        for (int i = 0; i < stack.getCount(); i++) {
            level.addFreshEntity(new ExperienceOrb(level, at.x, at.y, at.z, xp));
        }
    }

    /** Mods are among the rarest things a mob drops, so they count as rare. */
    private static boolean isMod(ItemStack stack) {
        return stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) || stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || ModBooks.isModBook(stack);
    }

    // ---------------------------------------------------------------- rare drops

    /** The items the mob's loot table only drops by chance (and never without one). */
    static Set<Item> rareDrops(ServerLevel level, LivingEntity victim) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(victim.getLootTable());
        synchronized (RARE_DROPS) {
            return RARE_DROPS.computeIfAbsent(table, ExperienceDistillationEffect::findRareDrops);
        }
    }

    private static Set<Item> findRareDrops(LootTable table) {
        Set<Item> byChance = new HashSet<>();
        Set<Item> always = new HashSet<>();
        for (LootPool pool : table.pools) {
            boolean chance = hasChance(pool.conditions);
            for (LootPoolEntryContainer entry : pool.entries) collect(entry, chance, byChance, always);
        }
        byChance.removeAll(always);
        return Set.copyOf(byChance);
    }

    private static void collect(LootPoolEntryContainer entry, boolean chance, Set<Item> byChance, Set<Item> always) {
        boolean entryChance = chance || hasChance(entry.conditions);
        if (entry instanceof LootItem item) {
            (entryChance ? byChance : always).add(item.item.value());
        } else if (entry instanceof CompositeEntryBase composite) {
            for (LootPoolEntryContainer child : composite.children) collect(child, entryChance, byChance, always);
        }
    }

    private static boolean hasChance(List<LootItemCondition> conditions) {
        for (LootItemCondition condition : conditions) {
            var type = condition.getType();
            if (type == LootItemConditions.RANDOM_CHANCE || type == LootItemConditions.RANDOM_CHANCE_WITH_ENCHANTED_BONUS) {
                return true;
            }
        }
        return false;
    }
}
