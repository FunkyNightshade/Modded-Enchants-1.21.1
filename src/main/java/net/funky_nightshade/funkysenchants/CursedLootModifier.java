package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Gives loot gear a chance to arrive with curse mods locked into random bound slots. */
public final class CursedLootModifier extends LootModifier {
    public static final MapCodec<CursedLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    codecStart(instance).apply(instance, CursedLootModifier::new));


    public CursedLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        // A block broken drops itself, not found loot: a shulker box (gear now) is never cursed by breaking it
        if (context.hasParam(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_STATE)) return generatedLoot;
        RandomSource random = context.getRandom();
        for (ItemStack stack : generatedLoot) {
            // Enchanted gear and the rest each have their own chance of being cursed
            float chance = EnchantmentHelper.hasAnyEnchantments(stack)
                    ? FunkysConfig.CURSING_ENCHANTED_LOOT_GEAR_CHANCE.get() : FunkysConfig.CURSING_LOOT_GEAR_CHANCE.get();
            if (ModdedGear.isCursable(stack) && random.nextFloat() < chance) {
                applyCurses(stack, context.getLevel().registryAccess(), random);
            }
        }
        return generatedLoot;
    }

    static void applyCurses(ItemStack gear, RegistryAccess registryAccess, RandomSource random) {
        var lookup = registryAccess.lookupOrThrow(Registries.ENCHANTMENT);
        var existing = ModdedGear.modKeys(gear);
        List<Holder.Reference<Enchantment>> pool = new ArrayList<>();
        for (ResourceKey<Enchantment> key : ModdedGear.activeCurses()) {
            if (!net.funky_nightshade.funkysenchants.FunkysConfig.isModEnabled(key)) continue;
            // Curse of Affiliation can go on more than once, each time against something new
            if (existing.contains(key) && !(CurseOfAffiliationEffect.isCurse(key) && CurseOfAffiliationEffect.hasRoomFor(gear))) continue;
            lookup.get(key).filter(holder -> ModdedGear.supports(holder, gear)).ifPresent(pool::add);
        }
        Util.shuffle(pool, random);

        // Gear can already carry mods (End loot keeps its enchantments as mods), so curses take random empty
        // slots first and only push out an unbound mod when there's no room, like a Potion of Cursing.
        List<ItemStack> before = ModdedGear.installedMods(gear);
        List<Integer> slots = new ArrayList<>(IntStream.range(0, ModdingBenchMenu.modSlots()).boxed().toList());
        Util.shuffle(slots, random);
        slots.removeIf(slot -> !before.get(slot).isEmpty() && ModdedGear.isSlotBound(gear, slot));
        slots.sort(Comparator.comparing(slot -> !before.get(slot).isEmpty())); // stable, so still random within each group

        int count = Math.min(Math.min(pool.size(), slots.size()), random.nextFloat() < FunkysConfig.CURSING_LOOT_GEAR_SECOND_CURSE_CHANCE.get() ? 2 : 1);
        if (count == 0) return;
        List<ItemStack> after = new ArrayList<>(before);
        for (int i = 0; i < count; i++) {
            ResourceKey<Enchantment> curseKey = pool.get(i).key();
            after.set(slots.get(i), CurseOfAffiliationEffect.isCurse(curseKey)
                    ? CurseOfAffiliationEffect.curseModFor(gear, random) : ModdedGear.curseMod(curseKey));
        }
        ModdingBenchMenu.applyMods(gear, before, after, lookup);
        if (!FunkysConfig.BIND_FOUND_CURSES.get()) return;
        for (int i = 0; i < count; i++) {
            ModdedGear.setSlotBound(gear, slots.get(i), true);
        }
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
