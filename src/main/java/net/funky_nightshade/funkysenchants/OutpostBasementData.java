package net.funky_nightshade.funkysenchants;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Which outpost basements (by their outpost's start chunk) have had their first garrison, saved with the world so a
 * basement fills up only once, the first time a player goes down, and not again on every restart.
 */
final class OutpostBasementData extends SavedData {
    private static final String NAME = FunkysEnchants.MODID + "_outpost_basements";
    private static final Factory<OutpostBasementData> FACTORY =
            new Factory<>(OutpostBasementData::new, OutpostBasementData::load, null);

    private final LongSet garrisoned = new LongOpenHashSet();

    static OutpostBasementData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    boolean isGarrisoned(long outpost) {
        return garrisoned.contains(outpost);
    }

    void markGarrisoned(long outpost) {
        if (garrisoned.add(outpost)) setDirty();
    }

    private static OutpostBasementData load(CompoundTag tag, HolderLookup.Provider registries) {
        OutpostBasementData data = new OutpostBasementData();
        for (long outpost : tag.getLongArray("garrisoned")) data.garrisoned.add(outpost);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("garrisoned", garrisoned.toLongArray());
        return tag;
    }
}
