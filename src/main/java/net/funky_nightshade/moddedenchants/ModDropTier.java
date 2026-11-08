package net.funky_nightshade.moddedenchants;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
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
            SpecialModType specialMod
    ) {}
    private record ModDrop(ResourceLocation enchantment, SpecialModType specialMod) {}

    private final List<Drop> drops;
    private final float chance;

    protected ModDropTier(float chance, List<Drop> drops) {
        this.chance = chance;
        this.drops = List.copyOf(drops);
    }

    protected static Drop mob(String entity, String enchantment) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), -1.0F, null);
    }

    protected static Drop mob(String entity, String enchantment, float chance) {
        return new Drop(entity, SourceType.MOB, ResourceLocation.withDefaultNamespace(enchantment), chance, null);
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

    boolean contains(ItemStack modStack) {
        EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return false;
        SpecialModType special = modStack.get(ModdedEnchants.SPECIAL_MOD.get());
        // Custom special mods are the only form of their enchantment, and some drops leave the special type unset
        return drops.stream().anyMatch(drop -> drop.enchantment().equals(mod.enchantment().location())
                && (special == drop.specialMod() || special != null && special.hasCustomEnchantment()));
    }

    public List<ItemStack> roll(LootContext context) {
        var available = drops.stream()
                .filter(drop -> matches(drop, context))
                .collect(java.util.stream.Collectors.toMap(
                        drop -> new ModDrop(drop.enchantment(), drop.specialMod()),
                        drop -> drop.chance() < 0 ? chance : drop.chance(),
                        Math::max));

        List<ItemStack> result = new ArrayList<>();
        for (var entry : available.entrySet()) {
            if (context.getRandom().nextFloat() >= entry.getValue()) continue;
            ModDrop modDrop = entry.getKey();
            ResourceLocation enchantment = modDrop.enchantment();
            ItemStack stack = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
            var key = net.minecraft.resources.ResourceKey.create(Registries.ENCHANTMENT, enchantment);
            stack.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(key, 1));
            if (modDrop.specialMod() != null) stack.set(ModdedEnchants.SPECIAL_MOD.get(), modDrop.specialMod());
            result.add(stack);
        }
        return result;
    }

    private static boolean matches(Drop drop, LootContext context) {
        if (drop.sourceType() == SourceType.MOB) {
            Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
            // Blocks a mob breaks or explodes also roll loot with that mob as the entity, so only count its death loot
            if (!(entity instanceof LivingEntity living)
                    || !living.getLootTable().location().equals(context.getQueriedLootTableId())) return false;
            ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            if (entityId == null || !entityId.getPath().equals(drop.source())) return false;
            return !drop.source().equals("magma_cube")
                    || entity instanceof Slime slime && slime.getSize() > 2;
        }

        return context.getQueriedLootTableId().getPath().contains(drop.source());
    }
}
