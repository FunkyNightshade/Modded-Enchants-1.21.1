package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchMenu;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Gives loot gear a chance to arrive with curse mods locked into random bound slots. */
public final class CursedLootModifier extends LootModifier {
    public static final MapCodec<CursedLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    codecStart(instance).apply(instance, CursedLootModifier::new));

    private static final float CURSED_CHANCE = 0.50F;
    private static final float SECOND_CURSE_CHANCE = 0.05F; // of the gear that is already cursed

    public CursedLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        RandomSource random = context.getRandom();
        for (ItemStack stack : generatedLoot) {
            if (ModdedGear.isCursable(stack) && random.nextFloat() < CURSED_CHANCE) {
                applyCurses(stack, context.getLevel().registryAccess(), random);
            }
        }
        return generatedLoot;
    }

    static void applyCurses(ItemStack gear, RegistryAccess registryAccess, RandomSource random) {
        var lookup = registryAccess.lookupOrThrow(Registries.ENCHANTMENT);
        List<Holder.Reference<Enchantment>> pool = new ArrayList<>();
        for (ResourceKey<Enchantment> key : ModdedGear.CURSES) {
            lookup.get(key).filter(holder -> holder.value().isSupportedItem(gear)).ifPresent(pool::add);
        }
        Util.shuffle(pool, random);

        List<Integer> slots = new ArrayList<>(IntStream.range(0, ModdingBenchMenu.MOD_SLOTS).boxed().toList());
        Util.shuffle(slots, random);

        int count = Math.min(pool.size(), random.nextFloat() < SECOND_CURSE_CHANCE ? 2 : 1);
        NonNullList<ItemStack> mods = NonNullList.withSize(ModdingBenchMenu.MOD_SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < count; i++) {
            Holder.Reference<Enchantment> curse = pool.get(i);
            mods.set(slots.get(i), ModdedGear.curseMod(curse.key()));
            ModdedGear.setSlotBound(gear, slots.get(i), true);
            EnchantmentHelper.updateEnchantments(gear, mutable -> mutable.set(curse, 1));
        }
        if (count > 0) gear.set(ModdedEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(mods));
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
