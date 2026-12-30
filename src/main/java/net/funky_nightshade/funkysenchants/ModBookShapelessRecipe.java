package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

/**
 * The shapeless version of {@link ModBookShapedRecipe}: mod books in the grid count as their mods, and a mod it makes
 * comes out as its book while mods are books. Written like a vanilla shapeless recipe, with type
 * funkysenchants:mod_shapeless.
 */
public class ModBookShapelessRecipe extends ShapelessRecipe {
    // Read and written exactly as vanilla's shapeless recipe
    public static final MapCodec<ModBookShapelessRecipe> CODEC = RecipeSerializer.SHAPELESS_RECIPE.codec()
            .xmap(ModBookShapelessRecipe::of, recipe -> recipe);

    public static final StreamCodec<RegistryFriendlyByteBuf, ModBookShapelessRecipe> STREAM_CODEC =
            RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(ModBookShapelessRecipe::of, recipe -> recipe);

    public static final RecipeSerializer<ModBookShapelessRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MapCodec<ModBookShapelessRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ModBookShapelessRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    };

    private final ItemStack made;

    public ModBookShapelessRecipe(String group, CraftingBookCategory category, ItemStack result,
                                  NonNullList<Ingredient> ingredients) {
        super(group, category, result, ingredients);
        this.made = result;
    }

    private static ModBookShapelessRecipe of(ShapelessRecipe recipe) {
        return recipe instanceof ModBookShapelessRecipe mod ? mod : new ModBookShapelessRecipe(recipe.getGroup(),
                recipe.category(), recipe.getResultItem(null), recipe.getIngredients());
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return super.matches(ModBookShapedRecipe.asMods(input), level);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return ModBooks.asBook(made.copy(), registries);
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return registries == null ? made : ModBooks.asBook(made, registries);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
