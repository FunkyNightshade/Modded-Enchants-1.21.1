package net.funky_nightshade.funkysenchants;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/**
 * The pillager outpost's basement, reached by a trapdoor in the tower floor against its back wall.
 * <p>
 * The vanilla outpost files it needs changed live in a built-in data pack (resourcepacks/outpost_basement), so that
 * with the startup config switch off nothing of vanilla's is overridden at all:
 * <ul>
 *   <li>the outpost's start pool (base_plates) picks one of two base plates: 3 in 10 the basement plate, whose
 *   downward jigsaw under the hatch spot becomes the trapdoor and pulls the basement from
 *   funkysenchants:pillager_outpost/basements; otherwise the plain plate, with a birch plank there instead. Both keep
 *   only one of vanilla's two tower jigsaws, so the tower always stands exactly over the hatch spot;</li>
 *   <li>both towers lose the floor plank over the hatch (the plate supplies it).</li>
 * </ul>
 * The basement's own pieces and pools sit in the mod's data, unused without the pack.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class OutpostBasement {
    private OutpostBasement() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA || !StartupConfig.outpostBasement()) return;
        // Always active: it's switched by the config, not per world
        event.addPackFinders(ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "resourcepacks/outpost_basement"),
                PackType.SERVER_DATA, Component.translatable("pack.funkysenchants.outpost_basement"),
                PackSource.BUILT_IN, true, Pack.Position.TOP);
    }
}
