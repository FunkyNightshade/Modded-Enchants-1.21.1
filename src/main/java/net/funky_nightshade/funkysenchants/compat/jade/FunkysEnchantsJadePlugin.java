package net.funky_nightshade.funkysenchants.compat.jade;

import net.funky_nightshade.funkysenchants.block.InfuserBaseBlock;
import net.funky_nightshade.funkysenchants.block.TaintedTransmuterBlock;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/** Jade, which is optional: Jade finds this itself, and nothing else touches it, so it only loads with Jade. */
@WailaPlugin
public class FunkysEnchantsJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(TransmuterStatusProvider.INSTANCE, TaintedTransmuterEntity.class);
        registration.registerBlockDataProvider(ModInfuserProvider.INSTANCE, InfuserBaseEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(TransmuterStatusProvider.INSTANCE, TaintedTransmuterBlock.class);
        registration.registerBlockComponent(ModInfuserProvider.INSTANCE, InfuserBaseBlock.class);
        // Looking at an infuser's floating allay or vex shows the infuser itself: see JadeRayTracingMixin
    }
}
