package net.funky_nightshade.funkysenchants.mixin.patchouli;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Patchouli (optional; this config only applies when it's installed): a guide book made before the mod was renamed
 * still names its old book, {@code moddedenchants:guide}, which no longer exists. Patchouli crashes building the
 * tooltip of a book that doesn't exist, so the old ID is read as the new one, and an old book works as the guide.
 */
@Pseudo
@Mixin(targets = "vazkii.patchouli.common.item.ItemModBook", remap = false)
public abstract class ItemModBookMixin {
    @Unique
    private static final String FUNKYSENCHANTS$OLD_MOD_ID = "moddedenchants";

    @Inject(method = "getBookId", at = @At("RETURN"), cancellable = true, require = 0)
    private static void funkysenchants$renameOldBook(CallbackInfoReturnable<ResourceLocation> callback) {
        ResourceLocation id = callback.getReturnValue();
        if (id != null && id.getNamespace().equals(FUNKYSENCHANTS$OLD_MOD_ID)) {
            callback.setReturnValue(ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, id.getPath()));
        }
    }
}
