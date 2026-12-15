package net.funky_nightshade.funkysenchants.mixin.client;

import net.funky_nightshade.funkysenchants.CardDescriptions;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * This mod's enchantments' book descriptions come from their mod cards (see {@link CardDescriptions}), wherever the
 * lang files have none of their own.
 */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
    @Shadow
    @Final
    private Map<String, String> storage;

    @Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$cardDescription(String key, String fallback, CallbackInfoReturnable<String> callback) {
        if (storage.containsKey(key)) return;
        String description = CardDescriptions.describe(key);
        if (description != null) callback.setReturnValue(description);
    }

    @Inject(method = "has", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$hasCardDescription(String key, CallbackInfoReturnable<Boolean> callback) {
        if (!storage.containsKey(key) && CardDescriptions.describe(key) != null) callback.setReturnValue(true);
    }
}