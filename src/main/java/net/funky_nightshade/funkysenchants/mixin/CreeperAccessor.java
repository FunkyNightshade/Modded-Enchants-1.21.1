package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Creeper.class)
public interface CreeperAccessor {
    @Accessor("swell")
    int funkysenchants$getSwell();

    @Accessor("swell")
    void funkysenchants$setSwell(int swell);

    @Accessor("oldSwell")
    void funkysenchants$setOldSwell(int oldSwell);

    @Accessor("DATA_IS_IGNITED")
    static EntityDataAccessor<Boolean> funkysenchants$dataIsIgnited() {
        throw new AssertionError();
    }
}
