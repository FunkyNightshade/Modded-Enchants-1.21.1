package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.TreeFellerEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    /** The block break event (2001): Tree Feller sounds each kind of block in a falling tree once, not every block. */
    private static final int BLOCK_BREAK_EVENT = 2001;

    @Inject(method = "levelEvent", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$quietTreeFelling(@Nullable Player player, int type, BlockPos pos, int data,
                                                 CallbackInfo callback) {
        if (type == BLOCK_BREAK_EVENT && TreeFellerEffect.quietBreak((ServerLevel) (Object) this, pos, data)) {
            callback.cancel();
        }
    }
}
