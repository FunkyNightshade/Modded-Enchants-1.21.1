package net.funky_nightshade.funkysenchants.mixin.client;

import net.funky_nightshade.funkysenchants.CardDescriptions;
import net.funky_nightshade.funkysenchants.EnchantmentNameFallback;
import net.funky_nightshade.funkysenchants.OtherModEnchantments;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Text the lang files don't have, answered here: this mod's enchantments' book descriptions come from their mod cards
 * (see {@link CardDescriptions}), other mods' enchantment names and descriptions under the keys their ids give (see
 * {@link EnchantmentNameFallback}), and the titles of other mods' switches in the config (see
 * {@link OtherModEnchantments}).
 */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
    @Shadow
    @Final
    private Map<String, String> storage;

    @Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$cardDescription(String key, String fallback, CallbackInfoReturnable<String> callback) {
        if (storage.containsKey(key)) return;
        String text = funkysenchants$missing(key);
        if (text != null) callback.setReturnValue(text);
    }

    @Inject(method = "has", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$hasCardDescription(String key, CallbackInfoReturnable<Boolean> callback) {
        if (!storage.containsKey(key) && funkysenchants$missing(key) != null) callback.setReturnValue(true);
    }

    @Unique
    @Nullable
    private String funkysenchants$missing(String key) {
        String text = CardDescriptions.describe(key);
        if (text == null) text = EnchantmentNameFallback.name(key);
        if (text == null) text = OtherModEnchantments.configTitle(key, storage::get);
        return text;
    }
}
