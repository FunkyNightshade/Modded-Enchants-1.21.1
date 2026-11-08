package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

public class RemoveEnchantedBooksLootModifier extends LootModifier {
    private static final ResourceLocation END_CITY_TREASURE =
            ResourceLocation.withDefaultNamespace("chests/end_city_treasure");

    public static final MapCodec<RemoveEnchantedBooksLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    codecStart(instance).apply(instance, RemoveEnchantedBooksLootModifier::new));

    public RemoveEnchantedBooksLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        generatedLoot.removeIf(stack -> stack.is(Items.ENCHANTED_BOOK));
        // End loot (end city and end ship armor and tools) keeps its vanilla enchantments, installed as mods.
        // Matched by loot table so chests placed with commands work anywhere, plus anything else rolled in the End.
        // This runs before the cursed loot modifier, which then binds its curses around them.
        boolean keepEnchantments = context.getQueriedLootTableId().equals(END_CITY_TREASURE)
                || context.getLevel().dimension() == Level.END;
        var lookup = context.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (ItemStack stack : generatedLoot) {
            if (!ModdedGear.hasUnmoddedEnchantments(stack)) continue;
            if (keepEnchantments &&stack.isDamageableItem()) {
                ModdedGear.installUnmoddedEnchantments(stack, lookup);
            } else {
                stack.set(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            }
        }
        return generatedLoot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
