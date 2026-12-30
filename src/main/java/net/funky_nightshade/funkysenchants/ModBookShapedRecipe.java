package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;

/**
 * A shaped recipe that makes a mod: with mods as enchanted books on, it makes that mod's book instead, so the mod item
 * never comes out of a crafting table. Mod books in the grid count as their mods, too. Written like a vanilla shaped recipe, with type funkysenchants:mod_shaped.
 */
public class ModBookShapedRecipe extends ShapedRecipe {
    public static final MapCodec<ModBookShapedRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("group", "").forGetter(ShapedRecipe::getGroup),
            CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC)
                    .forGetter(ShapedRecipe::category),
            ShapedRecipePattern.MAP_CODEC.forGetter(recipe -> recipe.shape),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(recipe -> recipe.made),
            Codec.BOOL.optionalFieldOf("show_notification", true).forGetter(ShapedRecipe::showNotification)
    ).apply(instance, ModBookShapedRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ModBookShapedRecipe> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ShapedRecipe::getGroup,
            CraftingBookCategory.STREAM_CODEC, ShapedRecipe::category,
            ShapedRecipePattern.STREAM_CODEC, recipe -> recipe.shape,
            ItemStack.STREAM_CODEC, recipe -> recipe.made,
            ByteBufCodecs.BOOL, ShapedRecipe::showNotification,
            ModBookShapedRecipe::new);

    public static final RecipeSerializer<ModBookShapedRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MapCodec<ModBookShapedRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ModBookShapedRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    };

    private final ShapedRecipePattern shape;
    private final ItemStack made;

    public ModBookShapedRecipe(String group, CraftingBookCategory category, ShapedRecipePattern pattern,
                               ItemStack result, boolean showNotification) {
        super(group, category, pattern, result, showNotification);
        this.shape = pattern;
        this.made = result;
    }

    /** A book standing for a mod counts as that mod, as everywhere else mods go in, so recipes only list the mod item. */
    @Override
    public boolean matches(CraftingInput input, net.minecraft.world.level.Level level) {
        return super.matches(asMods(input), level);
    }

    static CraftingInput asMods(CraftingInput input) {
        if (!ModBooks.enabled()) return input;
        java.util.List<ItemStack> items = new java.util.ArrayList<>(input.size());
        for (int i = 0; i < input.size(); i++) items.add(ModBooks.asMod(input.getItem(i)));
        return CraftingInput.of(input.width(), input.height(), items);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return ModBooks.asBook(super.assemble(input, registries), registries);
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return ModBooks.asBook(super.getResultItem(registries), registries);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
