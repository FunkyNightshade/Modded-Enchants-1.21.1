package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Mods as vanilla enchanted books (config: vanilla_enchanting.mods_as_enchanted_books). The mod item stays what the
 * mod system works with inside: installed on gear and in an infuser. Everything a player holds, finds, sees or is
 * handed is the book holding its one enchantment at its level, made as a book where it's made, and a book holding one
 * enchantment is taken as that mod wherever mods go in (the modding bench, the Mod Infuser, Remnants, the anvil's mod
 * recipes, crafting). Special mods, Mob Essences and the rest keep all their data in their book. Tainted mods, a
 * different item with traits of their own, stay tainted mods.
 */
public final class ModBooks {
    ModBooks() {}

    public static boolean enabled() {
        return FunkysConfig.MODS_AS_ENCHANTED_BOOKS.get();
    }

    /** Whether a mod item is drawn as an enchanted book: any real mod while mods are books (tab icons stay mods). */
    public static boolean looksLikeBook(ItemStack stack) {
        return enabled() && stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())
                && (stack.has(FunkysEnchants.ENCHANT_MOD.get()) || stack.has(FunkysEnchants.MOB_ESSENCE.get()));
    }

    /**
     * While mods are books, an enchanted book that stands for a mod: one holding exactly one enchantment (a plain
     * book, like vanilla's), or a book carrying a mod's own data (see {@link #asBook}).
     */
    public static boolean isModBook(ItemStack stack) {
        return enabled() && standsForMod(stack);
    }

    private static boolean standsForMod(ItemStack stack) {
        return stack.is(Items.ENCHANTED_BOOK) && (stack.has(FunkysEnchants.ENCHANT_MOD.get())
                || stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).size() == 1);
    }

    /**
     * While mods are books, an enchanted book of several enchantments: not a mod, but kept as the vanilla book it is
     * (it isn't split while mods are books).
     */
    public static boolean isVanillaBook(ItemStack stack) {
        return enabled() && stack.is(Items.ENCHANTED_BOOK) && !stack.has(FunkysEnchants.ENCHANT_MOD.get())
                && stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).size() > 1;
    }

    /** The mod a book stands for, or the stack itself if it isn't one. */
    public static ItemStack asMod(ItemStack stack) {
        return isModBook(stack) ? toMod(stack) : stack;
    }

    /**
     * With mods as books off, a book left over from when they were on (in an inventory, a chest, on the ground) is its
     * mod again, so turning the option off doesn't strand or delete anyone's mods. Otherwise the stack itself.
     */
    public static ItemStack leftoverBookAsMod(ItemStack stack) {
        return FunkysConfig.loaded() && !enabled() && standsForMod(stack) ? toMod(stack) : stack;
    }

    private static ItemStack toMod(ItemStack stack) {
        if (stack.has(FunkysEnchants.ENCHANT_MOD.get())) {
            // A book carrying a mod's data is that mod again, everything it held kept
            ItemStack mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get(), stack.getCount());
            mod.applyComponents(stack.getComponentsPatch().forget(type -> type == DataComponents.STORED_ENCHANTMENTS
                    || type == DataComponents.ITEM_NAME || type == DataComponents.REPAIR_COST));
            return mod;
        }
        var entry = stack.get(DataComponents.STORED_ENCHANTMENTS).entrySet().iterator().next();
        ResourceKey<Enchantment> key = entry.getKey().unwrapKey().orElse(null);
        if (key == null) return stack;
        ItemStack mod = ModdedGear.modFor(key, entry.getIntValue());
        mod.setCount(stack.getCount());
        return mod;
    }

    /**
     * The book a mod becomes in a player's hands, or the stack itself if it isn't one (or mods aren't books). A mod
     * that's just its enchantment at a level becomes a plain book, the same as vanilla's. One with more to it (a
     * Mob Essence holding its creature, a Curse of Affiliation bound to its mob) becomes a book carrying
     * all its data, named and described as the mod, which turns back into exactly that mod.
     */
    public static ItemStack asBook(ItemStack stack, HolderLookup.Provider registries) {
        // An installed item mod goes back to being the item it came from, books or not
        ItemStack source = ItemMods.source(stack);
        if (source != null) return source;
        if (!enabled() || !stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())) return stack;
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null) return stack;
        Holder<Enchantment> enchantment = registries.lookupOrThrow(Registries.ENCHANTMENT)
                .get(mod.enchantment()).orElse(null);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK, stack.getCount());
        // A Mob Essence is always shown as one, even blank
        boolean plain = enchantment != null && !mod.enchantment().equals(MobEssence.ENCHANTMENT)
                && ItemStack.isSameItemSameComponents(stack, ModdedGear.modFor(mod.enchantment(), mod.level()));
        if (!plain) book.applyComponents(stack.getComponentsPatch());
        if (enchantment != null) {
            ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            stored.set(enchantment, mod.level());
            // A book carrying a mod's data lists it under the mod's own name and description instead
            book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable().withTooltip(plain));
        }
        if (!plain) book.set(DataComponents.ITEM_NAME, stack.getHoverName());
        return book;
    }

    /** A book carrying a mod's data shows that mod's description, as the mod does. */
    @SubscribeEvent
    public void onTooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        ItemStack book = event.getItemStack();
        if (!book.is(Items.ENCHANTED_BOOK) || !book.has(FunkysEnchants.ENCHANT_MOD.get())) return;
        java.util.List<net.minecraft.network.chat.Component> lines = new java.util.ArrayList<>();
        ItemStack mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        mod.applyComponents(book.getComponentsPatch().forget(type -> type == DataComponents.STORED_ENCHANTMENTS
                || type == DataComponents.ITEM_NAME || type == DataComponents.REPAIR_COST));
        mod.getItem().appendHoverText(mod, event.getContext(), lines, event.getFlags());
        java.util.List<net.minecraft.network.chat.Component> tooltip = event.getToolTip();
        tooltip.addAll(Math.min(1, tooltip.size()), lines);
    }

    /**
     * With mods as mod items (books off, the default): an enchanted book holding several enchantments split into one
     * mod for each, at its level, as many as the stack held. Empty if the stack isn't such a book, or while mods are
     * books, when a book of several enchantments stays the vanilla book it is.
     */
    public static java.util.List<ItemStack> split(ItemStack stack, HolderLookup.Provider registries) {
        if (enabled() || !stack.is(Items.ENCHANTED_BOOK) || stack.has(FunkysEnchants.ENCHANT_MOD.get())) return java.util.List.of();
        ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (stored.size() <= 1) return java.util.List.of();
        java.util.List<ItemStack> parts = new java.util.ArrayList<>();
        for (var entry : stored.entrySet()) {
            ResourceKey<Enchantment> key = entry.getKey().unwrapKey().orElse(null);
            if (key == null) continue;
            ItemStack mod = ModdedGear.modFor(key, entry.getIntValue());
            mod.setCount(stack.getCount());
            parts.add(mod);
        }
        return parts;
    }

    /** {@link #asBook(ItemStack, HolderLookup.Provider)} with the running server's registries, for server code. */
    public static ItemStack asBook(ItemStack stack) {
        ItemStack source = ItemMods.source(stack);
        if (source != null) return source;
        if (!enabled()) return stack;
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return server == null ? stack : asBook(stack, server.registryAccess());
    }

    // ---------------------------------------------------------------- mods reaching players
    // Every place that hands a mod out (the bench, the infusers, relics, trades, /givemod, crafting, the anvil) makes
    // the book itself, so a player never holds the mod item. These cover what's made as an item in the world.

    /**
     * Item entities are made as books before they're added (mob drops, broken gear's mods, a Remnant's barter), so the
     * mod item is never seen on the ground. Before the book remover looks.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof ItemEntity item)) return;
        // A book of several enchantments lands as all its mods: this item becomes the first, the rest drop beside it
        java.util.List<ItemStack> parts = split(item.getItem(), event.getLevel().registryAccess());
        if (!parts.isEmpty()) {
            item.setItem(parts.getFirst());
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
                // Not while the entity's being added (it may be loading with its chunk): on the next tick
                net.minecraft.server.MinecraftServer server = level.getServer();
                server.tell(new net.minecraft.server.TickTask(server.getTickCount(), () -> {
                    for (ItemStack part : parts.subList(1, parts.size())) {
                        ItemEntity drop = new ItemEntity(level, item.getX(), item.getY(), item.getZ(), part,
                                item.getDeltaMovement().x, item.getDeltaMovement().y, item.getDeltaMovement().z);
                        drop.setDefaultPickUpDelay();
                        level.addFreshEntity(drop);
                    }
                }));
            }
            return;
        }
        ItemStack changed = leftoverBookAsMod(asBook(item.getItem(), event.getLevel().registryAccess()));
        if (changed != item.getItem()) item.setItem(changed);
    }

    /** Whatever mod an anvil's mod recipe (upgrading, Phoenix, Icarus) makes comes out as a book. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onAnvilUpdate(AnvilUpdateEvent event) {
        if (!enabled() || event.getOutput().isEmpty()) return;
        event.setOutput(asBook(event.getOutput(), event.getPlayer().level().registryAccess()));
    }

    /**
     * With books on gear in the anvil allowed: gear on the left, a book on the right installs the book's mod in the
     * gear's first free unbound slot, by the modding bench's rules (slots, mod points, incompatibilities). No slot it
     * may go in, no output. Costs what vanilla charges to put that book on fresh gear.
     */
    @SubscribeEvent
    public void onBookOntoGear(AnvilUpdateEvent event) {
        ItemStack book = event.getRight();
        boolean multi = isVanillaBook(book) && FunkysConfig.MULTI_ENCHANTMENT_BOOKS_ONTO_GEAR.get();
        if (!enabled() || !FunkysConfig.BOOKS_ONTO_GEAR_IN_ANVIL.get() || !(isModBook(book) || multi)
                || !ModdedGear.isModdable(event.getLeft())) return;
        // A book of several enchantments is each of its mods, installed one after another: every one must find a
        // slot, or nothing is (so none is lost)
        java.util.List<ItemStack> mods = new java.util.ArrayList<>();
        if (multi) {
            for (var entry : book.get(DataComponents.STORED_ENCHANTMENTS).entrySet()) {
                entry.getKey().unwrapKey().ifPresent(key -> mods.add(ModdedGear.modFor(key, entry.getIntValue())));
            }
        } else {
            mods.add(asMod(book));
        }
        if (mods.isEmpty()) return;
        ItemStack result = event.getLeft();
        int cost = 0;
        for (ItemStack modStack : mods) {
            result = net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu.withModInstalled(
                    event.getPlayer(), result, modStack);
            if (result.isEmpty()) {
                event.setCanceled(true);
                return;
            }
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            int anvilCost = mod == null ? 2 : event.getPlayer().level().registryAccess()
                    .lookupOrThrow(Registries.ENCHANTMENT).get(mod.enchantment())
                    .map(holder -> holder.value().getAnvilCost()).orElse(2);
            cost += Math.max(1, anvilCost / 2) * (mod == null ? 1 : mod.level());
        }
        String name = event.getName();
        if (name != null && !net.minecraft.util.StringUtil.isBlank(name)
                && !name.equals(event.getLeft().getHoverName().getString())) {
            result.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
            cost++;
        }
        event.setOutput(result);
        event.setCost(cost);
        event.setMaterialCost(1);
    }

    /** Mods in loot (chests, mob drops) come as books. Runs after every other loot modifier. */
    public static class LootModifierImpl extends LootModifier {
        public static final MapCodec<LootModifierImpl> CODEC = RecordCodecBuilder.mapCodec(instance ->
                codecStart(instance).apply(instance, LootModifierImpl::new));

        public LootModifierImpl(LootItemCondition[] conditions) {
            super(conditions);
        }

        @Override
        protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
            if (!enabled()) return loot;
            HolderLookup.Provider registries = context.getLevel().registryAccess();
            loot.replaceAll(stack -> asBook(stack, registries));
            return loot;
        }

        @Override
        public MapCodec<? extends net.neoforged.neoforge.common.loot.IGlobalLootModifier> codec() {
            return CODEC;
        }
    }
}
