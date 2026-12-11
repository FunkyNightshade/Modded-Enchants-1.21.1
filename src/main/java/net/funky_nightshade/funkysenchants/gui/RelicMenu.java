package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.FunkysConfig;
import net.funky_nightshade.funkysenchants.RelicPuzzle;
import net.funky_nightshade.funkysenchants.item.RelicItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A relic's puzzle, opened by using the relic. The tiles' types never change while it's open; their rotations are
 * synced as data slots and turned with menu button clicks (one id per cell). Each source tile holds a gem slot,
 * in source cell order. The grid's tiles are sized so it fits the square card: 40 px on a 3x3, 32 on a 4x4, 30 on a 5x5.
 * <p>
 * The player's inventory isn't shown. Instead a small bank below the card has a slot each for diamonds, amethyst shards
 * and emeralds: opening the puzzle moves up to a stack of each from the player's inventory into it, and closing it puts
 * them (and any gems in the sources) back.
 */
public class RelicMenu extends AbstractContainerMenu {
    /** The square card's size, and its left edge in the screen. */
    public static final int PANEL_SIZE = 166;
    public static final int PANEL_X = (176 - PANEL_SIZE) / 2;
    /** The card's top edge in the screen: the title sits in the strip above it. */
    public static final int PANEL_Y = 12;
    /** The gem bank below the card: its corner and size. Its slots sit in a row inside a 7 px border. */
    public static final int BANK_W = 3 * 18 + 14;
    public static final int BANK_H = 18 + 14;
    public static final int BANK_X = (176 - BANK_W) / 2;
    public static final int BANK_Y = PANEL_Y + PANEL_SIZE + 2;
    /** The gems the bank holds, one slot each, in order. */
    public static final List<Item> BANK_GEMS = List.of(Items.DIAMOND, Items.AMETHYST_SHARD, Items.EMERALD);

    private final RelicPuzzle puzzle;
    private final List<Integer> types;
    private final ContainerData rotations;
    private final Container gems;
    private final Container bank = new SimpleContainer(BANK_GEMS.size());
    private final InteractionHand hand;
    private final int size;
    private final int beams;
    /** A tile's width in pixels, and where the grid's top-left corner sits in the screen. */
    public final int tile;
    public final int gridX;
    public final int gridY;

    /** Button ids past the cells: the screen asks to crack the solved relic, then (once it's revealed) to collect. */
    public static final int CRACK_BUTTON = 1000;
    public static final int COLLECT_BUTTON = 1001;
    // The reward rolled when it cracks: none, experience points, or levels
    public static final int REWARD_NONE = 0;
    public static final int REWARD_POINTS = 1;
    public static final int REWARD_LEVELS = 2;
    /** Instead of a reward, now and then (if the config allows it): a curse on a random piece of gear. */
    public static final int REWARD_CURSED = 3;
    /** An item (a mod, or something else the relic's rarity can hold), held in {@link #modHeld} (and its hidden slot, so the screen can show it). */
    public static final int REWARD_ITEM = 4;
    private final Container modHeld = new SimpleContainer(1);
    // Synced to the screen: the reward's kind and amount, how many ticks the solve took, and the player's best (fewest
    // ticks) on a relic of this size, this one included
    private final ContainerData reward = new SimpleContainerData(4);
    // Once cracked, nothing turns and the sources are sealed; set on the client as soon as its animation starts
    private boolean cracked;
    // The server's note that the reward still has to be given (when revealed, or when the puzzle closes)
    private boolean owed;

