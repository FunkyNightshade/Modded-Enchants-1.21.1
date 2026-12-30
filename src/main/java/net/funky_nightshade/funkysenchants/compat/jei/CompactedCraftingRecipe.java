package net.funky_nightshade.funkysenchants.compat.jei;

import mezz.jei.api.gui.builder.IIngredientAcceptor;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A JEI-only stand-in for a group of this mod's crafting recipes that differ only in a color (the 16 transmuter cage
 * recipes, the 16 dye recipes, and so on). It shows as one recipe whose differing slots cycle together, so the red
 * wool always sits beside the red result. The recipes it replaces are hidden. It is never registered with the game.
 *
 * @param shapeless   whether to draw the shapeless icon
 * @param grid        what each of the 9 grid slots shows, row by row
 * @param linked      which grid slots cycle in step with the output (one entry per merged recipe, in order)
 * @param lookups     every item the linked slots stand for, so looking up any of them still finds this recipe
 * @param outputs     the result of each merged recipe, in order
 */
record CompactedCraftingRecipe(boolean shapeless, List<List<ItemStack>> grid, boolean[] linked,
                               List<ItemStack> lookups, List<ItemStack> outputs) implements CraftingRecipe {

    /** Draws the recipe in JEI's crafting category. */
    static final ICraftingCategoryExtension<CompactedCraftingRecipe> EXTENSION = new ICraftingCategoryExtension<>() {
        @Override
        public void setRecipe(RecipeHolder<CompactedCraftingRecipe> holder, IRecipeLayoutBuilder builder,
                              ICraftingGridHelper craftingGridHelper, IFocusGroup focuses) {
            CompactedCraftingRecipe recipe = holder.value();
            List<IRecipeSlotBuilder> slots = craftingGridHelper.createAndSetInputs(builder,
                    new ArrayList<>(recipe.grid()), 3, 3);
            List<IIngredientAcceptor<?>> link = new ArrayList<>();
            for (int i = 0; i < slots.size(); i++) {
                if (recipe.linked()[i]) link.add(slots.get(i));
            }
            link.add(craftingGridHelper.createAndSetOutputs(builder, recipe.outputs()));
            if (link.size() > 1) builder.createFocusLink(link);
            if (!recipe.lookups().isEmpty()) {
                builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemStacks(recipe.lookups());
            }
            if (recipe.shapeless()) builder.setShapeless();
        }

        @Override
        public int getWidth(RecipeHolder<CompactedCraftingRecipe> holder) {
            return 3;
        }

        @Override
        public int getHeight(RecipeHolder<CompactedCraftingRecipe> holder) {
            return 3;
        }
    };

    /**
     * Groups this mod's crafting recipes by their recipe-book group and merges every group of two or more that share a
     * shape. Returns the merged recipes, and adds the recipes they replace to {@code replaced}.
     */
    static List<RecipeHolder<CraftingRecipe>> compact(Collection<RecipeHolder<CraftingRecipe>> all,
                                                      HolderLookup.Provider registries,
                                                      List<RecipeHolder<CraftingRecipe>> replaced) {
        Map<String, List<RecipeHolder<CraftingRecipe>>> groups = new LinkedHashMap<>();
        for (RecipeHolder<CraftingRecipe> holder : all) {
            if (!holder.id().getNamespace().equals(FunkysEnchants.MODID)) continue;
            CraftingRecipe recipe = holder.value();
            if (recipe.getGroup().isEmpty()) continue;
            if (!(recipe instanceof ShapedRecipe) && !(recipe instanceof ShapelessRecipe)) continue;
            groups.computeIfAbsent(recipe.getGroup(), g -> new ArrayList<>()).add(holder);
        }

        List<RecipeHolder<CraftingRecipe>> merged = new ArrayList<>();
        groups.forEach((group, holders) -> {
            if (holders.size() < 2) return;
            holders.sort((a, b) -> a.id().compareTo(b.id()));
            CompactedCraftingRecipe recipe = merge(holders, registries);
            if (recipe == null) return;
            merged.add(new RecipeHolder<>(
                    ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "jei/compacted/" + group), recipe));
            replaced.addAll(holders);
        });
        return merged;
    }

    private static CompactedCraftingRecipe merge(List<RecipeHolder<CraftingRecipe>> holders,
                                                 HolderLookup.Provider registries) {
        CraftingRecipe first = holders.getFirst().value();
        boolean shapeless = first instanceof ShapelessRecipe;
        List<List<Ingredient>> grids = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> holder : holders) {
            CraftingRecipe recipe = holder.value();
            if (recipe.getClass() != first.getClass()) return null;
            List<Ingredient> grid = toGrid(recipe);
            if (grid == null) return null;
            grids.add(grid);
        }
        List<ItemStack> outputs = holders.stream().map(h -> h.value().getResultItem(registries).copy()).toList();

        List<List<ItemStack>> grid = new ArrayList<>(9);
        boolean[] linked = new boolean[9];
        List<ItemStack> lookups = new ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            List<ItemStack[]> perRecipe = new ArrayList<>();
            for (List<Ingredient> g : grids) {
                perRecipe.add(java.util.Arrays.stream(g.get(slot).getItems())
                        .map(stack -> ModBookCraftingExtension.shown(stack, registries)).toArray(ItemStack[]::new));
            }
            if (perRecipe.stream().allMatch(items -> sameStacks(items, perRecipe.getFirst()))) {
                grid.add(List.of(perRecipe.getFirst()));
                continue;
            }
            // Differs between recipes: show one item per recipe, cycling with the output. Where a recipe accepts
            // several items (dyeing accepts any other color), show one that isn't the result itself.
            linked[slot] = true;
            List<ItemStack> shown = new ArrayList<>(perRecipe.size());
            for (int r = 0; r < perRecipe.size(); r++) {
                ItemStack[] items = perRecipe.get(r);
                if (items.length == 0) return null; // an empty slot can't cycle with the rest
                ItemStack pick = items[0];
                for (ItemStack item : items) {
                    if (!ItemStack.isSameItemSameComponents(item, outputs.get(r))) {
                        pick = item;
                        break;
                    }
                }
                shown.add(pick);
                for (ItemStack item : items) addDistinct(lookups, item);
            }
            grid.add(shown);
        }
        // Only the items the visible slots don't already show need the invisible lookup slot
        for (int slot = 0; slot < 9; slot++) {
            if (!linked[slot]) continue;
            for (ItemStack shown : grid.get(slot)) {
                lookups.removeIf(item -> ItemStack.isSameItemSameComponents(item, shown));
            }
        }
        return new CompactedCraftingRecipe(shapeless, grid, linked, lookups, outputs);
    }

    /** The recipe's ingredients laid out on a 3x3 grid, row by row, or null if it doesn't fit. */
    private static List<Ingredient> toGrid(CraftingRecipe recipe) {
        List<Ingredient> grid = new ArrayList<>(java.util.Collections.nCopies(9, Ingredient.EMPTY));
        NonNullList<Ingredient> ingredients = recipe.getIngredients();
        if (recipe instanceof ShapedRecipe shaped) {
            int width = shaped.getWidth();
            int height = shaped.getHeight();
            if (width > 3 || height > 3) return null;
            for (int row = 0; row < height; row++) {
                for (int col = 0; col < width; col++) grid.set(row * 3 + col, ingredients.get(row * width + col));
            }
        } else {
            if (ingredients.size() > 9) return null;
            for (int i = 0; i < ingredients.size(); i++) grid.set(i, ingredients.get(i));
        }
        return grid;
    }

    private static boolean sameStacks(ItemStack[] a, ItemStack[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i].getCount() != b[i].getCount() || !ItemStack.isSameItemSameComponents(a[i], b[i])) return false;
        }
        return true;
    }

    private static void addDistinct(List<ItemStack> list, ItemStack stack) {
        for (ItemStack existing : list) {
            if (ItemStack.isSameItemSameComponents(existing, stack)) return;
        }
        list.add(stack);
    }

    // Never crafted: JEI only draws it

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width >= 3 && height >= 3;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return outputs.getFirst();
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> ingredients = NonNullList.create();
        for (List<ItemStack> slot : grid) ingredients.add(Ingredient.of(slot.stream()));
        return ingredients;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return shapeless ? RecipeSerializer.SHAPELESS_RECIPE : RecipeSerializer.SHAPED_RECIPE;
    }

    @Override
    public CraftingBookCategory category() {
        return CraftingBookCategory.MISC;
    }
}
