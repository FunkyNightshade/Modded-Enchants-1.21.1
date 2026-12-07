package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractArrow.class)
public interface AbstractArrowAccessor {
    @Accessor("inGround")
    boolean funkysenchants$isInGround();

    @Accessor("inGround")
    void funkysenchants$setInGround(boolean inGround);

    @Accessor("inGroundTime")
    int funkysenchants$getInGroundTime();

    @Accessor("inGroundTime")
    void funkysenchants$setInGroundTime(int inGroundTime);

    @Invoker("onHitBlock")
    void funkysenchants$onHitBlock(BlockHitResult result);
}
