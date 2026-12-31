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
            boolean looting
    ) {
        // The tier chance goes up with Looting; a drop with its own chance doesn't unless it says so
        Drop(String source, SourceType sourceType, ResourceLocation enchantment, float chance) {
            this(source, sourceType, enchantment, chance, chance < 0);
        }
    }

    private final String id;
    private final List<Drop> drops;
    private final float chance;

    protected ModDropTier(String id, float chance, List<Drop> drops) {
        this.id = id;
        this.chance = chance;
        this.drops = List.copyOf(drops);
    }

    protected static Drop mob(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), -1.0F);
    }

    protected static Drop mob(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), chance);
    }

    /** A mob drop with its own chance that Looting still raises. */
    protected static Drop mobLooting(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), chance, true);
    }

    protected static Drop loot(String tablePath, String enchantment) {
        return new Drop(tablePath, SourceType.LOOT_TABLE, ResourceLocation.withDefaultNamespace(enchantment), -1.0F);
    }

    protected static Drop lootMod(String tablePath, String enchantment) {
        return new Drop(tablePath, SourceType.LOOT_TABLE, ResourceLocation.parse(enchantment), -1.0F);
    }

    /** A loot table drop with its own chance. */
    protected static Drop lootMod(String tablePath, String enchantment, float chance) {
        return new Drop(tablePath, SourceType.LOOT_TABLE, ResourceLocation.parse(enchantment), chance);
    }

    /** A mob drop of one of this mod's mods, with its own chance that Looting still raises. */
    protected static Drop mobModLooting(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.parse(enchantment), chance, true);
    }

    protected static Drop mobMod(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.parse(enchantment), -1.0F);
    }

    protected static Drop mobMod(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.parse(enchantment), chance);
    }

    protected static Drop bossMob(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), 0.3333F);
    }

    /** The tier's own chance, from the config. */
    float chance() {
        return switch (id) {
            case "common" -> FunkysConfig.COMMON_CHANCE.get();
            case "epic" -> FunkysConfig.EPIC_CHANCE.get();
            case "legendary" -> FunkysConfig.LEGENDARY_CHANCE.get();
            default -> chance;
        };
    }

    /** The tier's chance for a chest (any loot table under chests/), from the config. */
    float chestChance() {
        return switch (id) {
            case "common" -> FunkysConfig.COMMON_CHEST_CHANCE.get();
            case "epic" -> FunkysConfig.EPIC_CHEST_CHANCE.get();
            case "legendary" -> FunkysConfig.LEGENDARY_CHEST_CHANCE.get();
            default -> chance;
        };
    }

    /** The tier's chance for a fishing catch with no luck, from the config. */
    float fishingChance() {
        return switch (id) {
            case "common" -> FunkysConfig.FISHING_COMMON_CHANCE.get();
            case "epic" -> FunkysConfig.FISHING_EPIC_CHANCE.get();
            case "legendary" -> FunkysConfig.FISHING_LEGENDARY_CHANCE.get();
            default -> chance;
        };
    }

    /** The chance a drop uses: its own if it gives one, otherwise the tier's chest, fishing or other chance. */
    private float chanceFor(Drop drop, boolean chest, boolean fishing) {
        if (drop.chance() >= 0) return drop.chance();
        return chest ? chestChance() : fishing ? fishingChance() : chance();
    }

    /** Whether a loot table source is fishing. */
    private static boolean isFishingSource(Drop drop) {
        return drop.sourceType() == SourceType.LOOT_TABLE && drop.source().contains("gameplay/fishing");
    }

    /**
     * How much luck raises a fishing chance, the way it raises vanilla's treasure: fish, junk and treasure weigh 85,
     * 10 and 5, shifting by -1, -2 and +2 per point of luck, and this is the treasure share against its share at no
     * luck (x2.27 at Luck of the Sea III). Bad luck lowers it, down to nothing.
     */
    static float fishingLuckMultiplier(float luck) {
        if (!FunkysConfig.FISHING_LUCK_RAISES_CHANCE.get()) return 1.0F;
        float treasure = Math.max(0, 5 + 2 * luck);
        float total = Math.max(0, 85 - luck) + Math.max(0, 10 - 2 * luck) + treasure;
        return total <= 0 ? 0 : treasure / total / 0.05F;
    }

    /**
     * Whether a loot table source is a chest, for showing its chance. Sources match by part of a path, so a built-in
     * one such as "abandoned_mineshaft" means chests/abandoned_mineshaft; fishing, bartering, archaeology and mob or
     * block tables aren't chests.
     */
    private static boolean isChestSource(Drop drop) {
        if (drop.sourceType() != SourceType.LOOT_TABLE) return false;
        String source = drop.source();
        return !(source.startsWith("gameplay/") || source.contains("bartering") || source.startsWith("archaeology/")
                || source.startsWith("entities/") || source.startsWith("blocks/") || source.startsWith("equipment/")
                || source.startsWith("shearing/") || source.startsWith("spawners/") || source.startsWith("pots/")
                || source.startsWith("dispensers/"));
    }

    /** The drop sources the config lists for this tier (its built-in ones until a config is loaded). */
    private List<Drop> configuredDrops() {
        return switch (id) {
            case "common" -> FunkysConfig.COMMON_SOURCES.get();
            case "epic" -> FunkysConfig.EPIC_SOURCES.get();
            case "legendary" -> FunkysConfig.LEGENDARY_SOURCES.get();
            default -> drops;
        };
    }

    /** Which tier an extra source belongs to: its mod's configured rarity, or the other mods' default. */
    private static String extraTier(Drop drop) {
        ModRarity rarity = ModRarity.configured(net.minecraft.resources.ResourceKey.create(Registries.ENCHANTMENT,
                drop.enchantment()));
        if (rarity == null) rarity = FunkysConfig.otherModsRarity();
        return rarity == ModRarity.LEGENDARY ? "legendary" : rarity == ModRarity.EPIC ? "epic" : "common";
    }

    /** A tier's built-in drops as the config writes them, for its defaults. */
    static List<String> configDefaults(ModDropTier tier) {
        return tier.drops.stream().map(ModDropTier::writeDrop).toList();
    }

    /** "<mob|loot> <where> <mod> [chance] [looting|no_looting]" */
    static String writeDrop(Drop drop) {
        StringBuilder out = new StringBuilder(drop.sourceType() == SourceType.MOB ? "mob " : "loot ")
                .append(drop.source()).append(' ').append(drop.enchantment());
        if (drop.chance() >= 0) out.append(' ').append(drop.chance());
        // A tier-chance drop goes up with Looting unless it says otherwise, and its own chance doesn't unless it says so
        if (drop.chance() >= 0 && drop.looting()) out.append(" looting");
        if (drop.chance() < 0 && !drop.looting()) out.append(" no_looting");
        return out.toString();
    }

    static Drop parseDrop(String text) {
        String[] parts = text.split("\\s+");
        if (parts.length < 3) throw new IllegalArgumentException("needs <mob|loot> <where> <mod>");
        SourceType type = switch (parts[0]) {
            case "mob" -> SourceType.MOB;
            case "loot" -> SourceType.LOOT_TABLE;
            default -> throw new IllegalArgumentException("starts with mob or loot, not " + parts[0]);
        };
        ResourceLocation enchantment = FunkysConfig.id(parts[2]);
        float chance = -1.0F;
        Boolean looting = null;
        SpecialModType special = null;
        for (int i = 3; i < parts.length; i++) {
            String part = parts[i];
            if (part.equals("looting")) looting = true;
            else if (part.equals("no_looting")) looting = false;
            else if (part.startsWith("special=")) {
                String wanted = part.substring("special=".length());
                special = java.util.Arrays.stream(SpecialModType.values()).filter(t -> t.id().equals(wanted)).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("no special mod " + wanted));
            } else chance = Float.parseFloat(part);
        }
        // Older configs marked some mods as special ("special=berserkers_edge"), Berserker's Edge and Lucky Lure on
        // Sharpness and Lure: such a line means a mod of that one's enchantment
        if (special != null) enchantment = special.enchantmentKey().location();
        return new Drop(parts[1], type, enchantment, chance, looting != null ? looting : chance < 0);
    }

    /** The tier's name: common, epic or legendary, as data files and JEI refer to it. */
    String id() {
        return id;
    }

    /** The drops the config gives this tier, plus any added by data packs (see {@link ModDropTableManager}). */
    List<Drop> drops() {
        List<Drop> all = new ArrayList<>(configuredDrops());
        all.addAll(ModDropTableManager.extraDrops(id));
        // The config's extra sources, each in the tier of its mod's rarity
        for (Drop drop : FunkysConfig.EXTRA_SOURCES.get()) {
            if (extraTier(drop).equals(id)) all.add(drop);
        }
        // Mods switched off in the config never drop
        all.removeIf(drop -> !FunkysConfig.isModEnabled(drop.enchantment()));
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
            boolean fishing = isFishingSource(drop);
            float dropChance = chanceFor(drop, isChestSource(drop), fishing);
            boolean mob = drop.sourceType() == SourceType.MOB;
            String note = mob && drop.looting() ? "looting"
                    : fishing && drop.chance() < 0 && FunkysConfig.FISHING_LUCK_RAISES_CHANCE.get() ? "fishing_luck" : null;
            ModDropInfo info = new ModDropInfo(mob, drop.source(), stack, dropChance, tier, note);
            // A mod listed twice for one source rolls once, at the best chance
            entries.merge(drop.source() + "|" + drop.enchantment(), info,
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
        return drops().stream().anyMatch(drop -> drop.enchantment().equals(mod.enchantment().location()));
    }

    public List<ItemStack> roll(LootContext context) {
        float lootingMultiplier = 1.0F + FunkysConfig.DROPS_LOOTING_BONUS_PER_LEVEL.get() * lootingLevel(context);
        boolean chest = context.getQueriedLootTableId().getPath().startsWith("chests/");
        boolean fishing = context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing");
        // Luck raises fishing's tier chances as it does vanilla treasure (a drop with its own chance keeps it)
        float luckMultiplier = fishing ? fishingLuckMultiplier(context.getLuck()) : 1.0F;
        var available = drops().stream()
                .filter(drop -> matches(drop, context))
                .collect(java.util.stream.Collectors.toMap(
                        Drop::enchantment,
                        drop -> chanceFor(drop, chest, fishing)
                                * (drop.looting() ? lootingMultiplier : 1.0F)
                                * (drop.chance() < 0 ? luckMultiplier : 1.0F),
                        Math::max));

        List<ItemStack> result = new ArrayList<>();
        for (var entry : available.entrySet()) {
            if (context.getRandom().nextFloat() >= entry.getValue()) continue;
            ResourceLocation enchantment = entry.getKey();
            ItemStack stack = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
            var key = net.minecraft.resources.ResourceKey.create(Registries.ENCHANTMENT, enchantment);
            stack.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(key, 1));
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
