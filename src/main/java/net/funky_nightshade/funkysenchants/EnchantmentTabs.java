package net.funky_nightshade.funkysenchants;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * A creative tab of mods for each source of enchantments: one for vanilla's, one for this mod's (Mob Essence
 * included), one for each other mod that ships enchantments (titled with the mod's name), and one for any
 * the rest add, such as data packs. Tabs are registered at startup, before enchantments are loaded, so the other
 * mods are found by the enchantment folders in their jars; a tab that ends up empty is hidden by the game.
 */
final class EnchantmentTabs {
    private static final String VANILLA = "minecraft";
    private static final String FUNKY = FunkysEnchants.MODID;

    /** Namespace → tab name for the other mods, in the order their tabs appear. */
    private static final Map<String, String> OTHER_MODS = new LinkedHashMap<>();

    private EnchantmentTabs() {}

    static void register() {
        OTHER_MODS.putAll(findOtherMods());
        ResourceLocation previous = ResourceLocation.fromNamespaceAndPath(FUNKY, "example_tab");

        previous = tab("vanilla_enchantments", previous, Component.translatable("itemGroup.funkysenchants.vanilla_enchantments"),
                () -> new ItemStack(net.minecraft.world.item.Items.ENCHANTED_BOOK),
                // While mods are books, vanilla's enchanted books are back in its own Ingredients tab, so this one
                // is left empty, and an empty tab isn't shown
                namespace -> VANILLA.equals(namespace) && !ModBooks.enabled());
        previous = tab("funkys_enchantments", previous, Component.translatable("itemGroup.funkysenchants.funkys_enchantments"),
                EnchantmentTabs::cyclingIcon, FUNKY::equals);
        for (Map.Entry<String, String> mod : OTHER_MODS.entrySet()) {
            String namespace = mod.getKey();
            previous = tab("enchantments_" + namespace.replace('.', '_').replace('-', '_'), previous,
                    Component.translatableWithFallback("itemGroup.funkysenchants.enchantments." + namespace,
                            mod.getValue()),
                    EnchantmentTabs::commonIcon, namespace::equals);
        }
        tab("other_enchantments", previous, Component.translatable("itemGroup.funkysenchants.other_enchantments"),
                EnchantmentTabs::commonIcon,
                namespace -> !namespace.equals(VANILLA) && !namespace.equals(FUNKY) && !OTHER_MODS.containsKey(namespace));
    }

    /** Marks the icon of this mod's tab, whose texture cycles through the rarities (see FunkysEnchantsClient). */
    static final String CYCLING_ICON_TAG = "funkysenchants_cycling_icon";

    /** A plain mod item, which shows the common texture. */
    private static ItemStack commonIcon() {
        return new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
    }

    /** A mod item that shows common, epic, legendary and curse in turn. */
    private static ItemStack cyclingIcon() {
        ItemStack icon = commonIcon();
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putBoolean(CYCLING_ICON_TAG, true);
        icon.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        return icon;
    }

    /** Whether this is the cycling icon. */
    static boolean isCyclingIcon(ItemStack stack) {
        net.minecraft.world.item.component.CustomData data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return data != null && data.contains(CYCLING_ICON_TAG);
    }

    private static ResourceLocation tab(String id, ResourceLocation after, Component title,
                                        java.util.function.Supplier<ItemStack> icon, Predicate<String> namespaces) {
        FunkysEnchants.CREATIVE_MODE_TABS.register(id, () -> CreativeModeTab.builder()
                .title(title)
                .withTabsBefore(after)
                .icon(icon)
                .displayItems((parameters, output) -> output.acceptAll(mods(parameters, namespaces)))
                .build());
        return ResourceLocation.fromNamespaceAndPath(FUNKY, id);
    }

    /** The mods whose enchantment comes from these namespaces, grouped by rarity, as books if mods are books. */
    private static List<ItemStack> mods(CreativeModeTab.ItemDisplayParameters parameters, Predicate<String> namespaces) {
        List<ItemStack> mods = new ArrayList<>(FunkysEnchants.allMods(parameters.holders()).stream()
                .filter(stack -> namespaces.test(owner(stack)))
                .toList());
        // Common, epic, legendary, then curses; the sort is stable, so each group keeps its usual order
        mods.sort(java.util.Comparator.comparingInt(stack -> ModRarity.of(stack, parameters.holders()).ordinal()));
        if (ModBooks.enabled()) mods.replaceAll(stack -> ModBooks.asBook(stack, parameters.holders()));
        return mods;
    }

    /** Which namespace a mod belongs to: anything without an enchantment is this mod's own. */
    private static String owner(ItemStack mod) {
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        return enchantMod == null ? FUNKY : enchantMod.enchantment().location().getNamespace();
    }

    /** Every other mod's namespace that has a data/&lt;namespace&gt;/enchantment folder, with its mod's name. */
    private static Map<String, String> findOtherMods() {
        Map<String, String> found = new java.util.TreeMap<>();
        Set<String> skipped = Set.of(VANILLA, FUNKY, "neoforge", "c");
        for (IModFileInfo fileInfo : ModList.get().getModFiles()) {
            Path data = fileInfo.getFile().findResource("data");
            if (data == null || !Files.isDirectory(data)) continue;
            try (Stream<Path> namespaces = Files.list(data)) {
                namespaces.filter(dir -> Files.isDirectory(dir.resolve("enchantment"))).forEach(dir -> {
                    String namespace = dir.getFileName().toString().replace("/", "");
                    if (skipped.contains(namespace) || !ResourceLocation.isValidNamespace(namespace)) return;
                    found.putIfAbsent(namespace, modName(namespace, fileInfo));
                });
            } catch (Exception e) {
                FunkysEnchants.LOGGER.warn("Couldn't look for enchantments in {}", fileInfo.getFile().getFileName(), e);
            }
        }
        // Alphabetical by the name shown
        Map<String, String> ordered = new LinkedHashMap<>();
        found.entrySet().stream().sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .forEach(entry -> ordered.put(entry.getKey(), entry.getValue()));
        return ordered;
    }

    /** The mod with this id's name, otherwise the name of the jar's (first) mod. */
    private static String modName(String namespace, IModFileInfo fileInfo) {
        return ModList.get().getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElseGet(() -> fileInfo.getMods().isEmpty() ? namespace : fileInfo.getMods().get(0).getDisplayName());
    }
}
