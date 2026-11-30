package net.funky_nightshade.moddedenchants.compat.jade;

import net.funky_nightshade.moddedenchants.block.InfuserBaseBlock;
import net.funky_nightshade.moddedenchants.block.TaintedTransmuterBlock;
import net.funky_nightshade.moddedenchants.block.entity.InfuserBaseEntity;
import net.funky_nightshade.moddedenchants.block.entity.TaintedTransmuterEntity;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/** Jade, which is optional: Jade finds this itself, and nothing else touches it, so it only loads with Jade. */
@WailaPlugin
public class ModdedEnchantsJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(TransmuterStatusProvider.INSTANCE, TaintedTransmuterEntity.class);
        registration.registerBlockDataProvider(ModInfuserProvider.INSTANCE, InfuserBaseEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(TransmuterStatusProvider.INSTANCE, TaintedTransmuterBlock.class);
        registration.registerBlockComponent(ModInfuserProvider.INSTANCE, InfuserBaseBlock.class);
    }
}
