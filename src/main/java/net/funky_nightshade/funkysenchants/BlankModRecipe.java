package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

/**
 * A blank mod's recipe: a shaped recipe with a relic in the middle. With relics switched off, a mod of the recipe's
 * rarity goes in the middle instead. Written like a vanilla shaped recipe plus a "rarity" (common, epic or legendary),
 * with type funkysenchants:blank_mod.
 */
public class BlankModRecipe extends ShapedRecipe {
    public static final MapCodec<BlankModRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("group", "").forGetter(ShapedRecipe::getGroup),
            CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC)
                    .forGetter(ShapedRecipe::category),
            ShapedRecipePattern.MAP_CODEC.forGetter(recipe -> recipe.shape),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(recipe -> recipe.made),
            Codec.BOOL.optionalFieldOf("show_notification", true).forGetter(ShapedRecipe::showNotification),
            Codec.STRING.fieldOf("rarity").forGetter(recipe -> recipe.rarity.id())
    ).apply(instance, BlankModRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlankModRecipe> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ShapedRecipe::getGroup,
            CraftingBookCategory.STREAM_CODEC, ShapedRecipe::category,
            ShapedRecipePattern.STREAM_CODEC, recipe -> recipe.shape,
            ItemStack.STREAM_CODEC, recipe -> recipe.made,
            ByteBufCodecs.BOOL, ShapedRecipe::showNotification,
            ByteBufCodecs.STRING_UTF8, recipe -> recipe.rarity.id(),
            BlankModRecipe::new);

    public static final RecipeSerializer<BlankModRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MapCodec<BlankModRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, BlankModRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    };

    private final ShapedRecipePattern shape;
    private final ItemStack made;
    private final ModRarity rarity;

    public BlankModRecipe(String group, CraftingBookCategory category, ShapedRecipePattern pattern, ItemStack result,
                          boolean showNotification, String rarity) {
        super(group, category, pattern, result, showNotification);
        this.shape = pattern;
        this.made = result;
        this.rarity = switch (rarity) {
            case "epic" -> ModRarity.EPIC;
            case "legendary" -> ModRarity.LEGENDARY;
            default -> ModRarity.COMMON;
        };
    }

    public ModRarity rarity() {
        return rarity;
    }

    /** The slot in a full 3x3 grid that holds the relic, or the mod standing in for it. */
    public static final int CENTER = 4;

    @Override
    public boolean matches(CraftingInput input, Level level) {
        // Mod duplication switched off: no blank mods
        if (!FunkysConfig.DUPLICATION_ENABLED.get()) return false;
        if (FunkysConfig.RELICS_ENABLED.get()) return super.matches(input, level);
        // Relics switched off: the same grid with a mod of this rarity in the middle
        if (input.width() != 3 || input.height() != 3 || shape.width() != 3 || shape.height() != 3) return false;
        for (int i = 0; i < 9; i++) {
            if (i == CENTER) continue;
            if (!shape.ingredients().get(i).test(input.getItem(i))) return false;
        }
        return isModOfRarity(input.getItem(CENTER), rarity, level.registryAccess());
    }

    /** An enchantment mod (or its book) of this rarity; not a tainted mod or a Mob Essence. */
    public static boolean isModOfRarity(ItemStack stack, ModRarity rarity, net.minecraft.core.HolderLookup.Provider registries) {
        ItemStack mod = ModBooks.asMod(stack);
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        if (!mod.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) || enchantMod == null
                || enchantMod.enchantment().equals(MobEssence.ENCHANTMENT)) return false;
        return ModRarity.of(mod, registries) == rarity;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
