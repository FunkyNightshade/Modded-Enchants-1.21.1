package net.funky_nightshade.moddedenchants.mixin;

import com.mojang.serialization.Codec;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shulker essence: vanilla refuses to save a stack of more than 99, which would crash saving a player holding a
 * doubled stack. Only ItemStack's count and the max_stack_size component use the 1-99 range, so both are widened.
 */
@Mixin(ExtraCodecs.class)
public abstract class ExtraCodecsMixin {
    // ShulkerStacking.MAX_COUNT, kept literal so this early-loading class doesn't pull in the mod's classes
    private static final int MODDEDENCHANTS$MAX_COUNT = 198;

    @Inject(method = "intRange", at = @At("HEAD"), cancellable = true)
    private static void moddedenchants$widenStackCount(int min, int max,
                                                       CallbackInfoReturnable<Codec<Integer>> callback) {
        if (min == 1 && max == 99) callback.setReturnValue(ExtraCodecs.intRange(1, MODDEDENCHANTS$MAX_COUNT));
    }
}
