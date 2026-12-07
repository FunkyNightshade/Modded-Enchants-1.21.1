package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;

/**
 * Mod Capacity Upgrade + any gear that can hold mods + Reducing Catalyst in a Smithing Table: the gear's mod point
 * capacity goes up to {@link ModPointSystem#UPGRADED_CAPACITY}. One recipe covers every piece of gear, other mods'
 * included, where a recipe file per item could only cover the items it named.
 */
public final class GearCapacityUpgradeRecipe implements SmithingRecipe {
    public static final GearCapacityUpgradeRecipe INSTANCE = new GearCapacityUpgradeRecipe();
    public static final RecipeSerializer<GearCapacityUpgradeRecipe> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<GearCapacityUpgradeRecipe> codec = MapCodec.unit(INSTANCE);
        private final StreamCodec<RegistryFriendlyByteBuf, GearCapacityUpgradeRecipe> streamCodec =
                StreamCodec.<ByteBuf, GearCapacityUpgradeRecipe>unit(INSTANCE).cast();

        @Override
        public MapCodec<GearCapacityUpgradeRecipe> codec() {
            return codec;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, GearCapacityUpgradeRecipe> streamCodec() {
            return streamCodec;
        }
    };

    private GearCapacityUpgradeRecipe() {}

    /** The gear with its capacity upgraded, for showing the recipe. */
    public static ItemStack upgraded(ItemStack gear) {
        ItemStack result = gear.copyWithCount(1);
        result.set(FunkysEnchants.MOD_POINT_CAPACITY.get(), ModPointSystem.UPGRADED_CAPACITY);
        return result;
    }

    @Override
    public boolean matches(SmithingRecipeInput input, Level level) {
        return isTemplateIngredient(input.template()) && isBaseIngredient(input.base())
                && isAdditionIngredient(input.addition());
    }

    @Override
    public ItemStack assemble(SmithingRecipeInput input, HolderLookup.Provider registries) {
        return upgraded(input.base());
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return upgraded(new ItemStack(Items.DIAMOND_CHESTPLATE));
    }

    @Override
    public boolean isTemplateIngredient(ItemStack stack) {
        return stack.is(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get());
    }

    /** Gear that can hold mods and hasn't been upgraded yet. */
    @Override
    public boolean isBaseIngredient(ItemStack stack) {
        return ModdedGear.isModdable(stack) && ModPointSystem.capacity(stack) < ModPointSystem.UPGRADED_CAPACITY;
    }

    @Override
    public boolean isAdditionIngredient(ItemStack stack) {
        return stack.is(FunkysEnchants.REDUCING_CATALYST_ITEM.get());
    }

    // It has no ingredient lists to check, and nothing for the recipe book to show
    @Override
    public boolean isIncomplete() {
        return false;
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
