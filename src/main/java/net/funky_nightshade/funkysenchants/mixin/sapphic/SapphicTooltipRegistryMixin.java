package net.funky_nightshade.funkysenchants.mixin.sapphic;

import net.funky_nightshade.funkysenchants.SapphicDescriptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Sapphic's Enchantments (optional; this config only applies when it's installed) adds its own description lines under
 * enchantments, which Enchantment Descriptions may already show. Each line it hands out is remembered, so the copies
 * can be told apart and dropped when the tooltip is drawn (see {@link SapphicDescriptions}).
 */
@Pseudo
@Mixin(targets = "com.sapphic.se.tooltip.EnchantmentTooltipRegistry", remap = false)
public abstract class SapphicTooltipRegistryMixin {
    @Inject(method = "getTooltip", at = @At("RETURN"))
    private static void funkysenchants$markLines(ResourceLocation enchantment, int level,
                                                CallbackInfoReturnable<List<Component>> callback) {
        List<Component> lines = callback.getReturnValue();
        if (lines != null) lines.forEach(SapphicDescriptions::mark);
    }
}