    /** How long a failed (timed out, or closed unsolved) relic can't be used again, in ticks. */
    public static final int PENALTY_TICKS = 15 * 20;
    private final Player player;
    // The relic it was opened from, for its cooldown after a failure
    private final Item relicItem;
    /** The time allowed, in ticks, from the config (15 seconds on a common relic, 30 on an epic, 50 on a legendary). */
    public final int timeLimit;
    // When time runs out, in the server's game time; and the ticks left, synced to the screen
    private long deadline;
    private final ContainerData timeLeft = new SimpleContainerData(1);
    // For each tile, the taps left before a rusty one budges (0 for one that turns freely)
    private final ContainerData stuck;
    // For each tile, the ticks of beam its cobwebs can still take before they burn away (0 for none)
    private final ContainerData webbed;
    /** How long a beam takes to burn away a tile's cobwebs, in ticks. */
    public static final int WEB_BURN_TICKS = 20;
    private boolean failed;

    public RelicMenu(int id, Inventory inventory, RelicPuzzle puzzle, InteractionHand hand) {
        super(FunkysEnchants.RELIC_MENU.get(), id);
        this.puzzle = puzzle;
        this.types = List.copyOf(puzzle.types());
        this.hand = hand;
        this.size = puzzle.size();
        this.beams = puzzle.beams();
        this.gems = new SimpleContainer(Math.max(1, beams));
        this.tile = size <= 3 ? 40 : size == 4 ? 32 : 30;
        // Centred on the card
        this.gridX = PANEL_X + (PANEL_SIZE - size * tile) / 2;
        this.gridY = PANEL_Y + (PANEL_SIZE - size * tile) / 2;
        SimpleContainerData data = new SimpleContainerData(cells());
        for (int cell = 0; cell < cells(); cell++) data.set(cell, puzzle.rotations().get(cell));
        this.rotations = data;
        addDataSlots(rotations);
        addDataSlots(reward);
        this.player = inventory.player;
        this.relicItem = player.getItemInHand(hand).getItem();
        // Capped so it fits the synced value (a short): about 27 minutes
        this.timeLimit = Math.min(32000, Math.max(1, (size <= 3 ? FunkysConfig.RELIC_TIMER_COMMON : size == 4 ? FunkysConfig.RELIC_TIMER_EPIC
                : FunkysConfig.RELIC_TIMER_LEGENDARY).get()));
        timeLeft.set(0, timeLimit);
        addDataSlots(timeLeft);
        // Rusty tiles: stuck for 1 to 3 taps before they budge (any tile but a source, which never turns)
        this.stuck = new SimpleContainerData(cells());
        // Cobwebbed tiles: held fast until a beam reaches them and burns the web away (never a tile that's also rusty)
        this.webbed = new SimpleContainerData(cells());
        if (!player.level().isClientSide) {
            for (int cell = 0; cell < cells(); cell++) {
                if (types.get(cell) == RelicPuzzle.SOURCE) continue;
                if (player.getRandom().nextFloat() < FunkysConfig.RELIC_RUSTY_CHANCE.get()) {
                    stuck.set(cell, 1 + player.getRandom().nextInt(3));
                } else if (player.getRandom().nextFloat() < FunkysConfig.RELIC_COBWEB_TILE_CHANCE.get()) {
                    webbed.set(cell, WEB_BURN_TICKS);
                }
            }
        }
        addDataSlots(stuck);
        addDataSlots(webbed);
        if (!player.level().isClientSide) deadline = player.level().getGameTime() + timeLimit;

        List<Integer> sources = RelicPuzzle.sources(types);
        for (int i = 0; i < beams; i++) {
            int source = sources.get(i);
            addSlot(new Slot(gems, i, gridX + (source % size) * tile + (tile - 16) / 2,
                    gridY + (source / size) * tile + (tile - 16) / 2) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isGem(stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                // Gone with its tile once the relic cracks (the gem goes back to the player on close)
                @Override
                public boolean isActive() {
                    return !cracked;
                }
            });
        }

        for (int i = 0; i < BANK_GEMS.size(); i++) {
            Item gem = BANK_GEMS.get(i);
            addSlot(new Slot(bank, i, BANK_X + 8 + i * 18, BANK_Y + 8) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.is(gem);
                }
            });
        }

        // The mod the relic holds, if it rolls one: never drawn or touched, only there so its item syncs to the screen
        addSlot(new Slot(modHeld, 0, gridX, gridY) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(Player player) {
                return false;
            }

            @Override
            public boolean isActive() {
                return false;
            }
        });

        // Only the server moves the gems; the client hears of them as the slots sync
        if (!inventory.player.level().isClientSide) fillBank(inventory);
    }

    /** Moves up to a stack of each plain gem (no names or other changes) from the inventory into the bank. */
    private void fillBank(Inventory inventory) {
        for (int i = 0; i < BANK_GEMS.size(); i++) {
            ItemStack plain = new ItemStack(BANK_GEMS.get(i));
            int room = plain.getMaxStackSize();
            int taken = 0;
            for (int slot = 0; slot < inventory.getContainerSize() && taken < room; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (!ItemStack.isSameItemSameComponents(stack, plain)) continue;
                int take = Math.min(stack.getCount(), room - taken);
                stack.shrink(take);
                taken += take;
            }
            if (taken > 0) bank.setItem(i, plain.copyWithCount(taken));
        }
    }

    public static RelicMenu fromNetwork(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        InteractionHand hand = buf.readEnum(InteractionHand.class);
        return new RelicMenu(id, inventory, RelicPuzzle.STREAM_CODEC.decode(buf), hand);
    }

    public int size() {
        return size;
    }

    public int cells() {
        return size * size;
    }

    public int beams() {
        return beams;
    }

    public static boolean isGem(ItemStack stack) {
        return stack.is(Items.DIAMOND) || stack.is(Items.AMETHYST_SHARD) || stack.is(Items.EMERALD);
    }

    /** The gem in this source (in source cell order), or {@link RelicPuzzle#NO_GEM} (and so no beam). */
    public int gem(int beam) {
        ItemStack stack = slots.get(beam).getItem();
        if (stack.is(Items.DIAMOND)) return RelicPuzzle.DIAMOND;
        if (stack.is(Items.AMETHYST_SHARD)) return RelicPuzzle.AMETHYST;
        if (stack.is(Items.EMERALD)) return RelicPuzzle.EMERALD;
        return RelicPuzzle.NO_GEM;
    }

    /** The puzzle as it opened: its tiles and the gems its targets ask for (rotations change; see {@link #rotations}). */
    public RelicPuzzle puzzle() {
        return puzzle;
    }

    public int type(int cell) {
        return types.get(cell);
    }

    public int rotation(int cell) {
        return rotations.get(cell);
    }

    public List<Integer> types() {
        return types;
    }

    public List<Integer> rotations() {
        List<Integer> list = new ArrayList<>(cells());
        for (int cell = 0; cell < cells(); cell++) list.add(rotations.get(cell));
        return list;
    }

    /** Whether the relic has cracked (or, on the client, is cracking): the puzzle is over. */
    public boolean cracked() {
        return cracked;
    }

    /** The screen's word that its animation has started, so the sources seal at once without waiting on the server. */
    public void startCracking() {
        cracked = true;
    }

    /** Taps left before this rusty tile budges: 0 once it turns freely. */
    public int stuck(int cell) {
        return stuck.get(cell);
    }

    /** Whether cobwebs still hold this tile in place. */
    public boolean webbed(int cell) {
        return webbed.get(cell) > 0;
    }

    /** How much of this tile's web is left, from 1 (untouched) down to 0 (burned away). */
    public float webLeft(int cell) {
        return webbed.get(cell) / (float) WEB_BURN_TICKS;
    }

    /** The tile types with every webbed tile as -1, which no beam passes: a web stops a beam at its edge. */
    public List<Integer> typesWithWebs() {
        List<Integer> list = new ArrayList<>(types);
        for (int cell = 0; cell < cells(); cell++) if (webbed.get(cell) > 0) list.set(cell, -1);
        return list;
    }

    /**
     * Burns at the cobwebs a beam runs into: the web stops it at its edge and burns down a tick at a time while it's
     * held there, gone after {@link #WEB_BURN_TICKS} (it keeps what's burned if the beam moves off). Any gem's beam
     * does it.
     */
    private void burnWebs() {
        List<RelicPuzzle.Beam> beams = RelicPuzzle.traceAll(typesWithWebs(), rotations());
        Set<Integer> burning = new HashSet<>();
        for (int i = 0; i < beams.size() && i < this.beams; i++) {
            if (gem(i) == RelicPuzzle.NO_GEM) continue;
            List<RelicPuzzle.Segment> segments = beams.get(i).segments();
            if (segments.isEmpty() || beams.get(i).reached()) continue;
            RelicPuzzle.Segment last = segments.get(segments.size() - 1);
            int next = neighbour(last.cell(), last.out());
            if (next >= 0 && webbed.get(next) > 0) burning.add(next);
        }
        // Once a tick each, however many beams are on it
        for (int cell : burning) webbed.set(cell, webbed.get(cell) - 1);
    }

    /** The cell next to this one on that side (0 north, 1 east, 2 south, 3 west), or -1 past the edge or for none. */
    private int neighbour(int cell, int side) {
        int row = cell / size, col = cell % size;
        return switch (side) {
            case 0 -> row > 0 ? cell - size : -1;
            case 1 -> col < size - 1 ? cell + 1 : -1;
            case 2 -> row < size - 1 ? cell + size : -1;
            case 3 -> col > 0 ? cell - 1 : -1;
            default -> -1;
        };
    }

    /** Ticks left before it fails (it stops counting once cracked). */
    public int timeLeft() {
        return timeLeft.get(0);
    }

    /**
     * The clock, run each tick on the server as the menu syncs: time running out (before it cracks) fails the attempt.
     */
    @Override
    public void broadcastChanges() {
        boolean timedOut = false;
        if (!player.level().isClientSide && !cracked && !failed) {
            long left = deadline - player.level().getGameTime();
            timeLeft.set(0, (int) Math.max(0, left));
            timedOut = left <= 0;
            burnWebs();
        }
        super.broadcastChanges();
        if (timedOut && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            fail();
            serverPlayer.playNotifySound(net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE,
                    net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
            serverPlayer.closeContainer();
        }
    }

    /** A failed attempt: the relic (the same kind) can't be opened again for a while. */
    private void fail() {
        if (failed || cracked) return;
        failed = true;
        player.getCooldowns().addCooldown(relicItem, PENALTY_TICKS);
    }

    /** The reward's kind ({@link #REWARD_NONE} until the server has rolled it) and amount. */
    public int rewardKind() {
        return reward.get(0);
    }

    public int rewardAmount() {
        return reward.get(1);
    }

    /** The mod the relic holds (empty unless that's its reward). */
    public ItemStack heldMod() {
        return modHeld.getItem(0);
    }

    /** This relic's rarity, the rarity of the mod it can hold. */
    private net.funky_nightshade.funkysenchants.ModRarity rarity() {
        return size <= 3 ? net.funky_nightshade.funkysenchants.ModRarity.COMMON
                : size == 4 ? net.funky_nightshade.funkysenchants.ModRarity.EPIC
                : net.funky_nightshade.funkysenchants.ModRarity.LEGENDARY;
    }

    /**
     * A random mod of this rarity, from every mod that drops (as JEI shows them, so mods the config switched
     * off are left out), each equally likely; empty if there are none.
     */
    private ItemStack rollMod(Player player, net.funky_nightshade.funkysenchants.ModRarity rarity) {
        var registries = player.level().registryAccess();
        List<ItemStack> pool = new ArrayList<>();
        for (net.funky_nightshade.funkysenchants.ModDropInfo drop : net.funky_nightshade.funkysenchants.ModDropInfo.all(registries)) {
            ItemStack mod = drop.result();
            if (mod.isEmpty() || net.funky_nightshade.funkysenchants.ModRarity.of(mod, registries) != rarity) continue;
            // Each mod once, however many places drop it
            if (pool.stream().noneMatch(other -> ItemStack.isSameItemSameComponents(other, mod))) pool.add(mod.copyWithCount(1));
        }
        return pool.isEmpty() ? ItemStack.EMPTY : pool.get(player.getRandom().nextInt(pool.size()));
    }

    /** The player's best time on a relic of this size (in ticks, this solve included), known once it's cracked. */
    public int bestTicks() {
        return reward.get(3);
    }

    /**
     * Records this solve against the player's best for a relic of this size, kept in their persisted data (so it lasts
     * through death), and returns the best.
     */
    private int recordBest(Player player, int ticks) {
        net.minecraft.nbt.CompoundTag data = player.getPersistentData();
        net.minecraft.nbt.CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        String key = "funkysenchants_relic_best_" + size;
        int best = persisted.contains(key) ? Math.min(persisted.getInt(key), ticks) : ticks;
        persisted.putInt(key, best);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        return best;
    }

    /** How many ticks the solve took (known once it's cracked). */
    public int ticksTaken() {
        return reward.get(2);
    }

    /** Whether every beam lights its own target, going by the server's rotations and the gems in the sources. */
    private boolean solvedNow() {
        List<Integer> beamGems = new ArrayList<>();
        for (int i = 0; i < beams; i++) beamGems.add(gem(i));
        return puzzle.solved(RelicPuzzle.traceAll(typesWithWebs(), rotations()), beamGems);
    }

    /**
     * Button ids up to the cell count turn that tile a quarter clockwise, and the next as many turn it anticlockwise
     * (the relic remembers either). Past them,
     * {@link #CRACK_BUTTON} cracks a solved relic: it's used up and its reward rolled (50 to 200 experience points, or
     * 1 to 3 levels, all set in the config; or, if allowed, a curse instead); {@link #COLLECT_BUTTON} gives that reward once the screen has revealed it.
     */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == CRACK_BUTTON) {
            if (cracked || failed || !solvedNow()) return false;
            cracked = true;
            ItemStack relic = player.getItemInHand(hand);
            // Kept in creative, so it can be opened again
            if (relic.getItem() instanceof RelicItem && !player.getAbilities().instabuild) relic.shrink(1);
            reward.set(2, (int) (timeLimit - Math.max(0, deadline - player.level().getGameTime())));
            reward.set(3, recordBest(player, reward.get(2)));
            var random = player.getRandom();
            ItemStack held = ItemStack.EMPTY;
            if (FunkysConfig.RELIC_CURSES_ALLOWED.get() && random.nextFloat() < FunkysConfig.RELIC_CURSE_CHANCE.get()) {
                reward.set(0, REWARD_CURSED);
                reward.set(1, 0);
            } else if (!(held = rollItem(player)).isEmpty()) {
                reward.set(0, REWARD_ITEM);
                reward.set(1, held.getCount());
                modHeld.setItem(0, held);
            } else if (random.nextFloat() < FunkysConfig.RELIC_LEVELS_CHANCE.get()) {
                reward.set(0, REWARD_LEVELS);
                reward.set(1, size <= 3 ? roll(random, FunkysConfig.RELIC_LEVELS_MIN_COMMON.get(), FunkysConfig.RELIC_LEVELS_MAX_COMMON.get())
                        : size == 4 ? roll(random, FunkysConfig.RELIC_LEVELS_MIN_EPIC.get(), FunkysConfig.RELIC_LEVELS_MAX_EPIC.get())
                        : roll(random, FunkysConfig.RELIC_LEVELS_MIN_LEGENDARY.get(), FunkysConfig.RELIC_LEVELS_MAX_LEGENDARY.get()));
            } else {
                reward.set(0, REWARD_POINTS);
                reward.set(1, size <= 3 ? roll(random, FunkysConfig.RELIC_POINTS_MIN_COMMON.get(), FunkysConfig.RELIC_POINTS_MAX_COMMON.get())
                        : size == 4 ? roll(random, FunkysConfig.RELIC_POINTS_MIN_EPIC.get(), FunkysConfig.RELIC_POINTS_MAX_EPIC.get())
                        : roll(random, FunkysConfig.RELIC_POINTS_MIN_LEGENDARY.get(), FunkysConfig.RELIC_POINTS_MAX_LEGENDARY.get()));
            }
            owed = true;
            return true;
        }
        if (id == COLLECT_BUTTON) {
            giveReward(player);
            return true;
        }
        if (cracked || failed || id < 0 || id >= cells() * 2) return false;
        int cell = id % cells();
        int turn = id < cells() ? 1 : 3;
        // Sources are locked, beaming along their paths
        if (types.get(cell) == RelicPuzzle.SOURCE) return false;
        // Cobwebs hold a tile fast until a beam burns them away
        if (webbed.get(cell) > 0) return false;
        // A rusty tile only shifts a little and settles back; enough taps work it free
        if (stuck.get(cell) > 0) {
            stuck.set(cell, stuck.get(cell) - 1);
            return true;
        }
        rotations.set(cell, (rotations.get(cell) + turn) % 4);
        ItemStack relic = player.getItemInHand(hand);
        if (relic.getItem() instanceof RelicItem) {
            relic.set(FunkysEnchants.RELIC_PUZZLE.get(), new RelicPuzzle(types, rotations(), puzzle.gems()));
        }
        return true;
    }

    /**
     * The item the relic holds instead of experience, if one comes up: its rarity's loot list in the config, each
     * entry's chance checked in turn (a mod entry with no mods to give is passed over). Empty if none comes up.
     */
    private ItemStack rollItem(Player player) {
        var random = player.getRandom();
        List<net.funky_nightshade.funkysenchants.RelicLoot> loot = (size <= 3 ? FunkysConfig.RELIC_LOOT_COMMON
                : size == 4 ? FunkysConfig.RELIC_LOOT_EPIC : FunkysConfig.RELIC_LOOT_LEGENDARY).get();
        for (net.funky_nightshade.funkysenchants.RelicLoot entry : loot) {
            if (random.nextFloat() >= entry.chance()) continue;
            int count = roll(random, entry.min(), entry.max());
            if (entry.item() == null) {
                ItemStack mod = rollMod(player, entry.rarity() != null ? entry.rarity() : rarity());
                if (!mod.isEmpty()) return mod;
                continue;
            }
            Item item = entry.resolve().orElse(null);
            if (item != null && item != Items.AIR) return entry.stack(item, count);
        }
        return ItemStack.EMPTY;
    }

    /** A whole number from min to max, both included (either way round, if the config has them backwards). */
    private static int roll(net.minecraft.util.RandomSource random, int min, int max) {
        int low = Math.min(min, max), high = Math.max(min, max);
        return low + random.nextInt(high - low + 1);
    }

    private void giveReward(Player player) {
        if (!owed) return;
        owed = false;
        if (reward.get(0) == REWARD_POINTS) player.giveExperiencePoints(reward.get(1));
        else if (reward.get(0) == REWARD_LEVELS) player.giveExperienceLevels(reward.get(1));
        else if (reward.get(0) == REWARD_CURSED) curse(player);
        else if (reward.get(0) == REWARD_ITEM) {
            ItemStack mod = modHeld.removeItemNoUpdate(0);
            if (!mod.isEmpty() && !player.getInventory().add(mod)) player.drop(mod, false);
        }
    }

    /**
     * The curse, with the sound of being cursed by a witch's potion (an elder guardian's curse). When there's nothing it
     * can curse (no gear that takes one, or the witch essence shrugging it off), the sound still plays.
     */
    private static void curse(Player player) {
        boolean cursable = !net.funky_nightshade.funkysenchants.MobEssence.is(player, net.funky_nightshade.funkysenchants.MobEssence.WITCH)
                && !net.funky_nightshade.funkysenchants.item.CursingPotionItem.targets(player).isEmpty();
        if (cursable) {
            // Plays the curse sound itself
            net.funky_nightshade.funkysenchants.item.CursingPotionItem.applyTo(player);
        } else {
            player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ELDER_GUARDIAN_CURSE,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.0F);
        }
    }

    /**
     * Shift-click: a gem in a source goes back to its bank slot; one from the bank goes into the first empty source
     * (a single gem, not the stack).
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        if (index < beams) {
            ItemStack original = stack.copy();
            if (!moveItemStackTo(stack, beams, slots.size(), false)) return ItemStack.EMPTY;
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
            return original;
        }
        if (cracked) return ItemStack.EMPTY;
        for (int source = 0; source < beams; source++) {
            Slot target = slots.get(source);
            if (!target.hasItem()) {
                target.setByPlayer(stack.split(1));
                slot.setChanged();
                break;
            }
        }
        // Empty, so the click doesn't repeat and empty the whole stack into the sources
        return ItemStack.EMPTY;
    }

    /**
     * Number-key swaps would reach the hidden inventory (and the relic in hand), so they're off here. Clicking a source
     * swaps easily: with a gem in hand, one of it goes in and the gem that was there goes home to the bank; a right
     * click with an empty hand sends its gem home too.
     */
    @Override
    public void clicked(int slotId, int button, ClickType type, Player player) {
        if (type == ClickType.SWAP) return;
        if (type == ClickType.PICKUP && slotId >= 0 && slotId < beams && !cracked) {
            Slot slot = slots.get(slotId);
            ItemStack carried = getCarried();
            ItemStack old = slot.getItem();
            if (isGem(carried)) {
                // Already holding that gem: nothing to swap
                if (old.is(carried.getItem())) return;
                slot.setByPlayer(carried.split(1));
                if (carried.isEmpty()) setCarried(ItemStack.EMPTY);
                if (!old.isEmpty()) sendHome(player, old);
                return;
            }
            if (carried.isEmpty() && button == 1 && !old.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
                sendHome(player, old);
                return;
            }
        }
        super.clicked(slotId, button, type, player);
    }

    /** Puts a gem taken out of a source back in its bank slot, or in hand, or in the inventory if neither has room. */
    private void sendHome(Player player, ItemStack gem) {
        for (int i = 0; i < BANK_GEMS.size(); i++) {
            if (!gem.is(BANK_GEMS.get(i))) continue;
            Slot home = slots.get(beams + i);
            ItemStack there = home.getItem();
            if (there.isEmpty()) {
                home.setByPlayer(gem);
                return;
            }
            if (ItemStack.isSameItemSameComponents(there, gem) && there.getCount() < there.getMaxStackSize()) {
                there.grow(gem.getCount());
                home.setChanged();
                return;
            }
        }
        if (getCarried().isEmpty()) setCarried(gem);
        else player.getInventory().placeItemBackInInventory(gem);
    }

    /** Stays open once cracked, though the relic it came from is gone. */
    @Override
    public boolean stillValid(Player player) {
        return cracked || player.getItemInHand(hand).getItem() instanceof RelicItem;
    }

    /**
     * The gems, in the sources and the bank, go back to the player's inventory when the puzzle closes; a reward not
     * yet collected (closed before it was revealed) is given now.
     */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) {
            giveReward(player);
            // Closing it unsolved counts as a failed attempt too (otherwise closing would just roll a new puzzle)
            fail();
        }
        clearContainer(player, gems);
        clearContainer(player, bank);
    }
}
