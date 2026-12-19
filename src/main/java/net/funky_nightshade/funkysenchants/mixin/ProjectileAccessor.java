package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Projectile.class)
public interface ProjectileAccessor {
    /** Set false so a projectile handed to a new owner can't hit them before it's clear of them. */
    @Accessor("leftOwner")
    void funkysenchants$setLeftOwner(boolean leftOwner);
}
