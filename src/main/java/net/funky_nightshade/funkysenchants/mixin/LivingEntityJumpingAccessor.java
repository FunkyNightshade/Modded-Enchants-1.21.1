package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityJumpingAccessor {
    /** Whether the jump key (or a mob's jump control) is held this tick. */
    @Accessor("jumping")
    boolean funkysenchants$isJumping();
}
