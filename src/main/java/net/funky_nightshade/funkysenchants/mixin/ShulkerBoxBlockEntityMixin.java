package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CapacityShulker;
import net.funky_nightshade.funkysenchants.EndboundEffect;
import net.funky_nightshade.funkysenchants.ShulkerBoxBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.funky_nightshade.funkysenchants.gui.CapacityShulkerMenu;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.IntStream;

/**
 * Capacity's extra rows on a placed shulker box (see {@link CapacityShulker}): its storage grows to fit, saves its
 * size, opens in a menu that tall, and lets hoppers reach every row. An Endbound box lets hoppers reach none of its own,
 * since it opens onto an ender chest (see {@link EndboundEffect}). Attraction and Curse of Eviction run from its tick
 * (see {@link ShulkerBoxBehaviour}), opening and closing its lid as one more opener.
 */
@Mixin(ShulkerBoxBlockEntity.class)
public abstract class ShulkerBoxBlockEntityMixin implements CapacityShulker, ShulkerBoxBehaviour.Lid {
    @Unique
    private static final String ROWS_TAG = "funkysenchants:rows";
    @Unique
    private static final int[] NO_SLOTS = new int[0];

    @Shadow
    private NonNullList<ItemStack> itemStacks;
    @Shadow
    private int openCount;

    @Unique
    private int funkysenchants$rows = VANILLA_ROWS;
    @Unique
    private int[] funkysenchants$slots;
    @Unique
    private final ShulkerBoxBehaviour funkysenchants$behaviour = new ShulkerBoxBehaviour();
    @Unique
    private boolean funkysenchants$vacuuming;
    @Unique
    private static final String FREED_TAG = "funkysenchants:freed";
    @Unique
    private static final String EJECT_TAG = "funkysenchants:eject";
    @Unique
    private final java.util.List<ItemStack> funkysenchants$toEject = new java.util.ArrayList<>();

    @Override
    public java.util.List<ItemStack> funkysenchants$toEject() {
        return funkysenchants$toEject;
    }
    @Unique
    private final java.util.Set<java.util.UUID> funkysenchants$freed = new java.util.HashSet<>();
    @Unique
    private static final String PLACER_TAG = "funkysenchants:placer";
    @Unique
    private java.util.UUID funkysenchants$placer;

    @Override
    public java.util.UUID funkysenchants$placer() {
        return funkysenchants$placer;
    }

    @Override
    public void funkysenchants$setPlacer(java.util.UUID placer) {
        funkysenchants$placer = placer;
    }

    @Unique
    private int funkysenchants$chainTarget = -1;
    @Unique
    private long funkysenchants$chainStart;

