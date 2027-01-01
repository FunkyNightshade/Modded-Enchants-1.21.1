package net.funky_nightshade.funkysenchants.item;

import net.funky_nightshade.funkysenchants.ModRarity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Given to a Remnant, then a mod of the same rarity: the Remnant hands the mod back along with a level 1 copy of it
 * (see Remnant). Crafted from a relic of that rarity, or with relics off, a mod of that rarity (see BlankModRecipe).
 */
public class BlankModItem extends Item {
    private final ModRarity rarity;

    public BlankModItem(Properties properties, ModRarity rarity) {
        super(properties);
        this.rarity = rarity;
    }

    public ModRarity rarity() {
        return rarity;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.funkysenchants.blank_mod.description." + rarity.id())
                .withStyle(ChatFormatting.GRAY));
    }
}
