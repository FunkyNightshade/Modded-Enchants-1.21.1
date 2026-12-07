package net.funky_nightshade.funkysenchants;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.ArrayList;
import java.util.List;

abstract class ModDropTier {
    protected enum SourceType {
        MOB,
        LOOT_TABLE
    }

    protected record Drop(
            String source,
            SourceType sourceType,
            ResourceLocation enchantment,
            float chance,
            SpecialModType specialMod,
            boolean looting
    ) {
        // The tier chance goes up with Looting; a drop with its own chance doesn't unless it says so
        Drop(String source, SourceType sourceType, ResourceLocation enchantment, float chance, SpecialModType specialMod) {
            this(source, sourceType, enchantment, chance, specialMod, chance < 0);
        }
    }
    private record ModDrop(ResourceLocation enchantment, SpecialModType specialMod) {}

    /**
     * Each level of Looting adds this share of the tier's base chance, like vanilla's rare zombie drops
     * (2.5% + 1% per level). Drops with their own chance, such as bosses, don't get it.
     */
    static final float LOOTING_BONUS_PER_LEVEL = 0.4F;

    private final String id;
    private final List<Drop> drops;
    private final float chance;

    protected ModDropTier(String id, float chance, List<Drop> drops) {
        this.id = id;
        this.chance = chance;
        this.drops = List.copyOf(drops);
    }

