package net.funky_nightshade.funkysenchants;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.serialization.JsonOps;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Item mods: any item a data pack names in {@code data/<namespace>/item_mods/*.json} goes into the modding bench as a
 * mod of an enchantment, and comes back out as that same item.
 * <pre>
 * {
 *   "item": "minecraft:diamond",            // an item id, or "#namespace:tag" for every item in a tag
 *   "components": {                         // optional: only items with exactly these components (a vanilla item
 *     "minecraft:custom_data": {"cut": true}//   marked as a special one); without it, every such item counts
 *   },
 *   "enchantment": "mypack:gem_guard",      // what it installs as: any enchantment, a data pack's own included
 *   "level": 1,                             // optional, 1 by default
 *   "grindable": true                       // optional: false and a grindstone leaves it installed
 * }
 * </pre>
 * When several files match an item, one with components wins over one without, so "every diamond" and "a cut diamond"
 * can be different mods. Its effects, the gear it goes on, its name and so on are the enchantment's; its drain,
 * incompatibilities and card description come from an {@code enchant_mods} file for that enchantment, as for any mod.
 * Installed, it's held as a mod of that enchantment carrying the item it came from
 * ({@link FunkysEnchants#ITEM_MOD_SOURCE}): everything that reads mods sees an ordinary mod, the bench draws the item,
 * and wherever a mod is handed out (see {@link ModBooks#asBook}) it turns back into the item.
 */
public final class ItemMods extends SimpleJsonResourceReloadListener {
    public record Entry(String item, net.minecraft.core.component.DataComponentPredicate components,
                        ResourceKey<Enchantment> enchantment, int level, boolean grindable) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("item").forGetter(Entry::item),
                net.minecraft.core.component.DataComponentPredicate.CODEC.optionalFieldOf("components",
                        net.minecraft.core.component.DataComponentPredicate.EMPTY).forGetter(Entry::components),
                ResourceKey.codec(Registries.ENCHANTMENT).fieldOf("enchantment").forGetter(Entry::enchantment),
                Codec.intRange(1, 255).optionalFieldOf("level", 1).forGetter(Entry::level),
                Codec.BOOL.optionalFieldOf("grindable", true).forGetter(Entry::grindable)
        ).apply(instance, Entry::new));

        boolean matches(ItemStack stack) {
            if (!components.test(stack)) return false;
            if (item.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(item.substring(1));
                return tag != null && stack.is(TagKey.create(Registries.ITEM, tag));
            }
            ResourceLocation id = ResourceLocation.tryParse(item);
            return id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
        }

        boolean hasComponents() {
            return !components.alwaysMatches();
        }
    }

    private static volatile List<Entry> entries = List.of();
    // The files as loaded, sent to players so their client knows them too (see ModDataSyncPayload)
    private static volatile Map<ResourceLocation, JsonElement> files = Map.of();

    @Nullable
    private final net.minecraft.core.HolderLookup.Provider registries;

    /** The registries let a file's components be read in full (enchantments, names and so on). */
    public ItemMods(@Nullable net.minecraft.core.HolderLookup.Provider registries) {
        super(new Gson(), "item_mods");
        this.registries = registries;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        load(files, registries);
    }

    static Map<ResourceLocation, JsonElement> files() {
        return files;
    }

    /** Parses the files. The server does this on reload, and clients with the server's files. */
    static void load(Map<ResourceLocation, JsonElement> files, @Nullable net.minecraft.core.HolderLookup.Provider registries) {
        ItemMods.files = Map.copyOf(files);
        com.mojang.serialization.DynamicOps<JsonElement> ops = registries != null
                ? net.minecraft.resources.RegistryOps.create(JsonOps.INSTANCE, registries) : JsonOps.INSTANCE;
        List<Entry> result = new ArrayList<>();
        files.forEach((id, json) -> Entry.CODEC.parse(ops, json)
                .resultOrPartial(error -> FunkysEnchants.LOGGER.error("Bad item_mods file {}: {}", id, error))
                .ifPresent(result::add));
        // The more particular ones (with components) are checked first
        result.sort(java.util.Comparator.comparing(entry -> !entry.hasComponents()));
        entries = List.copyOf(result);
    }

    /** Every item mod the loaded data packs define. */
    public static List<Entry> all() {
        return entries;
    }

    /** What this item installs as, if it's an item mod. Funky's own mod items never are. */
    public static Optional<Entry> of(ItemStack stack) {
        if (stack.isEmpty() || stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())
                || stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())) return Optional.empty();
        for (Entry entry : entries) {
            if (entry.matches(stack)) return Optional.of(entry);
        }
        return Optional.empty();
    }

    public static boolean isItemMod(ItemStack stack) {
        return of(stack).isPresent();
    }

    /** The mod an item mod installs as, carrying the item; or the stack itself if it isn't one. */
    public static ItemStack toMod(ItemStack stack) {
        Optional<Entry> entry = of(stack);
        if (entry.isEmpty()) return stack;
        ItemStack mod = ModdedGear.modFor(entry.get().enchantment(), entry.get().level());
        mod.setCount(stack.getCount());
        mod.set(FunkysEnchants.ITEM_MOD_SOURCE.get(), ItemContainerContents.fromItems(List.of(stack.copyWithCount(1))));
        return mod;
    }

    /** The item an installed item mod came from, as many as the stack holds; null if it isn't one. */
    @Nullable
    public static ItemStack source(ItemStack mod) {
        ItemContainerContents contents = mod.get(FunkysEnchants.ITEM_MOD_SOURCE.get());
        if (contents == null) return null;
        ItemStack source = contents.copyOne();
        return source.isEmpty() ? null : source.copyWithCount(mod.getCount());
    }

    /**
     * Whether a grindstone may grind this installed mod off. Every mod but an item mod whose file says
     * {@code "grindable": false} (going by the files loaded now, so changing it applies to ones already installed).
     */
    public static boolean isGrindable(ItemStack mod) {
        ItemStack source = source(mod);
        return source == null || of(source).map(Entry::grindable).orElse(true);
    }

    /** What to draw for this stack: the item an item mod came from, otherwise the stack itself. */
    public static ItemStack displayed(ItemStack stack) {
        ItemStack source = source(stack);
        return source != null ? source : stack;
    }

    /** An item mod says it installs as a mod. Installed, it shows the same tooltip as the item it came from. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        ItemStack source = source(stack);
        if (source != null) {
            List<Component> lines = source.getTooltipLines(event.getContext(), event.getEntity(), event.getFlags());
            event.getToolTip().clear();
            event.getToolTip().addAll(lines);
            return;
        }
        // What it does is the item's own description to give (in its tooltip), so this only says it's a mod
        if (!isItemMod(stack)) return;
        event.getToolTip().add(1, Component.translatable("tooltip.funkysenchants.item_mod")
                .withStyle(ChatFormatting.DARK_AQUA));
    }
}
