package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.ModRarity;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Holds a mod placed into the infuser, floating above it the way the book floats above an enchanting table.
 * Right-clicking starts an infusion: the player's experience flies into the mod as orbs while their XP bar drains,
 * then the rune ring spirals up and back down into the mod, which pops out one level higher.
 */
public class ModInfuserEntity extends BlockEntity {
    private static final String MOD_TAG = "Mod";
    private static final String INFUSING_TAG = "Infusing";
    private static final String START_TAG = "InfuseStart";
    private static final String PLAYER_TAG = "InfusePlayer";
    private static final String TOTAL_XP_TAG = "InfuseTotalXp";
    private static final String DRAINED_XP_TAG = "InfuseDrainedXp";

    // ---- infusion timeline, in ticks from the start; shared with the renderer ----
    /** A new orb leaves the player this often... */
    public static final int ORB_INTERVAL = 2;
    /** ...for this long, draining their XP bar in step with the orbs leaving. */
    public static final int DRAIN_TICKS = 64;
    /** How long each orb takes to fly from the player into the mod. */
    public static final int ORB_FLIGHT_TICKS = 16;
    /** The runes break out of their ring once the last orb has landed. */
    public static final int RUNES_START = DRAIN_TICKS + ORB_FLIGHT_TICKS;
    /** Runes in the ring around the mod. */
    public static final int RUNE_COUNT = 14;
    /** How long the runes take to leave the ring and line up on the spiral. */
    public static final int RUNE_BREAK_TICKS = 10;
    /** How long each rune takes to climb the spiral... */
    public static final int RUNE_ASCEND_TICKS = 35;
    /** ...each setting off this much later than the one in front, so they follow the leader up as a trail. */
    public static final float RUNE_STAGGER = 1.5F;
    /** How long the runes circle at the top once the last one has arrived. */
    public static final int RUNE_HOVER_TICKS = 6;
    /** How long each rune takes to dive back into the mod. */
    public static final int RUNE_DESCEND_TICKS = 12;
    /** When the first rune dives, counted from {@link #RUNES_START}. */
    public static final float RUNE_DESCEND_START =
            RUNE_BREAK_TICKS + RUNE_ASCEND_TICKS + RUNE_STAGGER * (RUNE_COUNT - 1) + RUNE_HOVER_TICKS;
    /** The whole infusion: the mod drops out a moment after the last rune has disappeared into it. */
    public static final int INFUSE_TICKS =
            RUNES_START + Mth.ceil(RUNE_DESCEND_START + RUNE_STAGGER * (RUNE_COUNT - 1) + RUNE_DESCEND_TICKS) + 4;

    /** The player stops paying (and gets back what they've paid) if they wander further than this. */
    private static final double MAX_PLAYER_DISTANCE = 32.0;

    private ItemStack mod = ItemStack.EMPTY;

    // Infusion state; synced to the client so it can draw the orbs, the spin and the runes
    private boolean infusing;
    private long infuseStart;
    @Nullable
    private UUID infusingPlayer;
    // Experience points to take from the player, and how many have been taken so far
    private long totalXp;
    private long drainedXp;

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

    public ModInfuserEntity(BlockPos pos, BlockState blockState) {
        super(ModdedEnchants.MOD_INFUSER_BE.get(), pos, blockState);
    }

    /** The mod in the infuser, or empty. */
    public ItemStack getMod() {
        return mod;
    }

    public boolean isInfusing() {
        return infusing;
    }

    /** The game time the current infusion started at. */
    public long getInfuseStart() {
        return infuseStart;
    }

    /** The player paying for the current infusion, if they're in this level. */
    @Nullable
    public Player getInfusingPlayer() {
        return level != null && infusingPlayer != null ? level.getPlayerByUUID(infusingPlayer) : null;
    }

