package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.enchantment.Enchantment;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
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
        // End loot (end city and end ship armor and tools) keeps all its enchantments, and loot anywhere keeps the
        // ones other mods add. Kept enchantments are installed as bound mods: they came with the item and stay on it.
        // Matched by loot table so chests placed with commands work anywhere, plus anything else rolled in the End.
        // This runs before the cursed loot modifier, which then binds its curses around them.
        boolean keepAll = context.getQueriedLootTableId().equals(END_CITY_TREASURE)
                || context.getLevel().dimension() == Level.END;
        var lookup = context.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        boolean fishing = context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing");
        for (ItemStack stack : generatedLoot) {
            if (!ModdedGear.hasUnmoddedEnchantments(stack)) continue;
            if (fishing && stack.isDamageableItem()) replaceWithFishingEnchantment(stack, lookup, context.getRandom());
            if (stack.isDamageableItem()) {
                // A fished item's enchantment was picked above, so it's kept and bound
                ModdedGear.installUnmoddedEnchantments(stack, lookup, true,
                        keepAll || fishing ? key -> true : ModdedGear::isForeign);
            }
            // Whatever wasn't kept comes off
            var leftover = ModdedGear.unmoddedEnchantments(stack).keySet();
            if (!leftover.isEmpty()) {
                EnchantmentHelper.updateEnchantments(stack, enchantments -> enchantments.removeIf(leftover::contains));
            }
        }
        return generatedLoot;
    }

    /**
     * Enchanted fishing loot (the treasure bow and rod) trades vanilla's enchantments for one at level 1 from the
     * fishing mod drops that fits it, such as Lure or Luck of the Sea on a rod. Gear none of them fit, like the
     * bow, comes up unenchanted.
     */
    private static void replaceWithFishingEnchantment(
            ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup, RandomSource random) {
        List<Holder.Reference<Enchantment>> fitting = ModDropTiers.ALL.stream()
                .flatMap(tier -> tier.lootTableEnchantments("fishing").stream())
                .distinct()
                .map(id -> lookup.get(ResourceKey.create(Registries.ENCHANTMENT, id)))
                .flatMap(Optional::stream)
                .filter(holder -> ModdedGear.supports(holder, stack))
                .toList();
        EnchantmentHelper.updateEnchantments(stack, enchantments -> {
            enchantments.removeIf(holder -> true);
            if (!fitting.isEmpty()) enchantments.set(fitting.get(random.nextInt(fitting.size())), 1);
        });
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