    protected static Drop mob(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), -1.0F, null);
    }

    protected static Drop mob(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), chance, null);
    }

    /** A mob drop with its own chance that Looting still raises. */
    protected static Drop mobLooting(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), chance, null, true);
    }

    protected static Drop loot(String tablePath, String enchantment) {
        return new Drop(tablePath, SourceType.LOOT_TABLE, ResourceLocation.withDefaultNamespace(enchantment), -1.0F, null);
    }

    protected static Drop lootMod(String tablePath, String enchantment) {
        return new Drop(tablePath, SourceType.LOOT_TABLE, ResourceLocation.parse(enchantment), -1.0F, null);
    }

    protected static Drop mobMod(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.parse(enchantment), -1.0F, null);
    }

    protected static Drop mobMod(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.parse(enchantment), chance, null);
    }

    protected static Drop bossMob(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), 0.3333F, null);
    }

    protected static Drop specialMob(
            String entity,
            String enchantment,
            SpecialModType specialMod,
            float chance
    ) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), chance, specialMod);
    }

    /** A special mod from a loot table, at the tier's chance. */
    protected static Drop specialLoot(String tablePath, String enchantment, SpecialModType specialMod) {
        return new Drop(tablePath, SourceType.LOOT_TABLE, ResourceLocation.withDefaultNamespace(enchantment), -1.0F,
                specialMod);
    }

    protected static Drop specialMobMod(
            String entity,
            String enchantment,
            SpecialModType specialMod,
            float chance
    ) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.parse(enchantment), chance, specialMod);
    }

    float chance() {
        return chance;
    }

    /** The tier's name: common, epic or legendary, as data files and JEI refer to it. */
    String id() {
        return id;
    }

    /** The drops built into this tier, plus any added by data packs (see {@link ModDropTableManager}). */
    List<Drop> drops() {
        List<Drop> extra = ModDropTableManager.extraDrops(id);
        if (extra.isEmpty()) return drops;
        List<Drop> all = new ArrayList<>(drops);
        all.addAll(extra);
        return all;
    }

    /** Whether any drop in this tier gives this enchantment. */
    boolean dropsEnchantment(ResourceLocation enchantment) {
        return drops().stream().anyMatch(drop -> drop.enchantment().equals(enchantment));
    }

    /** Every drop in this tier as JEI shows it: one entry per source and mod, at the chance {@link #roll} uses. */
    List<ModDropInfo> describe() {
        String tier = id;
        java.util.Map<String, ModDropInfo> entries = new java.util.LinkedHashMap<>();
        for (Drop drop : drops()) {
            ItemStack stack = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
            var key = net.minecraft.resources.ResourceKey.create(Registries.ENCHANTMENT, drop.enchantment());
            stack.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(key, 1));
            if (drop.specialMod() != null) stack.set(FunkysEnchants.SPECIAL_MOD.get(), drop.specialMod());
            float dropChance = drop.chance() < 0 ? chance : drop.chance();
            boolean mob = drop.sourceType() == SourceType.MOB;
            String note = mob && drop.looting() ? "looting" : null;
            ModDropInfo info = new ModDropInfo(mob, drop.source(), stack, dropChance, tier, note);
            // A mod listed twice for one source rolls once, at the best chance
            entries.merge(drop.source() + "|" + drop.enchantment() + "|" + drop.specialMod(), info,
                    (a, b) -> a.chance() >= b.chance() ? a : b);
        }
        return List.copyOf(entries.values());
    }

    /** Enchantments this tier drops from loot tables whose path contains this text, such as "fishing". */
    List<ResourceLocation> lootTableEnchantments(String tableFragment) {
        return drops().stream()
                .filter(drop -> drop.sourceType() == SourceType.LOOT_TABLE && drop.source().contains(tableFragment))
                .map(Drop::enchantment)
                .toList();
    }

    boolean contains(ItemStack modStack) {
        EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null) return false;
        SpecialModType special = modStack.get(FunkysEnchants.SPECIAL_MOD.get());
        // Custom special mods are the only form of their enchantment, and some drops leave the special type unset
        return drops().stream().anyMatch(drop -> drop.enchantment().equals(mod.enchantment().location())
                && (special == drop.specialMod() || special != null && special.hasCustomEnchantment()));
    }

    public List<ItemStack> roll(LootContext context) {
        float lootingMultiplier = 1.0F + LOOTING_BONUS_PER_LEVEL * lootingLevel(context);
        var available = drops().stream()
                .filter(drop -> matches(drop, context))
                .collect(java.util.stream.Collectors.toMap(
                        drop -> new ModDrop(drop.enchantment(), drop.specialMod()),
                        drop -> (drop.chance() < 0 ? chance : drop.chance())
                                * (drop.looting() ? lootingMultiplier : 1.0F),
                        Math::max));

        List<ItemStack> result = new ArrayList<>();
        for (var entry : available.entrySet()) {
            if (context.getRandom().nextFloat() >= entry.getValue()) continue;
            ModDrop modDrop = entry.getKey();
            ResourceLocation enchantment = modDrop.enchantment();
            ItemStack stack = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
            var key = net.minecraft.resources.ResourceKey.create(Registries.ENCHANTMENT, enchantment);
            stack.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(key, 1));
            if (modDrop.specialMod() != null) stack.set(FunkysEnchants.SPECIAL_MOD.get(), modDrop.specialMod());
            result.add(stack);
        }
        return result;
    }

    /** The Looting level of whoever made the kill, or 0 for chests, bartering and kills with no attacker. */
    private static int lootingLevel(LootContext context) {
        if (!(context.getParamOrNull(LootContextParams.ATTACKING_ENTITY) instanceof LivingEntity attacker)) return 0;
        var looting = context.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .get(Enchantments.LOOTING);
        return looting.map(holder -> EnchantmentHelper.getEnchantmentLevel(holder, attacker)).orElse(0);
    }

    private static boolean matches(Drop drop, LootContext context) {
        if (drop.sourceType() == SourceType.MOB) {
            Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
            // Blocks a mob breaks or explodes also roll loot with that mob as the entity, so only count its death loot
            if (!(entity instanceof LivingEntity living)
                    || !living.getLootTable().location().equals(context.getQueriedLootTableId())) return false;
            ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            // Built-in sources are vanilla mob paths; data pack sources may give a full id
            String wanted = drop.source();
            return entityId != null && (wanted.contains(":") ? entityId.toString().equals(wanted)
                    : entityId.getPath().equals(wanted));
        }

        return context.getQueriedLootTableId().getPath().contains(drop.source());
    }
}
