package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.List;

/**
 * An ordinary shaped recipe whose result remembers the mod it was crafted from, so the bench can show that mod above
 * it. Reads the same JSON as {@code minecraft:crafting_shaped}.
 */
public class UpgradeBenchRecipe extends ShapedRecipe {
    public static final RecipeSerializer<UpgradeBenchRecipe> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<UpgradeBenchRecipe> codec =
                ShapedRecipe.Serializer.CODEC.xmap(UpgradeBenchRecipe::new, recipe -> recipe);
        private final StreamCodec<RegistryFriendlyByteBuf, UpgradeBenchRecipe> streamCodec =
                ShapedRecipe.Serializer.STREAM_CODEC.map(UpgradeBenchRecipe::new, recipe -> recipe);

        @Override
        public MapCodec<UpgradeBenchRecipe> codec() {
            return codec;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, UpgradeBenchRecipe> streamCodec() {
            return streamCodec;
        }
    };

    private UpgradeBenchRecipe(ShapedRecipe base) {
        // The result doesn't depend on the registries
        super(base.getGroup(), base.category(), base.pattern, base.getResultItem(null), base.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = super.assemble(input, registries);
        for (ItemStack stack : input.items()) {
            if (stack.is(ModdedEnchants.ENCHANT_MOD_ITEM.get()) || stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())) {
                result.set(ModdedEnchants.BENCH_MOD.get(), ItemContainerContents.fromItems(List.of(stack.copyWithCount(1))));
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
