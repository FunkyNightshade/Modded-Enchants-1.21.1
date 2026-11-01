package net.funky_nightshade.moddedenchants;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.brewing.IBrewingRecipe;

/** Potion of Cursing + gunpowder = Splash Potion of Cursing, the same way vanilla makes splash potions. */
public class CursingSplashPotionRecipe implements IBrewingRecipe {
    @Override
    public boolean isInput(ItemStack input) {
        return input.is(ModdedEnchants.CURSING_POTION_ITEM.get());
    }

    @Override
    public boolean isIngredient(ItemStack ingredient) {
        return ingredient.is(Items.GUNPOWDER);
    }

    @Override
    public ItemStack getOutput(ItemStack input, ItemStack ingredient) {
        if (!isInput(input) || !isIngredient(ingredient)) return ItemStack.EMPTY;
        return new ItemStack(ModdedEnchants.CURSING_SPLASH_POTION_ITEM.get());
    }
}
