package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Remembers the mod the bench was crafted from, which floats above it the way the book floats above an enchanting
 * table. The mod travels with the bench item as {@link ModdedEnchants#BENCH_MOD}, so it survives being broken and
 * placed again.
 */
public class UpgradeBenchEntity extends BlockEntity {
    private static final String MOD_TAG = "Mod";

    private ItemStack mod = ItemStack.EMPTY;

    // Client-side animation state, the same as the enchanting table's book
    public int time;
    public float rot;
    public float oRot;
    private float tRot;

    // How far the rune ring has turned, in ticks at normal speed; runs faster for a moment after a lock-on
    public float runeTime;
    public float oRuneTime;
    // The same for the ring rolling around the mod, which only gets half the extra speed
    public float ringTime;
    public float oRingTime;
    // How far into a lock-on burst the runes are, from 0 (normal speed) to 1 (full BURST_SPEED)
    public float burst;
    public float oBurst;
    private float burstStart;
    private boolean lockedOn;
    private int cooldownTicks;
    private int burstTicks = BURST_UP_TICKS + BURST_DOWN_TICKS;

    // A lock-on speeds the runes up to BURST_SPEED times normal over BURST_UP_TICKS, then lets them wind back down
    // over the longer BURST_DOWN_TICKS
    private static final int BURST_UP_TICKS = 15;
    private static final int BURST_DOWN_TICKS = 80;
    public static final float BURST_SPEED = 4.0F;
    // A new burst can't start until this long after the last one started
    private static final int BURST_COOLDOWN_TICKS = 60;

    public UpgradeBenchEntity(BlockPos pos, BlockState blockState) {
        super(ModdedEnchants.UPGRADEBENCH_BE.get(), pos, blockState);
    }

    /** The mod shown above the bench; empty for benches placed before they remembered one. */
    public ItemStack getMod() {
        return mod;
    }

    /** Turns the mod toward the nearest player, or lets it drift round slowly when there is none. */
    public static void animationTick(Level level, BlockPos pos, BlockState state, UpgradeBenchEntity bench) {
        bench.oRot = bench.rot;
        Player player = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3.0, false);
        if (player != null) {
            bench.tRot = (float) Mth.atan2(player.getZ() - (pos.getZ() + 0.5), player.getX() - (pos.getX() + 0.5));
        } else {
            bench.tRot += 0.02F;
        }
        bench.rot = Mth.wrapDegrees(bench.rot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        bench.tRot = Mth.wrapDegrees(bench.tRot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        bench.rot += Mth.wrapDegrees((bench.tRot - bench.rot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * 0.4F;
        bench.time++;

        // A player coming into range starts a fresh burst
        if (bench.cooldownTicks > 0) bench.cooldownTicks--;
        // ...unless one started too recently
        if (player != null && !bench.lockedOn && bench.cooldownTicks == 0) {
            bench.cooldownTicks = BURST_COOLDOWN_TICKS;
            bench.burstTicks = 0;
            // Picks up from wherever a previous burst had wound down to, rather than dropping back to normal first
            bench.burstStart = bench.burst;
        }
        bench.lockedOn = player != null;

        bench.oBurst = bench.burst;
        if (bench.burstTicks < BURST_UP_TICKS) {
            bench.burst = Mth.lerp(ease((bench.burstTicks + 1) / (float) BURST_UP_TICKS), bench.burstStart, 1.0F);
            bench.burstTicks++;
        } else if (bench.burstTicks < BURST_UP_TICKS + BURST_DOWN_TICKS) {
            bench.burst = 1.0F - ease((bench.burstTicks + 1 - BURST_UP_TICKS) / (float) BURST_DOWN_TICKS);
            bench.burstTicks++;
        } else {
            bench.burst = 0.0F;
        }
        float speed = 1.0F + (BURST_SPEED - 1.0F) * bench.burst;

        bench.oRuneTime = bench.runeTime;
        bench.runeTime += speed;
        bench.oRingTime = bench.ringTime;
        bench.ringTime += 1.0F + (speed - 1.0F) * 0.5F;
    }

    /** Starts and ends gently, so the speed never changes with a jolt. */
    private static float ease(float t) {
        return (1.0F - Mth.cos(Mth.PI * Mth.clamp(t, 0.0F, 1.0F))) * 0.5F;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!mod.isEmpty()) {
            tag.put(MOD_TAG, mod.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mod = tag.contains(MOD_TAG) ? ItemStack.parseOptional(registries, tag.getCompound(MOD_TAG)) : ItemStack.EMPTY;
    }

    // Read from the bench item when it's placed
    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput componentInput) {
        super.applyImplicitComponents(componentInput);
        mod = componentInput.getOrDefault(ModdedEnchants.BENCH_MOD.get(), ItemContainerContents.EMPTY).copyOne();
    }

    // Written back onto the bench item when it's broken (see the copy_components in its loot table)
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!mod.isEmpty()) {
            components.set(ModdedEnchants.BENCH_MOD.get(), ItemContainerContents.fromItems(List.of(mod)));
        }
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove(MOD_TAG);
    }

    // The client needs the mod to draw it
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
