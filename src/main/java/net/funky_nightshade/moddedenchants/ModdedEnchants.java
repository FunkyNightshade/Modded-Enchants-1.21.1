package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.ModdingBenchBlock;
import net.funky_nightshade.moddedenchants.block.RerollTableBlock;
import net.funky_nightshade.moddedenchants.block.UpgradeBenchBlock;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.funky_nightshade.moddedenchants.block.entity.ModdingBenchEntity;
import net.funky_nightshade.moddedenchants.block.entity.UpgradeBenchEntity;
import net.funky_nightshade.moddedenchants.gui.ModMenu;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchMenu;
import net.funky_nightshade.moddedenchants.gui.RerollTableMenu;
import net.funky_nightshade.moddedenchants.gui.UpgradeBenchMenu;
import net.funky_nightshade.moddedenchants.item.EnchantModItem;
import net.funky_nightshade.moddedenchants.item.ModPointUpgradeItem;
import net.funky_nightshade.moddedenchants.item.ModDrainUpgradeItem;
import net.funky_nightshade.moddedenchants.item.TaintedModItem;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.mojang.serialization.MapCodec;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(ModdedEnchants.MODID)
public class ModdedEnchants {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "moddedenchants";
    // Directly reference a slf4j logger
    public static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "examplemod" namespace
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    // Create a Deferred Register to hold Items which will all be registered under the "examplemod" namespace
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "examplemod" namespace

    public static final DeferredRegister.DataComponents DATA_COMPONENTS = DeferredRegister.createDataComponents(MODID);

