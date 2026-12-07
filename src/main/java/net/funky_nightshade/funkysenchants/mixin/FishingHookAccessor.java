package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets negative Lure and Luck of the Sea lower what the rod gave the hook when it was cast. */
@Mixin(FishingHook.class)
public interface FishingHookAccessor {
    @Accessor("luck")
    int funkysenchants$getLuck();

    @Mutable
    @Accessor("luck")
    void funkysenchants$setLuck(int luck);

    @Accessor("lureSpeed")
    int funkysenchants$getLureSpeed();

    @Mutable
    @Accessor("lureSpeed")
    void funkysenchants$setLureSpeed(int lureSpeed);
}
