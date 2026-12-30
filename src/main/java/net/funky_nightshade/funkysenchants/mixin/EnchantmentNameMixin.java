package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A curse is always installed at level I here, so it reads without a numeral, as the built-in curses do, even when
 * another mod gives it more levels (Sapphic's Brittle and Curse of Dullness would otherwise read "Brittle I").
 */
@Mixin(Enchantment.class)
public abstract class EnchantmentNameMixin {
    @Inject(method = "getFullname", at = @At("HEAD"), cancellable = true)
    private static void funkysenchants$curseWithoutNumeral(Holder<Enchantment> enchantment, int level,
                                                         CallbackInfoReturnable<Component> callback) {
        if (level != 1 || !enchantment.is(EnchantmentTags.CURSE)) return;
        MutableComponent name = enchantment.value().description().copy();
        ComponentUtils.mergeStyles(name, Style.EMPTY.withColor(ChatFormatting.RED));
        callback.setReturnValue(name);
    }
}