    public static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> GLOBAL_LOOT_MODIFIER_SERIALIZERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MODID);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<RemoveEnchantedBooksLootModifier>>
            REMOVE_ENCHANTED_BOOKS_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "remove_enchanted_books", () -> RemoveEnchantedBooksLootModifier.CODEC);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<ModDropsLootModifier>>
            MOD_DROPS_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "mod_drops", () -> ModDropsLootModifier.CODEC);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<EnchantMod>> ENCHANT_MOD =
            DATA_COMPONENTS.registerComponentType("enchant_mod",
                    b -> b.persistent(EnchantMod.CODEC).networkSynchronized(EnchantMod.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TaintedMod>> TAINTED_MOD =
            DATA_COMPONENTS.registerComponentType("tainted_mod",
                    b -> b.persistent(TaintedMod.CODEC).networkSynchronized(TaintedMod.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpecialModType>> SPECIAL_MOD =
            DATA_COMPONENTS.registerComponentType("special_mod",
                    b -> b.persistent(SpecialModType.CODEC).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.fromCodec(SpecialModType.CODEC)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TimedModStacks>> TIMED_MOD_STACKS =
            DATA_COMPONENTS.registerComponentType("timed_mod_stacks",
                    b -> b.persistent(TimedModStacks.CODEC).networkSynchronized(TimedModStacks.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> ICARUS_ELYTRA =
            DATA_COMPONENTS.registerComponentType("icarus_elytra",
                    b -> b.persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TAINTED_MOD_REROLLS =
            DATA_COMPONENTS.registerComponentType("tainted_mod_rerolls",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(0, 4))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredItem<EnchantModItem> ENCHANT_MOD_ITEM =
            ITEMS.register("enchant_mod", () -> new EnchantModItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<TaintedModItem> TAINTED_MOD_ITEM =
            ITEMS.register("tainted_mod", () -> new TaintedModItem(new Item.Properties().stacksTo(1)));

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<ModMenu>> MOD_MENU =
            MENUS.register("mod_menu", () -> IMenuTypeExtension.create(ModMenu::fromNetwork));

    public static final DeferredHolder<MenuType<?>, MenuType<RerollTableMenu>> REROLL_TABLE_MENU =
            MENUS.register("reroll_table_menu", () -> new MenuType<>(RerollTableMenu::new, FeatureFlags.DEFAULT_FLAGS));

    // Creates a new Block with the id "examplemod:example_block", combining the namespace and path
    public static final DeferredBlock<Block> EXAMPLE_BLOCK = BLOCKS.registerSimpleBlock("example_block", BlockBehaviour.Properties.of().mapColor(MapColor.STONE));
    public static final DeferredBlock<Block> MODDING_BENCH_BLOCK = BLOCKS.register("modding_bench_block", () -> new ModdingBenchBlock(BlockBehaviour.Properties.of()
            .destroyTime(5.0f)
            .strength(4.0f, 10.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(SoundType.STONE)
            .mapColor(MapColor.STONE)
            .lightLevel(state -> 5)));
    public static final DeferredBlock<Block> UPGRADE_BENCH_BLOCK = BLOCKS.register("upgrade_bench_block", () -> new UpgradeBenchBlock(BlockBehaviour.Properties.of()
            .destroyTime(5.0f)
            .strength(4.0f, 10.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(SoundType.STONE)
            .mapColor(MapColor.STONE)
            .lightLevel(state -> 5)));
    public static final DeferredBlock<Block> REROLL_TABLE_BLOCK = BLOCKS.register("reroll_table_block", () -> new RerollTableBlock(BlockBehaviour.Properties.of()
            .destroyTime(5.0f)
            .strength(4.0f, 10.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(SoundType.STONE)
            .mapColor(MapColor.STONE)));
    public static final DeferredBlock<Block> PLANARITY_SUPPORT_BLOCK =
            BLOCKS.register("planarity_support", () -> new IndomitablePlanarityBlock(
                    BlockBehaviour.Properties.of().noOcclusion().replaceable()));
    // Creates a new BlockItem with the id "examplemod:example_block", combining the namespace and path
    public static final DeferredItem<BlockItem> EXAMPLE_BLOCK_ITEM = ITEMS.registerSimpleBlockItem("example_block", EXAMPLE_BLOCK);
    public static final DeferredItem<BlockItem> MODDING_BENCH_ITEM = ITEMS.registerSimpleBlockItem("modding_bench_block", MODDING_BENCH_BLOCK);
    public static final DeferredItem<BlockItem> UPGRADE_BENCH_ITEM = ITEMS.registerSimpleBlockItem("upgrade_bench_block", UPGRADE_BENCH_BLOCK);
    public static final DeferredItem<BlockItem> REROLL_TABLE_ITEM = ITEMS.registerSimpleBlockItem("reroll_table_block", REROLL_TABLE_BLOCK);

    // Creates a new food item with the id "examplemod:example_id", nutrition 1 and saturation 2
    public static final DeferredItem<Item> EXAMPLE_ITEM = ITEMS.registerSimpleItem("example_item", new Item.Properties().food(new FoodProperties.Builder()
            .alwaysEdible().nutrition(1).saturationModifier(2f).build()));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> INSTALLED_MODS =
            DATA_COMPONENTS.registerComponentType("installed_mods",
                    b -> b.persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MOD_POINT_CAPACITY =
            DATA_COMPONENTS.registerComponentType("mod_point_capacity",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(20, 40))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MOD_SLOT_DRAIN_REDUCTIONS =
            DATA_COMPONENTS.registerComponentType("mod_slot_drain_reductions",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(0, (1 << 6) - 1))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredItem<ModPointUpgradeItem> MOD_POINT_UPGRADE_ITEM =
            ITEMS.register("mod_point_upgrade", ModPointUpgradeItem::new);

    public static final DeferredItem<ModDrainUpgradeItem> MOD_DRAIN_UPGRADE_ITEM =
            ITEMS.register("mod_drain_upgrade", () -> new ModDrainUpgradeItem(new Item.Properties().stacksTo(64)));

    public static final DeferredHolder<MenuType<?>, MenuType<ModdingBenchMenu>> MODDING_BENCH_MENU =
            MENUS.register("modding_bench_menu", () -> new MenuType<>(ModdingBenchMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final DeferredHolder<MenuType<?>, MenuType<UpgradeBenchMenu>> UPGRADE_BENCH_MENU =
            MENUS.register("upgrade_bench_menu", () -> new MenuType<>(UpgradeBenchMenu::new, FeatureFlags.DEFAULT_FLAGS));

    // Creates a creative tab with the id "examplemod:example_tab" for the example item, that is placed after the combat tab
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.moddedenchants")) //The language key for the title of your CreativeModeTab
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> EXAMPLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(EXAMPLE_ITEM.get());// Add the example item to the tab. For your own tabs, this method is preferred over the event
                output.accept(MODDING_BENCH_ITEM.get());
                output.accept(UPGRADE_BENCH_ITEM.get());
                output.accept(REROLL_TABLE_ITEM.get());
                output.accept(TAINTED_MOD_ITEM.get());
                output.accept(MOD_POINT_UPGRADE_ITEM.get());
                output.accept(MOD_DRAIN_UPGRADE_ITEM.get());
                for (SpecialModType type : SpecialModType.values()) {
                    ItemStack special = new ItemStack(ENCHANT_MOD_ITEM.get());
                    special.set(ENCHANT_MOD.get(), new EnchantMod(type.enchantmentKey(), 1));
                    special.set(SPECIAL_MOD.get(), type);
                    output.accept(special);
                }
                parameters.holders().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(holder -> {
                    if (java.util.Arrays.stream(SpecialModType.values())
                            .anyMatch(type -> type.hasCustomEnchantment()
                                    && holder.key().equals(type.enchantmentKey()))) return;
                    ItemStack stack = new ItemStack(ENCHANT_MOD_ITEM.get());
                    stack.set(ENCHANT_MOD.get(), new EnchantMod(holder.key(), 1));
                    output.accept(stack);
                });
            }).build());

    public static final Supplier<BlockEntityType<ModdingBenchEntity>> MODDINGBENCH_BE = BLOCK_ENTITIES.register("moddingbench_be", () -> BlockEntityType.Builder.of(ModdingBenchEntity::new, MODDING_BENCH_BLOCK.get()).build(null));
    public static final Supplier<BlockEntityType<UpgradeBenchEntity>> UPGRADEBENCH_BE = BLOCK_ENTITIES.register("upgradebench_be", () -> BlockEntityType.Builder.of(UpgradeBenchEntity::new, UPGRADE_BENCH_BLOCK.get()).build(null));

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public ModdedEnchants(IEventBus modEventBus, ModContainer modContainer) {
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modEventBus);

        DATA_COMPONENTS.register(modEventBus);
        GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(modEventBus);

        BLOCK_ENTITIES.register(modEventBus);

        MENUS.register(modEventBus);

        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus);

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (ExampleMod) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new TaintedModEffects());
        NeoForge.EVENT_BUS.register(new IndomitablePlanarityEffect());
        NeoForge.EVENT_BUS.register(new SpiderLegsEffect());
        NeoForge.EVENT_BUS.register(new DisarmingEffect());
        NeoForge.EVENT_BUS.register(new RaycastEffect());

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);
        modEventBus.addListener(this::removeVanillaEnchantingItems);

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        if (Config.LOG_DIRT_BLOCK.getAsBoolean()) {
            LOGGER.info("DIRT BLOCK >> {}", BuiltInRegistries.BLOCK.getKey(Blocks.DIRT));
        }

        LOGGER.info("{}{}", Config.MAGIC_NUMBER_INTRODUCTION.get(), Config.MAGIC_NUMBER.getAsInt());

        Config.ITEM_STRINGS.get().forEach((item) -> LOGGER.info("ITEM >> {}", item));
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(EXAMPLE_BLOCK_ITEM);
        }
    }

    private void removeVanillaEnchantingItems(BuildCreativeModeTabContentsEvent event) {
        removeCreativeItem(event, Items.ENCHANTED_BOOK);
        removeCreativeItem(event, Items.ENCHANTING_TABLE);
    }

    private static void removeCreativeItem(BuildCreativeModeTabContentsEvent event, Item item) {
        ItemStack stack = new ItemStack(item);
        boolean inParent = event.getParentEntries().contains(stack);
        boolean inSearch = event.getSearchEntries().contains(stack);
        if (inParent && inSearch) {
            event.remove(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        } else if (inParent) {
            event.remove(stack, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
        } else if (inSearch) {
            event.remove(stack, CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY);
        }
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
    }

    @SubscribeEvent
    public void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new ModSettingsManager());
        event.addListener(new TaintedModSettingsManager());
    }

    @SubscribeEvent
    public void onEnchantingTableUse(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).is(Blocks.ENCHANTING_TABLE)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public void onEnchantingTablePlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getPlacedBlock().is(Blocks.ENCHANTING_TABLE)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onEnchantedBookAnvilUse(AnvilUpdateEvent event) {
        if (event.getLeft().is(Items.ENCHANTED_BOOK) || event.getRight().is(Items.ENCHANTED_BOOK)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onIcarusAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack elytra = findElytra(event.getLeft(), event.getRight());
        ItemStack legendaryMod = findLegendaryMod(event.getLeft(), event.getRight());
        if (elytra.isEmpty() || legendaryMod.isEmpty()) return;

        ItemStack result = new ItemStack(ENCHANT_MOD_ITEM.get());
        result.set(ENCHANT_MOD.get(), new EnchantMod(SpecialModType.ICARUS.enchantmentKey(), 1));
        result.set(SPECIAL_MOD.get(), SpecialModType.ICARUS);
        event.setOutput(result);
        event.setCost(10);
        event.setMaterialCost(1);
    }

    @SubscribeEvent
    public void onIcarusAnvilCraft(AnvilRepairEvent event) {
        if (event.getEntity().level().isClientSide
                || event.getOutput().get(SPECIAL_MOD.get()) != SpecialModType.ICARUS) return;

        ItemStack elytra = findElytra(event.getLeft(), event.getRight());
        if (elytra.isEmpty()) return;

        for (ItemStack mod : ModdedGear.installedMods(elytra)) {
            if (!mod.isEmpty()) {
                event.getEntity().level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                        event.getEntity().level(), event.getEntity().getX(), event.getEntity().getY(),
                        event.getEntity().getZ(), mod.copy()));
            }
        }
    }

    private static ItemStack findElytra(ItemStack first, ItemStack second) {
        if (first.is(Items.ELYTRA)) return first;
        if (second.is(Items.ELYTRA)) return second;
        return ItemStack.EMPTY;
    }

    private static ItemStack findLegendaryMod(ItemStack first, ItemStack second) {
        if (isLegendaryMod(first)) return first;
        if (isLegendaryMod(second)) return second;
        return ItemStack.EMPTY;
    }

    private static boolean isLegendaryMod(ItemStack stack) {
        if (!stack.is(ENCHANT_MOD_ITEM.get())) return false;
        EnchantMod mod = stack.get(ENCHANT_MOD.get());
        if (mod == null) return false;
        SpecialModType special = stack.get(SPECIAL_MOD.get());
        if (special == SpecialModType.COMBAT_SHARPENING || special == SpecialModType.TRANSLATION) return true;
        if (special != null) return false;
        return switch (mod.enchantment().location().toString()) {
            case "minecraft:fortune", "minecraft:mending", "minecraft:protection",
                    "minecraft:silk_touch", "minecraft:looting" -> true;
            default -> false;
        };
    }

    @SubscribeEvent
    public void onVillagerTrades(VillagerTradesEvent event) {
        event.getTrades().values().forEach(trades ->
                trades.removeIf(trade -> trade instanceof VillagerTrades.EnchantBookForEmeralds));
    }

    public static java.util.Optional<TaintedMod> generateTaintedMod(net.minecraft.core.RegistryAccess registryAccess) {
        return TaintedModSettingsManager.generate(registryAccess);
    }

    @SubscribeEvent
    public void onGrindstonePlace(GrindstoneEvent.OnPlaceItem event) {
        ItemStack top = event.getTopItem();
        ItemStack bottom = event.getBottomItem();
        Set<ResourceKey<Enchantment>> topMods = ModdedGear.modKeys(top);
        Set<ResourceKey<Enchantment>> bottomMods = ModdedGear.modKeys(bottom);
        if (topMods.isEmpty() && bottomMods.isEmpty()) return; // normal gear: vanilla behavior

        // 1. Clean the output: no mod record, no mod enchantments (curses included)
        ItemStack out = event.getOutput();
        if (!out.isEmpty()) {
            ItemStack result = out.copy();
            result.remove(INSTALLED_MODS.get());
            Set<ResourceKey<Enchantment>> all = new HashSet<>(topMods);
            all.addAll(bottomMods);
            EnchantmentHelper.updateEnchantments(result, mutable ->
                    mutable.removeIf(h -> h.unwrapKey().map(all::contains).orElse(false)));
            event.setOutput(result);
        }

        // 2. XP only from enchantments that did NOT come from mods (vanilla formula)
        int total = xpValue(top, topMods) + xpValue(bottom, bottomMods);
        if (total > 0) {
            int half = (int) Math.ceil(total / 2.0);
            event.setXp(half + RandomSource.create().nextInt(half));
        } else {
            event.setXp(0);
        }
    }

    private static int xpValue(ItemStack stack, Set<ResourceKey<Enchantment>> modKeys) {
        int total = 0;
        for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
            Holder<Enchantment> h = entry.getKey();
            boolean fromMod = h.unwrapKey().map(modKeys::contains).orElse(false);
            if (!fromMod && !h.is(EnchantmentTags.CURSE)) {
                total += h.value().getMinCost(entry.getIntValue());
            }
        }
        return total;
    }

}
