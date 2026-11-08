package net.funky_nightshade.moddedenchants.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Creeper.class)
public interface CreeperAccessor {
    @Accessor("swell")
    int moddedenchants$getSwell();

    @Accessor("swell")
    void moddedenchants$setSwell(int swell);

    @Accessor("DATA_IS_IGNITED")
    static EntityDataAccessor<Boolean> moddedenchants$dataIsIgnited() {
        throw new AssertionError();
    }
}
