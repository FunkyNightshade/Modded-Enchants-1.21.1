package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.CurseOfAffiliationEffect;
import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.BridgingEffect;
import net.funky_nightshade.funkysenchants.HomingEffect;
import net.funky_nightshade.funkysenchants.ModPointSystem;
import net.funky_nightshade.funkysenchants.ModSettingsManager;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.SpecialModType;
import net.funky_nightshade.funkysenchants.SpectralSlashEffect;
import net.funky_nightshade.funkysenchants.TimedModStacks;
import net.funky_nightshade.funkysenchants.TaintedMod;
import net.funky_nightshade.funkysenchants.ScalingEfficiencyEffect;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ModdingBenchMenu extends AbstractContainerMenu {
    // Tainted mods can grant the enchantments these conflict with, and the normal install check doesn't see their traits
    /** The most mod slots the config can give gear. */
    public static final int MAX_MOD_SLOTS = 10;
    // Layout, shared with the screen (relative to the card's top-left): the gear in the middle, its mod slots in a
    // circle around it, the first at the top and the rest clockwise
    public static final int GEAR_X = 80, GEAR_Y = 59;
    public static final int MOD_RING_RADIUS = 36;
    /** How much taller the bench is than vanilla's 166 to fit the ring, and how far the inventory moves down. */
    public static final int EXTRA_HEIGHT = 66;
    /** Where the inventory's top row of slots starts. */
    public static final int INVENTORY_Y = 84 + EXTRA_HEIGHT;

    static final int MOD_START = 1;

    /** How many mod slots gear has (the config's, 1 to {@link #MAX_MOD_SLOTS}). */
    public static int modSlots() {
        return Math.clamp(net.funky_nightshade.funkysenchants.FunkysConfig.MOD_SLOTS.get(), 1, MAX_MOD_SLOTS);
    }

    /** Where mod slot {@code slot} of {@code count} sits: around the gear, the first at the top, then clockwise. */
    public static int modSlotX(int slot, int count) {
        return GEAR_X + ringX(slot, count, ringRadius(count));
    }

    public static int modSlotY(int slot, int count) {
        return GEAR_Y + ringY(slot, count, ringRadius(count));
    }

    private static int ringX(int slot, int count, int radius) {
        return (int) Math.round(Math.cos(-Math.PI / 2 + 2 * Math.PI * slot / count) * radius);
    }

    private static int ringY(int slot, int count, int radius) {
        return (int) Math.round(Math.sin(-Math.PI / 2 + 2 * Math.PI * slot / count) * radius);
    }

    /** The size of a slot's frame on the bench (24 x 24): no two frames may overlap. */
    private static final int FRAME_SIZE = 24;
    /** The ring's radius for each slot count, worked out once. */
    private static final int[] RING_RADII = new int[MAX_MOD_SLOTS + 1];

    /**
     * How far the mod slots sit from the gear: {@link #MOD_RING_RADIUS} if that many slots' frames fit around it
     * without overlapping each other or the gear's, otherwise the smallest wider ring that does (9 slots need 45, 10
     * need 48).
     */
    public static int ringRadius(int count) {
        if (count < 1 || count > MAX_MOD_SLOTS) return MOD_RING_RADIUS;
        if (RING_RADII[count] == 0) {
            int radius = MOD_RING_RADIUS;
            while (!ringFits(count, radius)) radius++;
            RING_RADII[count] = radius;
        }
        return RING_RADII[count];
    }

    private static boolean ringFits(int count, int radius) {
        for (int i = 0; i < count; i++) {
            int x = ringX(i, count, radius), y = ringY(i, count, radius);
            if (Math.abs(x) < FRAME_SIZE && Math.abs(y) < FRAME_SIZE) return false; // the gear's frame
            for (int j = i + 1; j < count; j++) {
                if (Math.abs(x - ringX(j, count, radius)) < FRAME_SIZE
                        && Math.abs(y - ringY(j, count, radius)) < FRAME_SIZE) return false;
            }
        }
        return true;
    }

    /**
     * This bench's mod slots, fixed as it opens (so a config change while it's open can't put the menu and the
     * screen out of step), and where its slots start and end.
     */
    private final int slotCount = modSlots();
    private final int invStart = MOD_START + slotCount;
    private final int hotbarEnd = invStart + 36;

    public int slotCount() {
        return slotCount;
    }

    private final ContainerLevelAccess access;
    private final Player player;
    private boolean busy; // stops our own slot updates from re-triggering the handlers
    private boolean batchingBenchChanges;

    private final Container gearContainer = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            onGearChanged();
        }
    };
    private final Container modContainer = new SimpleContainer(slotCount) {
        @Override
        public void setChanged() {
            super.setChanged();
            onModsChanged();
        }
    };

    // Client factory (MenuType)
    public ModdingBenchMenu(int id, Inventory inv) {
        this(id, inv, ContainerLevelAccess.NULL);
    }

    public ModdingBenchMenu(int id, Inventory inv, ContainerLevelAccess access) {
        super(FunkysEnchants.MODDING_BENCH_MENU.get(), id);
        this.access = access;
        this.player = inv.player;

        addSlot(new Slot(gearContainer, 0, GEAR_X, GEAR_Y) {
            @Override
            public boolean mayPlace(ItemStack s) {
                return isGear(s);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        for (int i = 0; i < slotCount; i++) {
            addSlot(new ModSlot(i, modSlotX(i, slotCount), modSlotY(i, slotCount)));
        }
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, INVENTORY_Y + r * 18));
        for (int c = 0; c < 9; c++)
            addSlot(new Slot(inv, c, 8 + c * 18, INVENTORY_Y + 58));

        // The bench's colour, sent to the screen so it can match (sheared or not): the colour's ordinal
        addDataSlot(new net.minecraft.world.inventory.DataSlot() {
            @Override
            public int get() {
                return access.evaluate((level, pos) -> {
                    var state = level.getBlockState(pos);
                    if (!(state.getBlock() instanceof net.funky_nightshade.funkysenchants.block.ModdingBenchBlock)) {
                        return NO_CLOTH;
                    }
                    return state.getValue(net.funky_nightshade.funkysenchants.block.ModdingBenchBlock.COLOR).ordinal();
                }, cloth);
            }

            @Override
            public void set(int value) {
                cloth = value;
            }
        });
    }

    /** {@link #cloth()} until the server has said (or if the block is somehow no longer a bench). */
    public static final int NO_CLOTH = -1;
    private int cloth = NO_CLOTH; // until the server says

    /** The bench's colour (kept when sheared), as an ordinal of {@link net.funky_nightshade.funkysenchants.block.ModdingBenchBlock.Color}, or {@link #NO_CLOTH}. */
    public int cloth() {
        return cloth;
    }

    // ---- slots ----

    private class ModSlot extends Slot {
        ModSlot(int index, int x, int y) {
            super(modContainer, index, x, y);
        }

        @Override
        public boolean isActive() {
            return hasGear();
        }   // hidden until gear is inserted

        @Override
        public boolean mayPlace(ItemStack s) {
            return canInstall(s, getContainerSlot());
        }

        @Override
        public boolean mayPickup(Player player) {
            if (isSlotBound(getContainerSlot()) || capacityLocked(getContainerSlot()) || !super.mayPickup(player)) return false;
            ItemStack mod = getItem();
            return mod.isEmpty() || !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                    new net.funky_nightshade.funkysenchants.api.event.ModRemoveEvent.Pre(player, gearContainer.getItem(0),
                            mod, getContainerSlot())).isCanceled();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        /** A book standing for a mod is installed as that mod. */
        @Override
        public void set(ItemStack stack) {
            super.set(net.funky_nightshade.funkysenchants.ModBooks.asMod(net.funky_nightshade.funkysenchants.ItemMods.toMod(stack)));
        }

        /** And taken back out as a book. */
        @Override
        public ItemStack remove(int amount) {
            return net.funky_nightshade.funkysenchants.ModBooks.asBook(super.remove(amount),
                    player.level().registryAccess());
        }
    }

    /** With mods as books, a mod picked up off the bench is held as a book. */
    @Override
    public void setCarried(ItemStack stack) {
        super.setCarried(net.funky_nightshade.funkysenchants.ModBooks.asBook(stack, player.level().registryAccess()));
    }

    /**
     * Whether this slot's mod holds up a shulker box's rows that still hold items: taking it out (Capacity, or a tainted
     * mod with Capacity among its traits) would leave the box fewer rows than its contents fill, so it stays until
     * they're emptied.
     */
    public boolean capacityLocked(int slot) {
        ItemStack gear = gearContainer.getItem(0);
        if (!ModdedGear.isShulkerBox(gear) || modContainer.getItem(slot).isEmpty()) return false;
        int filled = filledRows(gear);
        if (filled <= net.funky_nightshade.funkysenchants.CapacityShulker.VANILLA_ROWS) return false;
        // The box as it would be without this slot's mod
        List<ItemStack> without = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) without.add(i == slot ? ItemStack.EMPTY : modContainer.getItem(i).copy());
        ItemStack after = gear.copy();
        after.set(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(without));
        int rowsAfter = net.funky_nightshade.funkysenchants.CapacityShulker.VANILLA_ROWS
                + ModdedGear.netLevel(after, net.funky_nightshade.funkysenchants.CapacityShulker.KEY);
        int rowsNow = net.funky_nightshade.funkysenchants.CapacityShulker.VANILLA_ROWS
                + ModdedGear.netLevel(gear, net.funky_nightshade.funkysenchants.CapacityShulker.KEY);
        return rowsAfter < rowsNow && rowsAfter < filled;
    }

    /** How many rows of a shulker box hold items, up to the last one with anything in it. */
    private static int filledRows(ItemStack box) {
        ItemContainerContents contents = box.getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER,
                ItemContainerContents.EMPTY);
        for (int slot = contents.getSlots() - 1; slot >= 0; slot--) {
            if (!contents.getStackInSlot(slot).isEmpty()) return slot / net.funky_nightshade.funkysenchants.CapacityShulker.COLUMNS + 1;
        }
        return 0;
    }

    /** The mod slot (0 to {@link #slotCount()} - 1) this menu slot is, or -1 if it's another slot. */
    public int modSlotIndex(Slot slot) {
        return slot instanceof ModSlot ? slot.getContainerSlot() : -1;
    }

    /**
     * A copy of the gear with this mod (or a book standing for one) installed in its first free unbound slot the bench
     * would take it in, by the bench's own rules; empty if no slot would. Works on a bench that's never opened.
     */
    public static ItemStack withModInstalled(Player player, ItemStack gear, ItemStack token) {
        ItemStack mod = net.funky_nightshade.funkysenchants.ModBooks.asMod(net.funky_nightshade.funkysenchants.ItemMods.toMod(token)).copyWithCount(1);
        ModdingBenchMenu bench = new ModdingBenchMenu(0, player.getInventory());
        ItemStack copy = gear.copyWithCount(1);
        List<ItemStack> installed = ModdedGear.installedMods(copy, bench.slotCount);
        bench.busy = true;
        bench.gearContainer.setItem(0, copy);
        for (int i = 0; i < bench.slotCount; i++) {
            bench.modContainer.setItem(i, i < installed.size() ? installed.get(i) : ItemStack.EMPTY);
        }
        for (int i = 0; i < bench.slotCount; i++) {
            if (!bench.modContainer.getItem(i).isEmpty() || ModdedGear.isSlotBound(copy, i)
                    || !bench.canInstall(mod, i)) continue;
            List<ItemStack> after = new ArrayList<>(installed);
            while (after.size() <= i) after.add(ItemStack.EMPTY);
            after.set(i, mod);
            applyMods(copy, installed, after, player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT));
            return copy;
        }
        return ItemStack.EMPTY;
    }

    /** Whether this mod could go in that mod slot, for the screen. */
    public boolean canInstallAt(ItemStack token, int slotIndex) {
        return canInstall(token, slotIndex);
    }

    /** Set while checking a mod as if the gear had points to spare. */
    private boolean ignoreCapacity;

    /** Whether the only thing stopping this mod going in that slot is the gear's mod points. */
    public boolean blockedOnlyByPoints(ItemStack token, int slotIndex) {
        if (canInstall(token, slotIndex)) return false;
        ignoreCapacity = true;
        try {
            return canInstall(token, slotIndex);
        } finally {
            ignoreCapacity = false;
        }
    }

    /**
     * The other mod slots holding a mod this one can't go alongside: the same mod, a mod whose enchantment it's
     * incompatible with, or another tainted mod. Empty if what stops it is something else, like
     * gear it can't go on.
     */
    public List<Integer> conflictingSlots(ItemStack token, int slotIndex) {
        token = net.funky_nightshade.funkysenchants.ModBooks.asMod(net.funky_nightshade.funkysenchants.ItemMods.toMod(token));
        List<Integer> conflicts = new ArrayList<>();
        if (!hasGear()) return conflicts;
        boolean tainted = token.has(FunkysEnchants.TAINTED_MOD.get());
        EnchantMod mod = token.get(FunkysEnchants.ENCHANT_MOD.get());
        SpecialModType special = SpecialModType.of(token);
        for (int i = 0; i < slotCount; i++) {
            if (i == slotIndex) continue;
            ItemStack other = modContainer.getItem(i);
            if (other.isEmpty()) continue;
            if (tainted) {
                if (other.has(FunkysEnchants.TAINTED_MOD.get())) conflicts.add(i);
                continue;
            }
            EnchantMod otherMod = other.get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod == null || otherMod == null) continue;
            SpecialModType otherSpecial = SpecialModType.of(other);
            boolean conflict;
            if (special != null) {
                conflict = otherSpecial == special
                        || ModSettingsManager.get(mod.enchantment()).incompatible().contains(otherMod.enchantment());
            } else if (otherMod.enchantment().equals(mod.enchantment())) {
                conflict = !CurseOfAffiliationEffect.isCurse(mod.enchantment());
            } else {
                conflict = areEnchantmentsIncompatible(mod.enchantment(), otherMod.enchantment());
            }
            if (conflict) conflicts.add(i);
        }
        return conflicts;
    }

    public boolean isSlotBound(int slot) {
        return hasGear() && ModdedGear.isSlotBound(gearContainer.getItem(0), slot);
    }

    public boolean hasGear() {
        return !gearContainer.getItem(0).isEmpty();
    }

    public int pointUsage() {
        if (!hasGear()) return 0;
        int total = 0;
        for (int i = 0; i < slotCount; i++) {
            total += ModPointSystem.drain(modContainer.getItem(i), slotReductions(i));
        }
        return total;
    }

    public int pointCapacity() {
        return hasGear() ? ModPointSystem.capacity(gearContainer.getItem(0)) : ModPointSystem.DEFAULT_CAPACITY;
    }

    public int slotReductions(int slot) {
        return hasGear() ? ModPointSystem.slotReductions(gearContainer.getItem(0), slot) : 0;
    }

    /** Moddable gear, or a spyglass, which takes lenses (see {@link net.funky_nightshade.funkysenchants.SpyglassLenses}). */
    private static boolean isGear(ItemStack s) {
        return ModdedGear.isModdable(s) || s.is(net.minecraft.world.item.Items.SPYGLASS);
    }

    /** By the mod's own rules, and then as long as no {@link net.funky_nightshade.funkysenchants.api.event.ModInstallEvent.Pre} refuses it. */
    private boolean canInstall(ItemStack token, int slotIndex) {
        if (!canInstallByRules(token, slotIndex)) return false;
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.funky_nightshade.funkysenchants.api.event.ModInstallEvent.Pre(player, gearContainer.getItem(0),
                        net.funky_nightshade.funkysenchants.ModBooks.asMod(net.funky_nightshade.funkysenchants.ItemMods.toMod(token)), slotIndex)).isCanceled();
    }

    private boolean canInstallByRules(ItemStack token, int slotIndex) {
        token = net.funky_nightshade.funkysenchants.ModBooks.asMod(net.funky_nightshade.funkysenchants.ItemMods.toMod(token));
        ItemStack gear = gearContainer.getItem(0);
        if (gear.isEmpty()) return false;
        // A spyglass takes lenses and nothing else, in any of its slots; lenses go on nothing else
        if (gear.is(net.minecraft.world.item.Items.SPYGLASS)) return net.funky_nightshade.funkysenchants.SpyglassLenses.isLens(token);
        if (token.is(FunkysEnchants.TAINTED_MOD_ITEM.get())) return canInstallTainted(token, slotIndex, gear);
        if (!token.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())) return false;
        EnchantMod mod = token.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null) return false;
        // Mods switched off in the config can't be installed
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.isModEnabled(mod.enchantment())) return false;
        SpecialModType special = SpecialModType.of(token);
        if (special != null) {
            boolean supportedGear = switch (special) {
                case CAT_AURA -> gear.is(net.minecraft.tags.ItemTags.CHEST_ARMOR);
                case ENDER_EYES, TRANSLATION -> gear.is(net.minecraft.tags.ItemTags.HEAD_ARMOR);
                case SPECTRAL_STRIDE -> gear.is(net.minecraft.tags.ItemTags.FOOT_ARMOR);
                case SPIDER_LEGS -> gear.is(net.minecraft.tags.ItemTags.LEG_ARMOR);
                case ICARUS -> gear.is(net.minecraft.tags.ItemTags.CHEST_ARMOR);
                // Whatever can take the enchantment their stacks raise (Sharpness, or Lure on a fishing rod)
                case COMBAT_SHARPENING -> supportsEnchantment(special.stackedEnchantmentKey(), gear);
                case LUCKY_LURE -> gear.getItem() instanceof net.minecraft.world.item.FishingRodItem
                        && supportsEnchantment(special.stackedEnchantmentKey(), gear);
            };
            if (!supportedGear) return false;
            if ((special == SpecialModType.SPECTRAL_STRIDE || special == SpecialModType.SPIDER_LEGS
                    || special.isTimed())
                    && !isCompatibleWithInstalled(mod.enchantment(), gear, slotIndex)) {
                return false;
            }
            boolean alreadyInstalled = false;
            for (int i = 0; i < slotCount; i++) {
                if (i != slotIndex && SpecialModType.of(modContainer.getItem(i)) == special) {
                    alreadyInstalled = true;
                    break;
                }
            }
            return !alreadyInstalled && fitsPointCapacity(token, slotIndex, gear);
        }

        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var holder = lookup.get(mod.enchantment());
        if (holder.isEmpty()) return false;
        if (!ModdedGear.supports(holder.get(), gear)) return false;   // e.g. no Sharpness on a pickaxe

        // Don't let a token overwrite an enchantment the gear had on its own
        boolean fromMod = readMods(gear).stream().anyMatch(s -> {
            EnchantMod m = s.get(FunkysEnchants.ENCHANT_MOD.get());
            if (m != null && m.enchantment().equals(mod.enchantment())) return true;
            TaintedMod tainted = s.get(FunkysEnchants.TAINTED_MOD.get());
            return tainted != null && tainted.positiveTraits().stream()
                    .anyMatch(trait -> trait.enchantment().equals(mod.enchantment()));
        });
        if (!fromMod && gear.getEnchantments().getLevel(holder.get()) > 0) return false;

        // Scaling Efficiency can't go on gear with Efficiency of its own (Efficiency mods are kept out by its
        // incompatible list; a tainted mod's Efficiency trait is allowed, as tainted mods always are)
        if (mod.enchantment().equals(ScalingEfficiencyEffect.KEY)) {
            var efficiency = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .get(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY);
            boolean efficiencyFromMod = readMods(gear).stream().anyMatch(s -> {
                EnchantMod m = s.get(FunkysEnchants.ENCHANT_MOD.get());
                TaintedMod t = s.get(FunkysEnchants.TAINTED_MOD.get());
                return m != null && m.enchantment().equals(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY)
                        || t != null && t.positiveTraits().stream().anyMatch(trait -> trait.enchantment()
                        .equals(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY));
            });
            if (!efficiencyFromMod && efficiency.isPresent() && gear.getEnchantments().getLevel(efficiency.get()) > 0) {
                return false;
            }
        }

        // Compare against the other installed mods
        for (int i = 0; i < slotCount; i++) {
            if (i == slotIndex) continue;
            ItemStack otherStack = modContainer.getItem(i);
            EnchantMod other = otherStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (other != null) {
                // No duplicates, except Curse of Affiliation (checked below)
                if (other.enchantment().equals(mod.enchantment())
                        && !CurseOfAffiliationEffect.isCurse(mod.enchantment())) return false;
                // (the game counts every enchantment incompatible with itself)
                if (other.enchantment().equals(mod.enchantment())) continue;
                boolean incompatible = areEnchantmentsIncompatible(mod.enchantment(), other.enchantment());
                if (incompatible) return false;
            }

        }
        // Up to CurseOfAffiliationEffect.MAX_PER_GEAR of those, each against something different
        List<ItemStack> others = new java.util.ArrayList<>();
        for (int i = 0; i < slotCount; i++) {
            if (i != slotIndex) others.add(modContainer.getItem(i));
        }
        if (!CurseOfAffiliationEffect.fitsAlongside(token, others)) return false;
        return fitsPointCapacity(token, slotIndex, gear);
    }

    /** Against the installed mods and the gear's own enchantments; a tainted mod's traits never conflict. */
    private boolean isCompatibleWithInstalled(
            net.minecraft.resources.ResourceKey<Enchantment> enchantment,
            ItemStack gear,
            int slotIndex
    ) {
        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (net.minecraft.resources.ResourceKey<Enchantment> incompatible
                : ModSettingsManager.get(enchantment).incompatible()) {
            var holder = lookup.get(incompatible);
            if (holder.isPresent() && gear.getEnchantments().getLevel(holder.get()) > 0
                    && !fromTaintedTrait(incompatible, slotIndex)) return false;
            for (int i = 0; i < slotCount; i++) {
                if (i == slotIndex) continue;
                ItemStack installed = modContainer.getItem(i);
                EnchantMod installedMod = installed.get(FunkysEnchants.ENCHANT_MOD.get());
                if (installedMod != null && installedMod.enchantment().equals(incompatible)) return false;
            }
        }
        return true;
    }

    private boolean canInstallTainted(ItemStack token, int slotIndex, ItemStack gear) {
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.TAINTED_ENABLED.get()) return false;
        TaintedMod taintedMod = token.get(FunkysEnchants.TAINTED_MOD.get());
        if (taintedMod == null) return false;
        for (int i = 0; i < slotCount; i++) {
            if (i != slotIndex && modContainer.getItem(i).has(FunkysEnchants.TAINTED_MOD.get())) {
                return false;
            }
        }
        TagKey<net.minecraft.world.item.Item> targetTag =
                TagKey.create(Registries.ITEM, taintedMod.targetTag());
        if (!gear.is(targetTag)) return false;
        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        // Enchantments the installed mods put on the gear, the mod being replaced included (it comes off, taking
        // its enchantments with it): a curse among these isn't the gear's own
        Set<net.minecraft.resources.ResourceKey<Enchantment>> installedEnchantments = new HashSet<>();
        for (int i = 0; i < slotCount; i++) {
            ItemStack installedStack = modContainer.getItem(i);
            EnchantMod installed = installedStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (installed != null) installedEnchantments.add(installed.enchantment());
            TaintedMod installedTainted = installedStack.get(FunkysEnchants.TAINTED_MOD.get());
            if (installedTainted != null) {
                installedTainted.positiveTraits().forEach(trait -> installedEnchantments.add(trait.enchantment()));
                installedTainted.negativeTraits().forEach(trait -> installedEnchantments.add(trait.enchantment()));
            }
        }

        for (TaintedMod.Trait trait : taintedMod.positiveTraits()) {
            var holder = lookup.get(trait.enchantment());
            if (holder.isEmpty() || holder.get().is(EnchantmentTags.CURSE)
                    || !ModdedGear.supports(holder.get(), gear)) return false;
        }
        for (TaintedMod.Trait trait : taintedMod.negativeTraits()) {
            var holder = lookup.get(trait.enchantment());
            if (holder.isEmpty() || !ModdedGear.supports(holder.get(), gear)) return false;
            if (holder.get().is(EnchantmentTags.CURSE)) {
                if (gear.getEnchantments().getLevel(holder.get()) > 0
                        && !installedEnchantments.contains(trait.enchantment())) return false;
            }
        }
        return fitsPointCapacity(token, slotIndex, gear);
    }

    /** Whether an installed tainted mod (other than in this slot) is what puts this enchantment on the gear. */
    private boolean fromTaintedTrait(net.minecraft.resources.ResourceKey<Enchantment> enchantment, int slotIndex) {
        for (int i = 0; i < slotCount; i++) {
            if (i == slotIndex) continue;
            TaintedMod tainted = modContainer.getItem(i).get(FunkysEnchants.TAINTED_MOD.get());
            if (tainted != null && java.util.stream.Stream.concat(
                    tainted.positiveTraits().stream(), tainted.negativeTraits().stream())
                    .anyMatch(trait -> trait.enchantment().equals(enchantment))) return true;
        }
        return false;
    }

    private boolean supportsEnchantment(net.minecraft.resources.ResourceKey<Enchantment> enchantment, ItemStack gear) {
        return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(enchantment)
                .map(holder -> ModdedGear.supports(holder, gear)).orElse(false);
    }

    private boolean areEnchantmentsIncompatible(
            net.minecraft.resources.ResourceKey<Enchantment> first,
            net.minecraft.resources.ResourceKey<Enchantment> second
    ) {
        if (ModSettingsManager.areIncompatible(first, second)) return true;
        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var firstHolder = lookup.get(first);
        var secondHolder = lookup.get(second);
        return firstHolder.isPresent() && secondHolder.isPresent()
                && !Enchantment.areCompatible(firstHolder.get(), secondHolder.get());
    }

    private boolean fitsPointCapacity(ItemStack token, int slotIndex, ItemStack gear) {
        if (ignoreCapacity) return true;
        List<ItemStack> currentMods = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) currentMods.add(modContainer.getItem(i));
        int projectedDrain = ModPointSystem.projectedDrain(gear, currentMods, slotIndex, token);
        return projectedDrain <= ModPointSystem.capacity(gear);
    }

    // ---- syncing the slots with the gear item (server only) ----

    /** The gear's mods, slot by slot: the bench's slots' worth at least, and any past them (see {@link ModdedGear#installedMods}). */
    private List<ItemStack> readMods(ItemStack gear) {
        return ModdedGear.installedMods(gear, slotCount);
    }

    /** What the bench's slots hold, then the gear's mods past them (which the bench doesn't show, and leaves be). */
    private List<ItemStack> copyModSlots() {
        List<ItemStack> mods = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) {
            mods.add(modContainer.getItem(i).copy());
        }
        ItemStack gear = gearContainer.getItem(0);
        if (!gear.isEmpty()) {
            List<ItemStack> stored = readMods(gear);
            for (int i = slotCount; i < stored.size(); i++) mods.add(stored.get(i).copy());
        }
        return mods;
    }

    private void onGearChanged() {
        if (busy || batchingBenchChanges || player.level().isClientSide) return;
        busy = true;
        try {
            ItemStack gear = gearContainer.getItem(0);
            List<ItemStack> installed = gear.isEmpty() ? List.of() : readMods(gear);
            for (int i = 0; i < slotCount; i++) {
                modContainer.setItem(i, i < installed.size() ? installed.get(i) : ItemStack.EMPTY);
            }
            if (!gear.isEmpty()) applyMods(gear, installed, installed, enchantmentLookup());
        } finally {
            busy = false;
        }
    }

    private void onModsChanged() {
        if (busy || batchingBenchChanges || player.level().isClientSide) return;
        ItemStack gear = gearContainer.getItem(0);
        if (gear.isEmpty()) return;
        reconcileMods(gear, readMods(gear), copyModSlots());
    }

    private void reconcileMods(ItemStack gear, List<ItemStack> before, List<ItemStack> after) {
        applyMods(gear, before, after, enchantmentLookup());
        boolean added = false;
        boolean removed = false;
        for (int i = 0; i < Math.min(before.size(), after.size()); i++) {
            if (!ItemStack.matches(before.get(i), after.get(i))) {
                added |= !after.get(i).isEmpty();
                removed |= !before.get(i).isEmpty();
            }
        }
        if (added) {
            playSound(SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        if (removed) {
            playSound(SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        // Removals first, so a swap reads as the old mod out, then the new one in
        for (int i = 0; i < Math.min(before.size(), after.size()); i++) {
            if (!before.get(i).isEmpty() && !ItemStack.matches(before.get(i), after.get(i))) {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                        new net.funky_nightshade.funkysenchants.api.event.ModRemoveEvent.Post(player, gear, before.get(i).copy(), i));
            }
        }
        for (int i = 0; i < Math.min(before.size(), after.size()); i++) {
            if (!after.get(i).isEmpty() && !ItemStack.matches(before.get(i), after.get(i))) {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                        new net.funky_nightshade.funkysenchants.api.event.ModInstallEvent.Post(player, gear, after.get(i).copy(), i));
            }
        }
        broadcastChanges();
    }

    private net.minecraft.core.HolderLookup.RegistryLookup<Enchantment> enchantmentLookup() {
        return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    }

    private List<ItemStack> copyBenchSlots() {
        List<ItemStack> stacks = new ArrayList<>(slotCount + 1);
        stacks.add(gearContainer.getItem(0).copy());
        for (int i = 0; i < slotCount; i++) {
            stacks.add(modContainer.getItem(i).copy());
        }
        return stacks;
    }

    private void playBenchSlotSoundIfChanged(List<ItemStack> before) {
        if (player.level().isClientSide) return;
        List<ItemStack> after = copyBenchSlots();
        for (int i = 0; i < before.size(); i++) {
            if (ItemStack.matches(before.get(i), after.get(i))) continue;
            playSound(after.get(i).isEmpty() ? SoundEvents.ITEM_FRAME_REMOVE_ITEM : SoundEvents.ITEM_FRAME_ADD_ITEM,
                    SoundSource.PLAYERS, 0.8F, 1.0F);
            return;
        }
    }

    private void playSound(net.minecraft.sounds.SoundEvent sound, SoundSource source, float volume, float pitch) {
        player.level().playSound(null, player.blockPosition(), sound, source, volume, pitch);
    }

    /**
     * Removes the enchantments of the old mods, applies the new ones, and stores the mods on the gear.
     */
    public static void applyMods(ItemStack gear, List<ItemStack> before, List<ItemStack> after,
                                 net.minecraft.core.HolderLookup.RegistryLookup<Enchantment> lookup) {
        EnchantmentHelper.updateEnchantments(gear, mutable -> {
            Set<net.minecraft.resources.ResourceKey<Enchantment>> affected = new HashSet<>();
            for (SpecialModType type : SpecialModType.values()) {
                affected.add(type.enchantmentKey());
            }
            Set<net.minecraft.resources.ResourceKey<Enchantment>> beforeModEnchantments = new HashSet<>();
            for (ItemStack s : before) {
                EnchantMod m = s.get(FunkysEnchants.ENCHANT_MOD.get());
                SpecialModType special = SpecialModType.of(s);
                if (m != null) {
                    affected.add(m.enchantment());
                    beforeModEnchantments.add(m.enchantment());
                }
                // Its stacks come off with it (they're put back below if it stays)
                if (special != null && special.isTimed()) affected.add(special.stackedEnchantmentKey());
            }
            Set<net.minecraft.resources.ResourceKey<Enchantment>> afterModEnchantments = new HashSet<>();
            for (ItemStack s : after) {
                EnchantMod mod = s.get(FunkysEnchants.ENCHANT_MOD.get());
                if (mod != null) {
                    affected.add(mod.enchantment());
                    afterModEnchantments.add(mod.enchantment());
                }
            }
            for (ItemStack s : before) {
                TaintedMod tainted = s.get(FunkysEnchants.TAINTED_MOD.get());
                if (tainted != null) {
                    tainted.positiveTraits().forEach(trait -> affected.add(trait.enchantment()));
                    tainted.negativeTraits().forEach(trait -> lookup.get(trait.enchantment()).ifPresent(holder -> {
                        if ((holder.is(EnchantmentTags.CURSE) && ModdedGear.supports(holder, gear))
                                || beforeModEnchantments.contains(trait.enchantment())) {
                            affected.add(trait.enchantment());
                        }
                    }));
                }
            }
            mutable.removeIf(holder -> holder.unwrapKey().map(affected::contains).orElse(false));

            Map<net.minecraft.resources.ResourceKey<Enchantment>, Integer> levels = new HashMap<>();
            Map<net.minecraft.resources.ResourceKey<Enchantment>, Integer> changes = new HashMap<>();
            Set<net.minecraft.resources.ResourceKey<Enchantment>> curses = new HashSet<>();
            for (ItemStack s : after) {
                EnchantMod m = s.get(FunkysEnchants.ENCHANT_MOD.get());
                if (m != null) {
                    levels.merge(m.enchantment(), m.level(), Integer::sum);
                }
                TaintedMod tainted = s.get(FunkysEnchants.TAINTED_MOD.get());
                if (tainted == null) continue;
                tainted.positiveTraits().forEach(trait ->
                        changes.merge(trait.enchantment(), trait.level(), Integer::sum));
                tainted.negativeTraits().forEach(trait -> lookup.get(trait.enchantment()).ifPresent(holder -> {
                    if (holder.is(EnchantmentTags.CURSE) && ModdedGear.supports(holder, gear)) {
                        curses.add(trait.enchantment());
                    } else {
                        changes.merge(trait.enchantment(), -trait.level(), Integer::sum);
                    }
                }));
            }
            TimedModStacks timedStacks = gear.getOrDefault(FunkysEnchants.TIMED_MOD_STACKS.get(),
                    new TimedModStacks(List.of(), List.of()));
            for (SpecialModType type : SpecialModType.values()) {
                if (!type.isTimed()) continue;
                boolean installed = after.stream().anyMatch(stack -> SpecialModType.of(stack) == type);
                if (!installed) {
                    timedStacks = timedStacks.withTimers(type, List.of());
                } else {
                    levels.merge(type.stackedEnchantmentKey(), timedStacks.timers(type).size(), Integer::sum);
                }
            }
            for (ItemStack s : after) {
                TaintedMod tainted = s.get(FunkysEnchants.TAINTED_MOD.get());
                if (tainted == null) continue;
                tainted.positiveTraits().forEach(trait ->
                        levels.putIfAbsent(trait.enchantment(), 0));
            }
            changes.forEach((key, change) -> {
                if (levels.containsKey(key)) levels.merge(key, change, Integer::sum);
            });
            levels.forEach((key, level) -> {
                if (level > 0) lookup.get(key).ifPresent(holder -> mutable.set(holder, Math.min(level, 255)));
            });
            curses.forEach(key -> lookup.get(key).ifPresent(holder -> mutable.set(holder, 1)));
        });
        TimedModStacks timedStacks = gear.getOrDefault(FunkysEnchants.TIMED_MOD_STACKS.get(),
                new TimedModStacks(List.of(), List.of()));
        for (SpecialModType type : SpecialModType.values()) {
            if (!type.isTimed()) continue;
            if (after.stream().noneMatch(stack -> SpecialModType.of(stack) == type)) {
                timedStacks = timedStacks.withTimers(type, List.of());
            }
        }
        if (timedStacks.isEmpty()) gear.remove(FunkysEnchants.TIMED_MOD_STACKS.get());
        else gear.set(FunkysEnchants.TIMED_MOD_STACKS.get(), timedStacks);
        // Taking Draconic Overguard or Overguard out loses the hearts stored in the gear
        if (after.stream().noneMatch(net.funky_nightshade.funkysenchants.DraconicOverguardEffect::isOverguardMod)) {
            gear.remove(FunkysEnchants.DRACONIC_HEARTS.get());
        }
        if (after.stream().noneMatch(net.funky_nightshade.funkysenchants.OverguardEffect::isOverguardMod)) {
            gear.remove(FunkysEnchants.OVERGUARD_HEARTS.get());
        }
        gear.set(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(after));
    }

    // ---- standard menu plumbing ----

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        List<ItemStack> beforeBenchSlots = slotId >= 0 && slotId < invStart
                ? copyBenchSlots() : null;
        // PICKUP only: a double-click also sends PICKUP_ALL, which would flip the slot straight back
        if (slotId >= MOD_START && slotId < invStart && clickType == ClickType.PICKUP
                && (getCarried().is(FunkysEnchants.UNBINDING_COMPOUND_ITEM.get())
                    || getCarried().is(FunkysEnchants.BOUND_CIPHER_ITEM.get()))) {
            if (player.level().isClientSide) return;
            ItemStack gear = gearContainer.getItem(0);
            // A spyglass's lens slots never bind
            if (gear.isEmpty() || gear.is(net.minecraft.world.item.Items.SPYGLASS)) return;
            boolean cipher = getCarried().is(FunkysEnchants.BOUND_CIPHER_ITEM.get());
            // An empty Bound Cipher does nothing until it's refilled with a Potion of Cursing
            if (cipher && !player.hasInfiniteMaterials()
                    && net.funky_nightshade.funkysenchants.item.BoundCipherItem.isEmpty(getCarried())) {
                return;
            }
            int modSlot = slotId - MOD_START;
            boolean bind = !ModdedGear.isSlotBound(gear, modSlot);
            // An Unbinding Compound only unbinds: it leaves an unbound slot alone, and isn't used up
            if (bind && !cipher) return;
            ModdedGear.setSlotBound(gear, modSlot, bind);
            gearContainer.setChanged();

            // Creative players never use it up; a Bound Cipher empties instead of breaking
            boolean broke = false;
            if (!player.hasInfiniteMaterials()) {
                if (cipher) net.funky_nightshade.funkysenchants.item.BoundCipherItem.use(getCarried());
                else broke = net.funky_nightshade.funkysenchants.item.UnbindingCompoundItem.use(getCarried());
            }
            // Chains going on when a slot is bound, and breaking when it's unbound
            playSound(bind ? SoundEvents.CHAIN_PLACE : SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
            if (broke) playSound(SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8F, 1.0F);
            return;
        }
        if (slotId >= MOD_START && slotId < invStart
                && getCarried().is(FunkysEnchants.DRAIN_REDUCER_ITEM.get())) {
            if (player.level().isClientSide) return;
            ItemStack gear = gearContainer.getItem(0);
            // Lenses drain nothing: a reducer would be wasted on a spyglass
            if (gear.isEmpty() || gear.is(net.minecraft.world.item.Items.SPYGLASS)) return;
            int modSlot = slotId - MOD_START;
            int reductions = ModPointSystem.slotReductions(gear, modSlot);
            if (reductions >= 1) return;

            ModPointSystem.setSlotReductions(gear, modSlot, reductions + 1);
            gearContainer.setChanged();

            // Creative players never use it up
            if (!player.hasInfiniteMaterials()) {
                ItemStack upgrade = getCarried();
                upgrade.shrink(1);
                setCarried(upgrade.isEmpty() ? ItemStack.EMPTY : upgrade);
            }
            playSound(SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F,
                    0.9F + player.getRandom().nextFloat() * 0.1F);
            return;
        }
        if (slotId >= 0 && slotId < invStart) {
            List<ItemStack> beforeMods = copyModSlots();
            ItemStack previousGear = gearContainer.getItem(0);
            if (slotId == 0 && !previousGear.isEmpty()) {
                reconcileMods(previousGear, readMods(previousGear), beforeMods);
            }
            batchingBenchChanges = true;
            try {
                super.clicked(slotId, button, clickType, player);
            } finally {
                batchingBenchChanges = false;
                if (slotId == 0) {
                    onGearChanged();
                } else {
                    ItemStack gear = gearContainer.getItem(0);
                    if (!gear.isEmpty()) reconcileMods(gear, beforeMods, copyModSlots());
                }
            }
            if (beforeBenchSlots != null) playBenchSlotSoundIfChanged(beforeBenchSlots);
            return;
        }
        super.clicked(slotId, button, clickType, player);
        if (beforeBenchSlots != null) playBenchSlotSoundIfChanged(beforeBenchSlots);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        List<ItemStack> beforeBenchSlots = copyBenchSlots();
        List<ItemStack> beforeMods = copyModSlots();

        if (index == 0) {
            ItemStack previousGear = gearContainer.getItem(0);
            if (!previousGear.isEmpty()) reconcileMods(previousGear, readMods(previousGear), beforeMods);
        }
        boolean moved = false;
        batchingBenchChanges = true;
        try {
            if (index >= MOD_START && index < invStart) {             // mod slot -> inventory, as a book if mods are
                ItemStack out = net.funky_nightshade.funkysenchants.ModBooks.asBook(stack,
                        player.level().registryAccess());
                if (out == stack) {
                    moved = moveItemStackTo(stack, invStart, hotbarEnd, true);
                } else {
                    moved = moveItemStackTo(out, invStart, hotbarEnd, true);
                    if (out.isEmpty()) stack.setCount(0);
                }
            } else if (index < invStart) {                            // bench -> inventory
                moved = moveItemStackTo(stack, invStart, hotbarEnd, true);
            } else if (stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())
                    || stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                    || net.funky_nightshade.funkysenchants.ModBooks.isModBook(stack)
                    || net.funky_nightshade.funkysenchants.SpyglassLenses.isLens(stack)
                    || net.funky_nightshade.funkysenchants.ItemMods.isItemMod(stack)) { // inventory -> mod slots
                moved = moveItemStackTo(stack, MOD_START, invStart, false);
                // An item mod that's gear itself, with no mod slot to take it, can still go in as the gear
                if (!moved && net.funky_nightshade.funkysenchants.ItemMods.isItemMod(stack) && isGear(stack)) {
                    moved = moveItemStackTo(stack, 0, 1, false);
                }
            } else {                                                    // inventory -> gear slot
                moved = moveItemStackTo(stack, 0, 1, false);
            }
            if (!moved) return ItemStack.EMPTY;
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        } finally {
            batchingBenchChanges = false;
            if (moved) {
                if (!ItemStack.matches(beforeBenchSlots.getFirst(), gearContainer.getItem(0))) onGearChanged();
                else {
                    ItemStack gear = gearContainer.getItem(0);
                    if (!gear.isEmpty()) reconcileMods(gear, beforeMods, copyModSlots());
                }
            }
        }

        playBenchSlotSoundIfChanged(beforeBenchSlots);
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, FunkysEnchants.MODDING_BENCH_BLOCK.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, gearContainer)); // gear goes back to the player
    }
}
