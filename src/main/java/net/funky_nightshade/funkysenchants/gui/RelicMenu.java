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
 * The player's inventory isn't shown. Instead a bank below the card has nine slots, each taking any lens: opening the
 * puzzle fills it from the player's inventory (see {@link #fillBank}), and closing it puts them (and any lenses in the
 * sources) back. Every lens set in a source wears a point when the relic cracks.
 */
public class RelicMenu extends AbstractContainerMenu {
    /** The square card's size, and its left edge in the screen. */
    public static final int PANEL_SIZE = 166;
    public static final int PANEL_X = (176 - PANEL_SIZE) / 2;
    /** The card's top edge in the screen: the title sits in the strip above it. */
    public static final int PANEL_Y = 12;
    /** The gems, in the order the bank fills with their lenses, and how many of each it takes first. */
    public static final int[] BANK_GEMS = {RelicPuzzle.DIAMOND, RelicPuzzle.AMETHYST, RelicPuzzle.EMERALD};
    public static final int PER_GEM = 3;
    /** The bank's slots: any lens goes in any of them. */
    public static final int BANK_SLOTS = 9;
    /** The lens bank below the card: its corner and size. Its slots sit in a row inside a 7 px border. */
    public static final int BANK_W = BANK_SLOTS * 18 + 14;
    public static final int BANK_H = 18 + 14;
    public static final int BANK_X = (176 - BANK_W) / 2;
    public static final int BANK_Y = PANEL_Y + PANEL_SIZE + 2;

    private final RelicPuzzle puzzle;
    private final List<Integer> types;
    private final ContainerData rotations;
    private final Container gems;
    private final Container bank = new SimpleContainer(BANK_SLOTS);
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

    /** How long a failed (timed out, or closed unsolved) relic can't be used again, in ticks (config). */
    public static int penaltyTicks() {
        return FunkysConfig.RELIC_FAILURE_LOCKOUT.get();
    }
    private final Player player;
    // The relic it was opened from, for its cooldown after a failure
    private final Item relicItem;
    // The loot table the relic was found in (null for one from anywhere else), which its reward can come from
    private final net.minecraft.resources.ResourceLocation source;
    /** The time allowed, in ticks, from the config (15 seconds on a common relic, 30 on an epic, 50 on a legendary). */
    public final int timeLimit;
    // When time runs out, in the server's game time; and the ticks left, synced to the screen
    private long deadline;
    private final ContainerData timeLeft = new SimpleContainerData(1);
    // For each tile, the taps left before a rusty one budges (0 for one that turns freely)
    private final ContainerData stuck;
    // For each tile, the ticks of beam its cobwebs can still take before they burn away (0 for none)
    private final ContainerData webbed;
    /** How long a beam takes to burn away a tile's cobwebs, in ticks (config). */
    public static final int WEB_BURN_TICKS = 20;
    /** How long a tile takes to turn on the screen, in ticks (half a second). */
    public static final int TURN_TICKS = 10;
    // When each tile last turned, in game time
    private final long[] turnedAt;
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
        this.source = player.getItemInHand(hand).get(FunkysEnchants.RELIC_SOURCE.get());
        // Capped so it fits the synced value (a short): about 27 minutes
        this.timeLimit = Math.min(32000, Math.max(1, (size <= 3 ? FunkysConfig.RELIC_TIMER_COMMON : size == 4 ? FunkysConfig.RELIC_TIMER_EPIC
                : FunkysConfig.RELIC_TIMER_LEGENDARY).get()));
        timeLeft.set(0, timeLimit);
        addDataSlots(timeLeft);
        // Rusty tiles: stuck for 1 to 3 taps before they budge (any tile but a source, which never turns)
        this.stuck = new SimpleContainerData(cells());
        // Cobwebbed tiles: held fast until a beam reaches them and burns the web away (never a tile that's also rusty)
        this.webbed = new SimpleContainerData(cells());
        this.turnedAt = new long[cells()];
        java.util.Arrays.fill(turnedAt, Long.MIN_VALUE / 2);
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