    /**
     * Clients learn a box's components (its mods), which vanilla never sends them, so they can draw what its mods
     * show: Containment's heavy core. Sent as the box comes into view and whenever it's updated. Only the components
     * go: a client has no use for what the box holds, and loading this leaves its rows as they are.
     */
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ShulkerBoxBlockEntity self = (ShulkerBoxBlockEntity) (Object) this;
        if (!self.components().isEmpty()) {
            net.minecraft.core.component.DataComponentMap.CODEC
                    .encodeStart(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), self.components())
                    .result().ifPresent(components -> tag.put("components", components));
        }
        return tag;
    }

    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create((ShulkerBoxBlockEntity) (Object) this);
    }

    @Override
    public ShulkerBoxBehaviour funkysenchants$behaviour() {
        return funkysenchants$behaviour;
    }

    @Override
    public java.util.Set<java.util.UUID> funkysenchants$freed() {
        return funkysenchants$freed;
    }

    @Override
    public int funkysenchants$chainTarget() {
        return funkysenchants$chainTarget;
    }

    @Override
    public long funkysenchants$chainStart() {
        return funkysenchants$chainStart;
    }

    @Override
    public boolean funkysenchants$vacuuming() {
        return funkysenchants$vacuuming;
    }

    // Attraction's start and stop, sent to clients nearby so its sound loops for as long as it pulls
    @Inject(method = "triggerEvent", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$vacuumEvent(int id, int param, CallbackInfoReturnable<Boolean> callback) {
        ShulkerBoxBlockEntity self = (ShulkerBoxBlockEntity) (Object) this;
        // Containment's chains setting out for a creature, or drawn back, for clients to draw
        if (id == net.funky_nightshade.funkysenchants.Containment.CHAIN_EVENT) {
            funkysenchants$chainTarget = param;
            funkysenchants$chainStart = self.getLevel() == null ? 0 : self.getLevel().getGameTime();
            if (param >= 0 && self.getLevel() != null && self.getLevel().isClientSide) {
                net.funky_nightshade.funkysenchants.ContainmentChains.track(self);
            }
            callback.setReturnValue(true);
            return;
        }
        if (id != ShulkerBoxBehaviour.VACUUM_EVENT) return;
        funkysenchants$vacuuming = param != 0;
        if (funkysenchants$vacuuming && self.getLevel() != null && self.getLevel().isClientSide) {
            net.funky_nightshade.funkysenchants.AttractionSound.play(self);
        }
        callback.setReturnValue(true);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private static void funkysenchants$behave(Level level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box,
                                              CallbackInfo callback) {
        if (level instanceof ServerLevel serverLevel && !box.isRemoved()) {
            ((ShulkerBoxBlockEntityMixin) (Object) box).funkysenchants$behaviour.tick(serverLevel, pos, state, box);
        }
    }

    // As vanilla's startOpen and stopOpen, for an opener that isn't a player
    @Override
    public void funkysenchants$openLid() {
        ShulkerBoxBlockEntity self = (ShulkerBoxBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || self.isRemoved()) return;
        if (openCount < 0) openCount = 0;
        openCount++;
        level.blockEvent(self.getBlockPos(), self.getBlockState().getBlock(), 1, openCount);
        if (openCount == 1) {
            level.gameEvent(null, GameEvent.CONTAINER_OPEN, self.getBlockPos());
            level.playSound(null, self.getBlockPos(), SoundEvents.SHULKER_BOX_OPEN, SoundSource.BLOCKS, 0.5F,
                    level.random.nextFloat() * 0.1F + 0.9F);
        }
    }

    @Override
    public void funkysenchants$closeLid() {
        ShulkerBoxBlockEntity self = (ShulkerBoxBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || self.isRemoved()) return;
        openCount--;
        level.blockEvent(self.getBlockPos(), self.getBlockState().getBlock(), 1, openCount);
        if (openCount <= 0) {
            level.gameEvent(null, GameEvent.CONTAINER_CLOSE, self.getBlockPos());
            level.playSound(null, self.getBlockPos(), SoundEvents.SHULKER_BOX_CLOSE, SoundSource.BLOCKS, 0.5F,
                    level.random.nextFloat() * 0.1F + 0.9F);
        }
    }

    @Override
    public int funkysenchants$rows() {
        return funkysenchants$rows;
    }

    @Override
    public int funkysenchants$openers() {
        return openCount;
    }

    @Override
    public void funkysenchants$setRows(int rows) {
        int held = 0;
        for (int slot = itemStacks.size() - 1; slot >= 0; slot--) {
            if (!itemStacks.get(slot).isEmpty()) {
                held = slot / COLUMNS + 1;
                break;
            }
        }
        rows = Math.clamp(Math.max(rows, held), VANILLA_ROWS, MAX_ROWS);
        // Placed from an item: its mods are read again
        funkysenchants$behaviour.forget();
        funkysenchants$rows = rows;
        funkysenchants$slots = null;
        if (itemStacks.size() == rows * COLUMNS) return;
        NonNullList<ItemStack> resized = NonNullList.withSize(rows * COLUMNS, ItemStack.EMPTY);
        for (int slot = 0; slot < Math.min(itemStacks.size(), resized.size()); slot++) resized.set(slot, itemStacks.get(slot));
        itemStacks = resized;
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void funkysenchants$saveRows(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        if (funkysenchants$rows > VANILLA_ROWS) tag.putByte(ROWS_TAG, (byte) funkysenchants$rows);
        if (!funkysenchants$toEject.isEmpty()) {
            net.minecraft.nbt.ListTag eject = new net.minecraft.nbt.ListTag();
            for (ItemStack stack : funkysenchants$toEject) eject.add(stack.save(registries));
            tag.put(EJECT_TAG, eject);
        }
        if (funkysenchants$placer != null) tag.putUUID(PLACER_TAG, funkysenchants$placer);
        if (!funkysenchants$freed.isEmpty()) {
            net.minecraft.nbt.ListTag freed = new net.minecraft.nbt.ListTag();
            for (java.util.UUID uuid : funkysenchants$freed) freed.add(net.minecraft.nbt.NbtUtils.createUUID(uuid));
            tag.put(FREED_TAG, freed);
        }
    }

    // Sized before the items load, which only fills slots that exist
    @Inject(method = "loadFromTag", at = @At("HEAD"))
    private void funkysenchants$loadRows(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        funkysenchants$behaviour.forget();
        if (tag.contains(ROWS_TAG)) funkysenchants$setRows(tag.getByte(ROWS_TAG));
        funkysenchants$toEject.clear();
        for (net.minecraft.nbt.Tag saved : tag.getList(EJECT_TAG, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            ItemStack.parse(registries, saved).ifPresent(funkysenchants$toEject::add);
        }
        funkysenchants$placer = tag.hasUUID(PLACER_TAG) ? tag.getUUID(PLACER_TAG) : null;
        funkysenchants$freed.clear();
        for (net.minecraft.nbt.Tag uuid : tag.getList(FREED_TAG, net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
            funkysenchants$freed.add(net.minecraft.nbt.NbtUtils.loadUUID(uuid));
        }
    }

    @Inject(method = "getSlotsForFace", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$slotsForFace(Direction side, CallbackInfoReturnable<int[]> callback) {
        // Endbound opens onto an ender chest, Containment holds a creature: neither box's own inventory is reachable
        if (EndboundEffect.isEndbound((ShulkerBoxBlockEntity) (Object) this)
                || net.funky_nightshade.funkysenchants.Containment.has((ShulkerBoxBlockEntity) (Object) this)) {
            callback.setReturnValue(NO_SLOTS);
        } else if (itemStacks.size() > VANILLA_ROWS * COLUMNS) {
            if (funkysenchants$slots == null || funkysenchants$slots.length != itemStacks.size()) {
                funkysenchants$slots = IntStream.range(0, itemStacks.size()).toArray();
            }
            callback.setReturnValue(funkysenchants$slots);
        }
    }

    @Inject(method = "createMenu", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$tallMenu(int id, Inventory inventory, CallbackInfoReturnable<AbstractContainerMenu> callback) {
        int rows = itemStacks.size() / COLUMNS;
        if (rows > VANILLA_ROWS) {
            callback.setReturnValue(CapacityShulkerMenu.create(rows, id, inventory, (ShulkerBoxBlockEntity) (Object) this));
        }
    }
}
