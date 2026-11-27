package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.CurseOfAffiliationEffect;
import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.BridgingEffect;
import net.funky_nightshade.moddedenchants.HomingEffect;
import net.funky_nightshade.moddedenchants.ModPointSystem;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.SpectralSlashEffect;
import net.funky_nightshade.moddedenchants.TimedModStacks;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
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
    private static final Set<net.minecraft.resources.ResourceKey<Enchantment>> TAINTED_TRAIT_CONFLICTS =
            Set.of(SpectralSlashEffect.SPECTRAL_SLASH_KEY, HomingEffect.HOMING_KEY, BridgingEffect.BRIDGING_KEY);

    public static final int MOD_SLOTS = 6;
    // Layout, shared with the screen (relative to the card's top-left)
    public static final int GEAR_X = 80, GEAR_Y = 20;
    public static final int MODS_X = 35, MODS_Y = 46;

    private static final int MOD_START = 1;
    private static final int INV_START = MOD_START + MOD_SLOTS;
    private static final int HOTBAR_END = INV_START + 36;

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
    private final Container modContainer = new SimpleContainer(MOD_SLOTS) {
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
        super(ModdedEnchants.MODDING_BENCH_MENU.get(), id);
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
        for (int i = 0; i < MOD_SLOTS; i++) {
            addSlot(new ModSlot(i, MODS_X + i * 18, MODS_Y));
        }
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 84 + r * 18));
        for (int c = 0; c < 9; c++)
            addSlot(new Slot(inv, c, 8 + c * 18, 142));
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
            return !isSlotBound(getContainerSlot()) && super.mayPickup(player);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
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
        for (int i = 0; i < MOD_SLOTS; i++) {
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

    private static boolean isGear(ItemStack s) {
        return ModdedGear.isModdable(s);
    }

    private boolean canInstall(ItemStack token, int slotIndex) {
        ItemStack gear = gearContainer.getItem(0);
        if (gear.isEmpty()) return false;
        if (token.is(ModdedEnchants.TAINTED_MOD_ITEM.get())) return canInstallTainted(token, slotIndex, gear);
        if (!token.is(ModdedEnchants.ENCHANT_MOD_ITEM.get())) return false;
        EnchantMod mod = token.get(ModdedEnchants.ENCHANT_MOD.get());
        if (mod == null) return false;
        SpecialModType special = token.get(ModdedEnchants.SPECIAL_MOD.get());
        if (special != null && special.hasCustomEnchantment()) {
            boolean supportedGear = switch (special) {
                case CAT_AURA -> gear.is(net.minecraft.tags.ItemTags.CHEST_ARMOR);
                case ENDER_EYES, TRANSLATION -> gear.is(net.minecraft.tags.ItemTags.HEAD_ARMOR);
                case SPECTRAL_STRIDE -> gear.is(net.minecraft.tags.ItemTags.FOOT_ARMOR);
                case SPIDER_LEGS -> gear.is(net.minecraft.tags.ItemTags.LEG_ARMOR);
                case ICARUS -> gear.is(net.minecraft.tags.ItemTags.CHEST_ARMOR);
                default -> false;
            };
            if (!supportedGear) return false;
            if ((special == SpecialModType.SPECTRAL_STRIDE || special == SpecialModType.SPIDER_LEGS)
                    && !isCompatibleWithInstalled(mod.enchantment(), gear, slotIndex)) {
                return false;
            }
            boolean alreadyInstalled = false;
            for (int i = 0; i < MOD_SLOTS; i++) {
                if (i != slotIndex && modContainer.getItem(i).get(ModdedEnchants.SPECIAL_MOD.get()) == special) {
                    alreadyInstalled = true;
                    break;
                }
            }
            return !alreadyInstalled && fitsPointCapacity(token, slotIndex, gear);
        }
        if (mod.enchantment().equals(SpecialModType.CAT_AURA.enchantmentKey())) return false;
        if (mod.enchantment().equals(SpecialModType.ENDER_EYES.enchantmentKey())) return false;
        if (mod.enchantment().equals(SpecialModType.TRANSLATION.enchantmentKey())) return false;
        if (mod.enchantment().equals(SpecialModType.SPECTRAL_STRIDE.enchantmentKey())) return false;
        if (mod.enchantment().equals(SpecialModType.SPIDER_LEGS.enchantmentKey())) return false;

        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var holder = lookup.get(mod.enchantment());
        if (holder.isEmpty()) return false;
        if (!ModdedGear.supports(holder.get(), gear)) return false;   // e.g. no Sharpness on a pickaxe

        // Don't let a token overwrite an enchantment the gear had on its own
        boolean fromMod = readMods(gear).stream().anyMatch(s -> {
            EnchantMod m = s.get(ModdedEnchants.ENCHANT_MOD.get());
            if (m != null && !s.has(ModdedEnchants.SPECIAL_MOD.get())
                    && m.enchantment().equals(mod.enchantment())) return true;
            TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
            return tainted != null && tainted.positiveTraits().stream()
                    .anyMatch(trait -> trait.enchantment().equals(mod.enchantment()));
        });
        if (!fromMod && gear.getEnchantments().getLevel(holder.get()) > 0) return false;

        if (TAINTED_TRAIT_CONFLICTS.contains(mod.enchantment())
                && !isCompatibleWithInstalled(mod.enchantment(), gear, slotIndex)) {
            return false;
        }

        // Compare against the other installed mods
        for (int i = 0; i < MOD_SLOTS; i++) {
            if (i == slotIndex) continue;
            ItemStack otherStack = modContainer.getItem(i);
            EnchantMod other = otherStack.get(ModdedEnchants.ENCHANT_MOD.get());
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
        for (int i = 0; i < MOD_SLOTS; i++) {
            if (i != slotIndex) others.add(modContainer.getItem(i));
        }
        if (!CurseOfAffiliationEffect.fitsAlongside(token, others)) return false;
        return fitsPointCapacity(token, slotIndex, gear);
    }

    /** Unlike the check in the install loop, this also covers traits of an installed tainted mod. */
    private boolean isCompatibleWithInstalled(
            net.minecraft.resources.ResourceKey<Enchantment> enchantment,
            ItemStack gear,
            int slotIndex
    ) {
        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (net.minecraft.resources.ResourceKey<Enchantment> incompatible
                : ModSettingsManager.get(enchantment).incompatible()) {
            var holder = lookup.get(incompatible);
            if (holder.isPresent() && gear.getEnchantments().getLevel(holder.get()) > 0) return false;
            for (int i = 0; i < MOD_SLOTS; i++) {
                if (i == slotIndex) continue;
                ItemStack installed = modContainer.getItem(i);
                EnchantMod installedMod = installed.get(ModdedEnchants.ENCHANT_MOD.get());
                if (installedMod != null && installedMod.enchantment().equals(incompatible)) return false;
                TaintedMod tainted = installed.get(ModdedEnchants.TAINTED_MOD.get());
                if (tainted != null && java.util.stream.Stream.concat(
                        tainted.positiveTraits().stream(), tainted.negativeTraits().stream())
                        .anyMatch(trait -> trait.enchantment().equals(incompatible))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean canInstallTainted(ItemStack token, int slotIndex, ItemStack gear) {
        TaintedMod taintedMod = token.get(ModdedEnchants.TAINTED_MOD.get());
        if (taintedMod == null) return false;
        for (int i = 0; i < MOD_SLOTS; i++) {
            if (i != slotIndex && modContainer.getItem(i).has(ModdedEnchants.TAINTED_MOD.get())) {
                return false;
            }
        }
        TagKey<net.minecraft.world.item.Item> targetTag =
                TagKey.create(Registries.ITEM, taintedMod.targetTag());
        if (!gear.is(targetTag)) return false;
        var lookup = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Set<net.minecraft.resources.ResourceKey<Enchantment>> installedEnchantments = new HashSet<>();
        for (int i = 0; i < MOD_SLOTS; i++) {
            if (i == slotIndex) continue;
            EnchantMod installed = modContainer.getItem(i).get(ModdedEnchants.ENCHANT_MOD.get());
            if (installed != null) installedEnchantments.add(installed.enchantment());
        }

        for (net.minecraft.resources.ResourceKey<Enchantment> checked : TAINTED_TRAIT_CONFLICTS) {
            if (installedEnchantments.contains(checked) && java.util.stream.Stream.concat(
                            taintedMod.positiveTraits().stream(), taintedMod.negativeTraits().stream())
                    .anyMatch(trait -> ModSettingsManager.areIncompatible(checked, trait.enchantment()))) {
                return false;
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
        List<ItemStack> currentMods = new ArrayList<>(MOD_SLOTS);
        for (int i = 0; i < MOD_SLOTS; i++) currentMods.add(modContainer.getItem(i));
        int projectedDrain = ModPointSystem.projectedDrain(gear, currentMods, slotIndex, token);
        return projectedDrain <= ModPointSystem.capacity(gear);
    }

    // ---- syncing the slots with the gear item (server only) ----

    private static List<ItemStack> readMods(ItemStack gear) {
        NonNullList<ItemStack> list = NonNullList.withSize(MOD_SLOTS, ItemStack.EMPTY);
        gear.getOrDefault(ModdedEnchants.INSTALLED_MODS.get(), ItemContainerContents.EMPTY).copyInto(list);
        return list;
    }

    private List<ItemStack> copyModSlots() {
        List<ItemStack> mods = new ArrayList<>(MOD_SLOTS);
        for (int i = 0; i < MOD_SLOTS; i++) {
            mods.add(modContainer.getItem(i).copy());
        }
        return mods;
    }

    private void onGearChanged() {
        if (busy || batchingBenchChanges || player.level().isClientSide) return;
        busy = true;
        try {
            ItemStack gear = gearContainer.getItem(0);
            List<ItemStack> installed = gear.isEmpty() ? List.of() : readMods(gear);
            for (int i = 0; i < MOD_SLOTS; i++) {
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
        for (int i = 0; i < MOD_SLOTS; i++) {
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
        broadcastChanges();
    }

    private net.minecraft.core.HolderLookup.RegistryLookup<Enchantment> enchantmentLookup() {
        return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    }

    private List<ItemStack> copyBenchSlots() {
        List<ItemStack> stacks = new ArrayList<>(MOD_SLOTS + 1);
        stacks.add(gearContainer.getItem(0).copy());
        for (int i = 0; i < MOD_SLOTS; i++) {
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
                if (type.hasCustomEnchantment()) affected.add(type.enchantmentKey());
            }
            Set<net.minecraft.resources.ResourceKey<Enchantment>> beforeModEnchantments = new HashSet<>();
            for (ItemStack s : before) {
                EnchantMod m = s.get(ModdedEnchants.ENCHANT_MOD.get());
                SpecialModType special = s.get(ModdedEnchants.SPECIAL_MOD.get());
                if (m != null && (special == null || special.isTimed() || special.hasCustomEnchantment())) {
                    affected.add(m.enchantment());
                    beforeModEnchantments.add(m.enchantment());
                }
            }
            Set<net.minecraft.resources.ResourceKey<Enchantment>> afterModEnchantments = new HashSet<>();
            for (ItemStack s : after) {
                EnchantMod mod = s.get(ModdedEnchants.ENCHANT_MOD.get());
                SpecialModType special = s.get(ModdedEnchants.SPECIAL_MOD.get());
                if (mod != null && (special == null || special.hasCustomEnchantment())) {
                    affected.add(mod.enchantment());
                    afterModEnchantments.add(mod.enchantment());
                }
            }
            for (ItemStack s : before) {
                TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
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
                EnchantMod m = s.get(ModdedEnchants.ENCHANT_MOD.get());
                SpecialModType special = s.get(ModdedEnchants.SPECIAL_MOD.get());
                if (m != null && (special == null || special.hasCustomEnchantment())) {
                    levels.merge(m.enchantment(), m.level(), Integer::sum);
                }
                TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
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
            TimedModStacks timedStacks = gear.getOrDefault(ModdedEnchants.TIMED_MOD_STACKS.get(),
                    new TimedModStacks(List.of(), List.of()));
            for (SpecialModType type : SpecialModType.values()) {
                if (!type.isTimed()) continue;
                boolean installed = after.stream().anyMatch(stack -> stack.get(ModdedEnchants.SPECIAL_MOD.get()) == type);
                if (!installed) {
                    timedStacks = timedStacks.withTimers(type, List.of());
                } else {
                    levels.merge(type.enchantmentKey(), timedStacks.timers(type).size(), Integer::sum);
                }
            }
            for (ItemStack s : after) {
                TaintedMod tainted = s.get(ModdedEnchants.TAINTED_MOD.get());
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
        TimedModStacks timedStacks = gear.getOrDefault(ModdedEnchants.TIMED_MOD_STACKS.get(),
                new TimedModStacks(List.of(), List.of()));
        for (SpecialModType type : SpecialModType.values()) {
            if (!type.isTimed()) continue;
            if (after.stream().noneMatch(stack -> stack.get(ModdedEnchants.SPECIAL_MOD.get()) == type)) {
                timedStacks = timedStacks.withTimers(type, List.of());
            }
        }
        if (timedStacks.isEmpty()) gear.remove(ModdedEnchants.TIMED_MOD_STACKS.get());
        else gear.set(ModdedEnchants.TIMED_MOD_STACKS.get(), timedStacks);
        gear.set(ModdedEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(after));
    }

    // ---- standard menu plumbing ----

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        List<ItemStack> beforeBenchSlots = slotId >= 0 && slotId < MOD_START + MOD_SLOTS
                ? copyBenchSlots() : null;
        // PICKUP only: a double-click also sends PICKUP_ALL, which would flip the slot straight back
        if (slotId >= MOD_START && slotId < INV_START && clickType == ClickType.PICKUP
                && getCarried().is(ModdedEnchants.BOUND_COMPOUND_ITEM.get())) {
            if (player.level().isClientSide) return;
            ItemStack gear = gearContainer.getItem(0);
            if (gear.isEmpty()) return;
            int modSlot = slotId - MOD_START;
            boolean bind = !ModdedGear.isSlotBound(gear, modSlot);
            ModdedGear.setSlotBound(gear, modSlot, bind);
            gearContainer.setChanged();

            // Creative players never use it up
            boolean broke = !player.hasInfiniteMaterials()
                    && net.funky_nightshade.moddedenchants.item.BoundCompoundItem.use(getCarried());
            // Chains going on when a slot is bound, and breaking when it's unbound
            playSound(bind ? SoundEvents.CHAIN_PLACE : SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
            if (broke) playSound(SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8F, 1.0F);
            player.displayClientMessage(Component.translatable(
                    bind ? "item.moddedenchants.bound_compound.bound" : "item.moddedenchants.bound_compound.unbound",
                    modSlot + 1), true);
            return;
        }
        if (slotId >= MOD_START && slotId < INV_START
                && getCarried().is(ModdedEnchants.DRAIN_REDUCER_ITEM.get())) {
            if (player.level().isClientSide) return;
            ItemStack gear = gearContainer.getItem(0);
            if (gear.isEmpty()) return;
            int modSlot = slotId - MOD_START;
            int reductions = ModPointSystem.slotReductions(gear, modSlot);
            if (reductions >= 1) {
                player.displayClientMessage(Component.translatable("item.moddedenchants.drain_reducer.maxed"), true);
                return;
            }

            ModPointSystem.setSlotReductions(gear, modSlot, reductions + 1);
            gearContainer.setChanged();

            ItemStack upgrade = getCarried();
            upgrade.shrink(1);
            setCarried(upgrade.isEmpty() ? ItemStack.EMPTY : upgrade);
            playSound(SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F,
                    0.9F + player.getRandom().nextFloat() * 0.1F);
            ItemStack mod = modContainer.getItem(modSlot);
            player.displayClientMessage(Component.translatable("item.moddedenchants.drain_reducer.applied",
                    modSlot + 1,
                    ModPointSystem.drain(mod, reductions + 1),
                    reductions + 1), true);
            return;
        }
        if (slotId >= 0 && slotId < INV_START) {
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
            if (index < INV_START) {                                   // bench -> inventory
                moved = moveItemStackTo(stack, INV_START, HOTBAR_END, true);
            } else if (stack.is(ModdedEnchants.ENCHANT_MOD_ITEM.get())
                    || stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())) { // inventory -> mod slots
                moved = moveItemStackTo(stack, MOD_START, INV_START, false);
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
        return stillValid(access, player, ModdedEnchants.MODDING_BENCH_BLOCK.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, gearContainer)); // gear goes back to the player
    }
}