        // Any lens in any slot
        for (int i = 0; i < BANK_SLOTS; i++) {
            addSlot(new Slot(bank, i, BANK_X + 8 + i * 18, BANK_Y + 8) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return isGem(stack);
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

    /**
     * Fills the bank from the inventory: up to three lenses of each gem first (the most worn of each), so every colour is
     * at hand, then whatever room is left with the most worn of the rest. They go in grouped by gem, most worn first.
     */
    private void fillBank(Inventory inventory) {
        // The inventory slots holding a lens, most worn first
        List<Integer> lenses = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (isGem(inventory.getItem(slot))) lenses.add(slot);
        }
        lenses.sort(java.util.Comparator.comparingInt(slot -> -inventory.getItem(slot).getDamageValue()));

        List<Integer> chosen = new ArrayList<>();
        for (int gem : BANK_GEMS) {
            lenses.stream().filter(slot -> gemOf(inventory.getItem(slot)) == gem).limit(PER_GEM).forEach(chosen::add);
        }
        for (int slot : lenses) {
            if (chosen.size() >= BANK_SLOTS) break;
            if (!chosen.contains(slot)) chosen.add(slot);
        }

        // Grouped by gem in the bank's order, most worn first within each
        List<Integer> order = java.util.Arrays.stream(BANK_GEMS).boxed().toList();
        chosen.sort(java.util.Comparator.<Integer>comparingInt(slot -> order.indexOf(gemOf(inventory.getItem(slot))))
                .thenComparingInt(slot -> -inventory.getItem(slot).getDamageValue()));
        for (int i = 0; i < chosen.size() && i < BANK_SLOTS; i++) {
            bank.setItem(i, inventory.getItem(chosen.get(i)).split(1));
        }
    }

    /** The gem a lens beams, or {@link RelicPuzzle#NO_GEM} for anything else. */
    private static int gemOf(ItemStack stack) {
        return stack.getItem() instanceof net.funky_nightshade.funkysenchants.item.LensItem lens ? lens.gem : RelicPuzzle.NO_GEM;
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
        return stack.getItem() instanceof net.funky_nightshade.funkysenchants.item.LensItem;
    }

    /** The gem of the lens in this source (in source cell order), or {@link RelicPuzzle#NO_GEM} (and so no beam). */
    public int gem(int beam) {
        return slots.get(beam).getItem().getItem() instanceof net.funky_nightshade.funkysenchants.item.LensItem lens
                ? lens.gem : RelicPuzzle.NO_GEM;
    }

    /** Whether the relic cracked and its lenses have yet to wear for it. */
    private boolean lensesOwed;

    /**
     * Every lens set in a source wears a point (not in creative), breaking with the usual sound at the last. Done once
     * the relic cracked, as it closes and just before the lenses go back to the inventory.
     */
    private void wearLenses(Player player) {
        if (!lensesOwed) return;
        lensesOwed = false;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) return;
        for (int i = 0; i < beams; i++) {
            ItemStack lens = gems.getItem(i);
            if (lens.isEmpty()) continue;
            lens.hurtAndBreak(1, serverPlayer.serverLevel(), serverPlayer, item -> serverPlayer.level().playSound(null,
                    serverPlayer.blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_BREAK,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.0F));
            gems.setChanged();
        }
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
        // A tile still turning (on the screen) lets no beam through yet, so a web only starts to burn once the beam
        // visibly reaches it
        List<Integer> blocking = typesWithWebs();
        long now = player.level().getGameTime();
        for (int cell = 0; cell < cells(); cell++) {
            if (now - turnedAt[cell] < TURN_TICKS && types.get(cell) != RelicPuzzle.SOURCE) blocking.set(cell, -1);
        }
        List<Integer> beamGems = new ArrayList<>();
        for (int i = 0; i < this.beams; i++) beamGems.add(gem(i));
        // Beams that cancel each other out reach no web
        List<RelicPuzzle.Beam> beams = RelicPuzzle.collide(RelicPuzzle.traceAll(blocking, rotations()), beamGems, size);
        Set<Integer> burning = new HashSet<>();
        for (int i = 0; i < beams.size() && i < this.beams; i++) {
            if (gem(i) == RelicPuzzle.NO_GEM) continue;
            List<RelicPuzzle.Segment> segments = beams.get(i).segments();
            if (segments.isEmpty() || beams.get(i).reached() || beams.get(i).met() >= 0) continue;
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
        player.getCooldowns().addCooldown(relicItem, penaltyTicks());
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
        return puzzle.solved(RelicPuzzle.collide(RelicPuzzle.traceAll(typesWithWebs(), rotations()), beamGems, size), beamGems);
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
            // The lenses wear once the relic closes, so a lens on its last use still beams through the crack
            lensesOwed = true;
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
            } else if (random.nextFloat() < FunkysConfig.RELIC_SOURCE_LOOT_CHANCE.get()
                    && !(held = rollSourceLoot(player)).isEmpty()) {
                // Something from where it was found, in place of the usual reward
                reward.set(0, REWARD_ITEM);
                reward.set(1, held.getCount());
                modHeld.setItem(0, net.funky_nightshade.funkysenchants.ModBooks.asBook(held, player.level().registryAccess()));
            } else if (!(held = rollItem(player)).isEmpty()) {
                reward.set(0, REWARD_ITEM);
                reward.set(1, held.getCount());
                modHeld.setItem(0, net.funky_nightshade.funkysenchants.ModBooks.asBook(held, player.level().registryAccess()));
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
        turnedAt[cell] = player.level().getGameTime();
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

    /**
     * One item from the loot table the relic was found in, rolled afresh as if that chest (or vault, or brushed block)
     * were opened again where the player stands: one stack of what comes out, picked at random, never a relic. A relic
     * found nowhere known rolls a random vanilla Overworld chest table instead. Empty if nothing but relics came out.
     */
    /**
     * Vanilla's chest tables that aren't the Overworld's: the Nether's bastions and fortresses, and the End's cities
     * (ruined portals turn up in both, so they stay). The bonus chest isn't a find either.
     */
    private static final List<String> NOT_OVERWORLD = List.of("chests/bastion_", "chests/nether_bridge",
            "chests/end_city_treasure", "chests/spawn_bonus_chest");

    private ItemStack rollSourceLoot(Player player) {
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return ItemStack.EMPTY;
        var tables = level.getServer().reloadableRegistries();
        net.minecraft.resources.ResourceLocation from = source;
        net.minecraft.world.level.storage.loot.LootTable table = from == null ? net.minecraft.world.level.storage.loot.LootTable.EMPTY
                : tables.getLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, from));
        // Found nowhere known (from the trader, or the table's gone): a random vanilla Overworld chest's instead
        if (table == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
            List<net.minecraft.resources.ResourceLocation> vanilla = tables.getKeys(net.minecraft.core.registries.Registries.LOOT_TABLE).stream()
                    .filter(id -> id.getNamespace().equals(net.minecraft.resources.ResourceLocation.DEFAULT_NAMESPACE)
                            && id.getPath().startsWith("chests/")
                            && NOT_OVERWORLD.stream().noneMatch(id.getPath()::startsWith))
                    .sorted()
                    .toList();
            if (vanilla.isEmpty()) return ItemStack.EMPTY;
            from = vanilla.get(player.getRandom().nextInt(vanilla.size()));
            table = tables.getLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, from));
            if (table == net.minecraft.world.level.storage.loot.LootTable.EMPTY) return ItemStack.EMPTY;
        }
        List<ItemStack> loot;
        try {
            var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, player.position())
                    .withOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, player)
                    .withLuck(player.getLuck())
                    .create(table.getParamSet());
            loot = table.getRandomItems(params).stream()
                    .filter(stack -> !stack.isEmpty() && !(stack.getItem() instanceof RelicItem))
                    .toList();
        } catch (IllegalArgumentException e) {
            // Another mod's table wanting more than a place and a player to roll: it gives nothing
            FunkysEnchants.LOGGER.warn("Couldn't roll relic source loot table {}: {}", from, e.getMessage());
            return ItemStack.EMPTY;
        }
        return loot.isEmpty() ? ItemStack.EMPTY : loot.get(player.getRandom().nextInt(loot.size())).copy();
    }

    private void giveReward(Player player) {
        if (!owed) return;
        owed = false;
        if (reward.get(0) == REWARD_POINTS) player.giveExperiencePoints(reward.get(1));
        else if (reward.get(0) == REWARD_LEVELS) player.giveExperienceLevels(reward.get(1));
        else if (reward.get(0) == REWARD_CURSED) curse(player);
        else if (reward.get(0) == REWARD_ITEM) {
            ItemStack mod = net.funky_nightshade.funkysenchants.ModBooks.asBook(modHeld.removeItemNoUpdate(0),
                    player.level().registryAccess());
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
     * swaps easily: with a gem in hand, one of it goes in, and the gem that was there comes up into the hand (or, if
     * the hand still holds more, goes home to the bank); a right click with an empty hand sends its gem home.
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
                if (carried.isEmpty()) {
                    // A single gem in hand trades places with the one there, which comes up into the hand, ready to
                    // set in another source
                    setCarried(old.isEmpty() ? ItemStack.EMPTY : old);
                } else if (!old.isEmpty()) {
                    // The hand's still full of the gem going in, so the one taken out goes home to the bank
                    sendHome(player, old);
                }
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

    /** Puts a lens taken out of a source in an empty bank slot, or in hand, or in the inventory if neither has room. */
    private void sendHome(Player player, ItemStack gem) {
        for (int i = 0; i < BANK_SLOTS; i++) {
            Slot home = slots.get(beams + i);
            if (home.hasItem()) continue;
            home.setByPlayer(gem);
            return;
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
            wearLenses(player);
        }
        clearContainer(player, gems);
        clearContainer(player, bank);
    }

    /**
     * Leaving the game with a relic open: the player is saved before the menu closes, and by the time it does,
     * vanilla drops what's in it on the ground rather than back in the inventory. So everything is settled first,
     * as the player logs out: the reward (a relic already cracked has been used up) and the gems, back in the
     * inventory, in time to be saved with it. The menu then closes with nothing left in it.
     */
    public static void onLoggedOut(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || !(player.containerMenu instanceof RelicMenu menu)) return;
        menu.giveReward(player);
        menu.fail();
        menu.wearLenses(player);
        menu.returnToInventory(player, menu.gems);
        menu.returnToInventory(player, menu.bank);
        menu.returnToInventory(player, menu.modHeld);
        // And a gem held on the cursor
        if (!menu.getCarried().isEmpty()) {
            player.getInventory().placeItemBackInInventory(menu.getCarried(), false);
            menu.setCarried(ItemStack.EMPTY);
        }
    }

    /** Everything in this container back in the player's inventory (dropped at their feet if it's full). */
    private void returnToInventory(Player player, Container container) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.removeItemNoUpdate(i);
            // No packet: the player is on their way out
            if (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack, false);
        }
    }
}
