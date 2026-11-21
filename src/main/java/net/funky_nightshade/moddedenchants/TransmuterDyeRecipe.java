package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.CageDye;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * A Tainted Transmuter and a dye of another colour recolour its cage's cushion, like dyeing a bed. Unlike a plain
 * JSON recipe it keeps everything else on the item, such as the helmet's trim and the caught merchant's skull.
 */
public class TransmuterDyeRecipe extends CustomRecipe {
    public static final RecipeSerializer<TransmuterDyeRecipe> SERIALIZER =
            new SimpleCraftingRecipeSerializer<>(TransmuterDyeRecipe::new);

    public TransmuterDyeRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !assemble(input, level.registryAccess()).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack transmuter = ItemStack.EMPTY;
        DyeColor dye = null;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.is(ModdedEnchants.TAINTED_TRANSMUTER_ITEM.get()) && transmuter.isEmpty()) {
                transmuter = stack;
            } else if (stack.getItem() instanceof DyeItem dyeItem && dye == null) {
                dye = dyeItem.getDyeColor();
            } else {
                return ItemStack.EMPTY;
            }
        }
        // Like a bed, it won't take a dye of the colour it already is
        if (transmuter.isEmpty() || dye == null || CageDye.colorOf(transmuter) == dye) return ItemStack.EMPTY;
        ItemStack result = transmuter.copyWithCount(1);
        CageDye.setColor(result, dye);
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
