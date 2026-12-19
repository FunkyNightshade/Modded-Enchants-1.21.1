package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Takes enchanted books out of all loot, and turns enchanted gear's enchantments (vanilla or any mod's) into bound
 * mods: they came with the item and stay on it, unless an Unbinding Compound unbinds them at a modding bench. They never
 * drain more than its mod points; 5% of it comes upgraded to 40, and each slot has a 5% chance (10% in the End) of a drain reducer,
 * which the strongest enchantments go into first. This runs
 * before the cursed loot modifier, which then always curses that gear, around the bound mods.
 */
public class RemoveEnchantedBooksLootModifier extends LootModifier {
    /** Enchanted loot that comes already upgraded to {@link ModPointSystem#UPGRADED_CAPACITY} mod points. */
    private static final float UPGRADED_CHANCE = 0.05F;
    /** Each of its slots' chance to come with a drain reducer. */
    private static final float DRAIN_REDUCER_CHANCE = 0.05F;
    /** Each slot's drain reducer chance for End loot: end city chests, and anything else rolled in the End. */
    private static final float END_CHANCE = 0.10F;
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
        if (FunkysConfig.BOOKS_IN_LOOT.get()) {
            // Books stay as their mods (books themselves while mods are books), one holding several enchantments
            // split into a mod for each. Blank ones go.
            ObjectArrayList<ItemStack> split = new ObjectArrayList<>();
            for (ItemStack stack : generatedLoot) {
                List<ItemStack> parts = ModBooks.split(stack, context.getLevel().registryAccess());
                if (parts.isEmpty()) split.add(ModBooks.leftoverBookAsMod(stack));
                else split.addAll(parts);
            }
            generatedLoot.clear();
            generatedLoot.addAll(split);
            generatedLoot.removeIf(stack -> stack.is(Items.ENCHANTED_BOOK) && !ModBooks.isModBook(stack)
                    && !ModBooks.isVanillaBook(stack));
        } else {
            generatedLoot.removeIf(stack -> stack.is(Items.ENCHANTED_BOOK));
        }
        var lookup = context.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        boolean end = context.getQueriedLootTableId().equals(END_CITY_TREASURE)
                || context.getLevel().dimension() == net.minecraft.world.level.Level.END;
        float upgradedChance = UPGRADED_CHANCE;
        float reducerChance = end ? END_CHANCE : DRAIN_REDUCER_CHANCE;
        for (ItemStack stack : generatedLoot) {
            if (!ModdedGear.hasUnmoddedEnchantments(stack) || ModBooks.isModBook(stack)
                    || ModBooks.isVanillaBook(stack)) continue;
            // Enchanted items that take no mods keep their enchantments, if they're allowed
            if (!ModdedGear.isModdable(stack) && FunkysConfig.ALLOW_UNMODDABLE_ENCHANTED_ITEMS.get()) continue;
            if (stack.isDamageableItem() && ModdedGear.isModdable(stack)) {
                RandomSource random = context.getRandom();
                if (random.nextFloat() < upgradedChance) {
                    stack.set(FunkysEnchants.MOD_POINT_CAPACITY.get(), ModPointSystem.UPGRADED_CAPACITY);
                }
                for (int slot = 0; slot < ModdingBenchMenu.modSlots(); slot++) {
                    if (random.nextFloat() < reducerChance) ModPointSystem.setSlotReductions(stack, slot, 1);
                }
                if (FunkysConfig.LOOT_ENCHANTMENTS_WITHIN_MOD_POINTS.get()) {
                    installWithinCapacity(stack, lookup, random);
                } else {
                    ModdedGear.installUnmoddedEnchantments(stack, lookup, FunkysConfig.BIND_FOUND_ENCHANTMENTS.get(),
                            key -> true);
                }
            }
            // What couldn't become a mod (no free slot, or an item that takes no mods) comes off
            var leftover = ModdedGear.unmoddedEnchantments(stack).keySet();
            if (!leftover.isEmpty()) {
                EnchantmentHelper.updateEnchantments(stack, enchantments -> enchantments.removeIf(leftover::contains));
            }
        }
        return generatedLoot;
    }

    /**
     * Installs the loot's enchantments as bound mods without going over its mod points. The most draining go first,
     * into the slots with a drain reducer, and otherwise into random slots; one that doesn't fit drops a level at a time until it does, and comes off
     * if even level 1 won't fit (doApply then takes it off the item).
     */
    private static void installWithinCapacity(ItemStack gear, HolderLookup.RegistryLookup<Enchantment> lookup,
                                              RandomSource random) {
        List<ItemStack> before = ModdedGear.installedMods(gear);
        List<ItemStack> after = new ArrayList<>(before);
        // Empty slots in a random order, the drain-reduced ones first (the sort keeps the shuffle within each group)
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < after.size(); slot++) {
            if (after.get(slot).isEmpty()) slots.add(slot);
        }
        net.minecraft.Util.shuffle(slots, random);
        slots.sort(Comparator.comparingInt(slot -> -ModPointSystem.slotReductions(gear, slot)));

        List<Map.Entry<Holder<Enchantment>, Integer>> enchantments =
                new ArrayList<>(ModdedGear.unmoddedEnchantments(gear).entrySet());
        enchantments.sort(Comparator.comparingInt((Map.Entry<Holder<Enchantment>, Integer> entry) ->
                entry.getKey().unwrapKey().map(key -> ModPointSystem.drain(key, entry.getValue())).orElse(0)).reversed());

        int capacity = ModPointSystem.capacity(gear);
        int used = ModPointSystem.installedDrain(gear);
        List<Integer> bound = new ArrayList<>();
        boolean installed = false;
        for (var entry : enchantments) {
            if (slots.isEmpty()) break;
            ResourceKey<Enchantment> key = entry.getKey().unwrapKey().orElse(null);
            if (key == null) continue;
            int slot = slots.getFirst();
            int reductions = ModPointSystem.slotReductions(gear, slot);
            for (int level = entry.getValue(); level >= 1; level--) {
                ItemStack mod = ModdedGear.modFor(key, level);
                int drain = ModPointSystem.drain(mod, reductions);
                if (used + drain > capacity) continue;
                after.set(slot, mod);
                used += drain;
                // Curses and the rest are bound as the config says
                if (ModdedGear.isCurse(key) ? FunkysConfig.BIND_FOUND_CURSES.get()
                        : FunkysConfig.BIND_FOUND_ENCHANTMENTS.get()) bound.add(slot);
                installed = true;
                slots.removeFirst();
                break;
            }
        }
        if (!installed) return;
        ModdingBenchMenu.applyMods(gear, before, after, lookup);
        bound.forEach(slot -> ModdedGear.setSlotBound(gear, slot, true));
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