    /** Any mod can sit in the infuser; tainted and cursed ones are only for show and can't be infused. */
    public static boolean accepts(ItemStack stack) {
        return stack.is(ModdedEnchants.ENCHANT_MOD_ITEM.get()) || stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get());
    }

    /** Tainted and cursed mods can be displayed but never levelled up. */
    private static boolean isCosmeticOnly(ItemStack stack, Level level) {
        return stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())
                || ModRarity.of(stack, level.registryAccess()) == ModRarity.CURSE;
    }

    // ---- interaction (server side) ----

    /** Places one of {@code stack} into the empty infuser. */
    public void insert(ItemStack stack) {
        mod = stack.copyWithCount(1);
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        sync();
    }

    /**
     * Swaps the held mod with the one in the infuser, unless it's being infused. Returns what the player's hand should
     * hold afterwards.
     */
    public ItemStack swap(Player player, ItemStack held) {
        if (infusing) {
            player.displayClientMessage(Component.translatable("message.moddedenchants.mod_infuser.locked"), true);
            return held;
        }
        ItemStack old = mod;
        mod = held.copyWithCount(1);
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        sync();
        // Takes one from the hand and puts the old mod there, or in the inventory if the hand still holds more
        return ItemUtils.createFilledResult(held, player, old);
    }

    /** Gives the mod back to the player, unless it's being infused. */
    public void remove(Player player) {
        if (mod.isEmpty()) return;
        if (infusing) {
            player.displayClientMessage(Component.translatable("message.moddedenchants.mod_infuser.locked"), true);
            return;
        }
        ItemStack stack = mod;
        mod = ItemStack.EMPTY;
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        sync();
    }

    /** Starts infusing the mod if it can go up a level and the player has the levels to pay for it. */
    public void tryStart(Player player) {
        if (mod.isEmpty() || infusing || level == null) return;

        EnchantMod enchantMod = mod.get(ModdedEnchants.ENCHANT_MOD.get());
        if (enchantMod == null || isCosmeticOnly(mod, level)) {
            player.displayClientMessage(Component.translatable("message.moddedenchants.mod_infuser.not_upgradable"), true);
            return;
        }
        if (enchantMod.level() >= maxModLevel(mod, level)) {
            player.displayClientMessage(Component.translatable("message.moddedenchants.mod_infuser.max_level"), true);
            return;
        }
        long cost = upgradeCost(enchantMod);
        boolean free = player.hasInfiniteMaterials();
        if (!free && player.experienceLevel < cost) {
            player.displayClientMessage(
                    Component.translatable("message.moddedenchants.mod_infuser.not_enough_levels", cost), true);
            return;
        }

        infusing = true;
        infuseStart = level.getGameTime();
        infusingPlayer = player.getUUID();
        // Creative players still get the show, but don't pay for it
        totalXp = free ? 0 : pointsFor(player.experienceLevel, player.experienceProgress)
                - pointsFor(player.experienceLevel - (int) cost, player.experienceProgress);
        drainedXp = 0;
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0F, 1.0F);
        sync();
    }

    /** Called when the infuser is broken: drops the mod and whatever experience had been paid in. */
    public void dropContents() {
        if (level == null || level.isClientSide) return;
        if (!mod.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                    worldPosition.getZ() + 0.5, mod);
            mod = ItemStack.EMPTY;
        }
        refundXp();
        infusing = false;
    }

    // ---- ticking ----

    public static void serverTick(Level level, BlockPos pos, BlockState state, ModInfuserEntity infuser) {
        if (!infuser.infusing || infuser.mod.isEmpty()) return;
        long t = level.getGameTime() - infuser.infuseStart;

        // Takes the player's experience in step with the orbs leaving them
        if (infuser.drainedXp < infuser.totalXp) {
            Player player = infuser.getInfusingPlayer();
            if (player == null || !player.isAlive()
                    || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_PLAYER_DISTANCE * MAX_PLAYER_DISTANCE) {
                infuser.interrupt(player);
                return;
            }
            long target = t >= DRAIN_TICKS ? infuser.totalXp : infuser.totalXp * Math.max(t, 0) / DRAIN_TICKS;
            long amount = target - infuser.drainedXp;
            if (amount > 0) {
                // They spent their levels on something else partway through
                if (pointsFor(player.experienceLevel, player.experienceProgress) < amount) {
                    infuser.interrupt(player);
                    return;
                }
                player.giveExperiencePoints((int) -amount);
                infuser.drainedXp += amount;
                infuser.setChanged();
            }
        }

        // The orbs being soaked up by the mod
        if (t >= ORB_FLIGHT_TICKS && t <= RUNES_START && t % 4 == 0) {
            level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.3F,
                    0.6F + level.random.nextFloat() * 0.8F);
        }
        if (t >= INFUSE_TICKS) infuser.finish();
    }

    /** Levels the mod up and pops it out of the infuser. */
    private void finish() {
        if (level == null) return;
        EnchantMod enchantMod = mod.get(ModdedEnchants.ENCHANT_MOD.get());
        if (enchantMod != null) {
            mod.set(ModdedEnchants.ENCHANT_MOD.get(), enchantMod.withLevel(enchantMod.level() + 1));
        }
        ItemEntity drop = new ItemEntity(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1,
                worldPosition.getZ() + 0.5, mod);
        drop.setDeltaMovement(0.0, 0.2, 0.0);
        level.addFreshEntity(drop);
        level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);

        mod = ItemStack.EMPTY;
        clearInfusion();
        sync();
    }

    /** Stops the infusion part way, giving back what's been paid; the mod stays in the infuser. */
    private void interrupt(@Nullable Player player) {
        refundXp();
        clearInfusion();
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.moddedenchants.mod_infuser.interrupted"), true);
        }
        sync();
    }

    private void refundXp() {
        if (drainedXp > 0 && level instanceof ServerLevel serverLevel) {
            ExperienceOrb.award(serverLevel, Vec3.atCenterOf(worldPosition).add(0.0, 0.5, 0.0),
                    (int) Math.min(drainedXp, Integer.MAX_VALUE));
        }
        drainedXp = 0;
    }

    private void clearInfusion() {
        infusing = false;
        infusingPlayer = null;
        totalXp = 0;
        drainedXp = 0;
    }

    private void sync() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Turns the mod toward the nearest player, or lets it drift round slowly when there is none. */
    public static void animationTick(Level level, BlockPos pos, BlockState state, ModInfuserEntity bench) {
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
    public static float ease(float t) {
        return (1.0F - Mth.cos(Mth.PI * Mth.clamp(t, 0.0F, 1.0F))) * 0.5F;
    }

    // ---- upgrade rules (the same as the old menu's) ----

    private static int maxModLevel(ItemStack stack, Level level) {
        SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());
        if (special != null) return special.maxLevel();
        EnchantMod mod = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return 0;

        ModSettings settings = ModSettingsManager.get(mod.enchantment());
        if (settings.maxLevel() > 0) return settings.maxLevel();

        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .get(mod.enchantment())
                .map(holder -> holder.value().getMaxLevel())
                .orElse(1);
    }

    /** 4 levels to reach level 2, doubling each level after. */
    private static long upgradeCost(EnchantMod mod) {
        if (mod.level() >= 62) return Long.MAX_VALUE;
        return 4L << (mod.level() - 1);
    }

    /** Total experience points a player at this level and bar progress has, the way vanilla counts them. */
    private static long pointsFor(int level, float progress) {
        long l = Math.max(level, 0);
        long atLevel;
        if (l <= 16) atLevel = l * l + 6 * l;
        else if (l <= 31) atLevel = (5 * l * l - 81 * l + 720) / 2;
        else atLevel = (9 * l * l - 325 * l + 4440) / 2;
        long needed = l >= 30 ? 112 + (l - 30) * 9 : l >= 15 ? 37 + (l - 15) * 5 : 7 + l * 2;
        return atLevel + Math.round(progress * needed);
    }

    // ---- saving and syncing ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!mod.isEmpty()) {
            tag.put(MOD_TAG, mod.save(registries));
        }
        // Always written, even when false: NeoForge ignores an empty update packet, so an emptied infuser would
        // otherwise never tell the client its mod is gone
        tag.putBoolean(INFUSING_TAG, infusing);
        if (infusing) {
            tag.putLong(START_TAG, infuseStart);
            if (infusingPlayer != null) tag.putUUID(PLAYER_TAG, infusingPlayer);
            tag.putLong(TOTAL_XP_TAG, totalXp);
            tag.putLong(DRAINED_XP_TAG, drainedXp);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mod = tag.contains(MOD_TAG) ? ItemStack.parseOptional(registries, tag.getCompound(MOD_TAG)) : ItemStack.EMPTY;
        infusing = tag.getBoolean(INFUSING_TAG);
        infuseStart = tag.getLong(START_TAG);
        infusingPlayer = tag.hasUUID(PLAYER_TAG) ? tag.getUUID(PLAYER_TAG) : null;
        totalXp = tag.getLong(TOTAL_XP_TAG);
        drainedXp = tag.getLong(DRAINED_XP_TAG);
    }

    // The client needs the mod and the infusion state to draw them
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
