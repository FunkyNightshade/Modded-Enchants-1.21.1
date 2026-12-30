package net.funky_nightshade.funkysenchants.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ModBooks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.Arrays;
import java.util.List;

/**
 * Draws this mod's mod_shaped and mod_shapeless recipes in JEI's crafting category the way the player sees mods:
 * as enchanted books while mods are books, otherwise as the mod items the recipe lists.
 */
final class ModBookCraftingExtension<R extends CraftingRecipe> implements ICraftingCategoryExtension<R> {

    @Override
    public void setRecipe(RecipeHolder<R> holder, IRecipeLayoutBuilder builder, ICraftingGridHelper craftingGridHelper,
                          IFocusGroup focuses) {
        R recipe = holder.value();
        HolderLookup.Provider registries = registries();
        List<List<ItemStack>> inputs = recipe.getIngredients().stream()
                .map(ingredient -> shown(ingredient, registries))
                .toList();
        craftingGridHelper.createAndSetInputs(builder, inputs, getWidth(holder), getHeight(holder));
        craftingGridHelper.createAndSetOutputs(builder, List.of(recipe.getResultItem(registries)));
        if (recipe instanceof ShapelessRecipe) builder.setShapeless();
    }

    @Override
    public int getWidth(RecipeHolder<R> holder) {
        return holder.value() instanceof ShapedRecipe shaped ? shaped.getWidth() : 0;
    }

    @Override
    public int getHeight(RecipeHolder<R> holder) {
        return holder.value() instanceof ShapedRecipe shaped ? shaped.getHeight() : 0;
    }

    private static List<ItemStack> shown(Ingredient ingredient, HolderLookup.Provider registries) {
        return Arrays.stream(ingredient.getItems()).map(stack -> shown(stack, registries)).toList();
    }

    /**
     * A mod as JEI shows it: while mods are books, its book, or for "any mod" (the mod item with no enchantment) a
     * plain enchanted book. Anything else, or with books off, as it is.
     */
    static ItemStack shown(ItemStack stack, HolderLookup.Provider registries) {
        if (!ModBooks.enabled() || registries == null || !stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())) return stack;
        if (!stack.has(FunkysEnchants.ENCHANT_MOD.get())) return new ItemStack(Items.ENCHANTED_BOOK, stack.getCount());
        return ModBooks.asBook(stack, registries);
    }

    static HolderLookup.Provider registries() {
        var level = Minecraft.getInstance().level;
        return level == null ? null : level.registryAccess();
    }
}
