package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.InfuserBaseBlock;
import net.funky_nightshade.funkysenchants.block.ModdingBenchBlock;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.funky_nightshade.funkysenchants.block.TaintedTransmuterBlock;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.block.entity.ModdingBenchEntity;
import net.funky_nightshade.funkysenchants.gui.ModMenu;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.funky_nightshade.funkysenchants.item.UnbindingCompoundItem;
import net.funky_nightshade.funkysenchants.item.CursingArrowItem;
import net.funky_nightshade.funkysenchants.item.CursingPotionItem;
import net.funky_nightshade.funkysenchants.item.CursingSplashPotionItem;
import net.funky_nightshade.funkysenchants.item.EnchantModItem;
import net.funky_nightshade.funkysenchants.item.ModPointUpgradeItem;
import net.funky_nightshade.funkysenchants.item.DrainReducerItem;
import net.funky_nightshade.funkysenchants.item.TaintedModItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.fml.util.thread.EffectiveSide;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(FunkysEnchants.MODID)
public class FunkysEnchants {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "funkysenchants";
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

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<ModBooks.LootModifierImpl>>
            MODS_AS_BOOKS_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "mods_as_books", () -> ModBooks.LootModifierImpl.CODEC);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<RemoveEnchantedBooksLootModifier>>
            REMOVE_ENCHANTED_BOOKS_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "remove_enchanted_books", () -> RemoveEnchantedBooksLootModifier.CODEC);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<ModDropsLootModifier>>
            MOD_DROPS_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "mod_drops", () -> ModDropsLootModifier.CODEC);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<CursedLootModifier>>
            CURSED_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "cursed_loot", () -> CursedLootModifier.CODEC);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<ShulkerComponentsLootModifier>>
            SHULKER_COMPONENTS_LOOT_MODIFIER = GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(
                    "shulker_components", () -> ShulkerComponentsLootModifier.CODEC);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<EnchantMod>> ENCHANT_MOD =
            DATA_COMPONENTS.registerComponentType("enchant_mod",
                    b -> b.persistent(EnchantMod.CODEC).networkSynchronized(EnchantMod.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TaintedMod>> TAINTED_MOD =
            DATA_COMPONENTS.registerComponentType("tainted_mod",
                    b -> b.persistent(TaintedMod.CODEC).networkSynchronized(TaintedMod.STREAM_CODEC));

    // No longer set on anything: still registered only so items saved with it still load
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpecialModType>> SPECIAL_MOD =
            DATA_COMPONENTS.registerComponentType("special_mod",
                    b -> b.persistent(SpecialModType.CODEC).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.fromCodec(SpecialModType.CODEC)));

    /** Coating: the potion a sword is coated with, and the hits it has left. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CoatingEffect.Coating>> COATING =
            DATA_COMPONENTS.registerComponentType("coating",
                    b -> b.persistent(CoatingEffect.Coating.CODEC).networkSynchronized(CoatingEffect.Coating.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TimedModStacks>> TIMED_MOD_STACKS =
            DATA_COMPONENTS.registerComponentType("timed_mod_stacks",
                    b -> b.persistent(TimedModStacks.CODEC).networkSynchronized(TimedModStacks.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> ICARUS_ELYTRA =
            DATA_COMPONENTS.registerComponentType("icarus_elytra",
                    b -> b.persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SwiftReloadEffect.State>> SWIFT_RELOAD_STATE =
            DATA_COMPONENTS.registerComponentType("swift_reload_state",
                    b -> b.persistent(SwiftReloadEffect.State.CODEC).networkSynchronized(SwiftReloadEffect.State.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MobEssence>> MOB_ESSENCE =
            DATA_COMPONENTS.registerComponentType("mob_essence",
                    b -> b.persistent(MobEssence.CODEC).networkSynchronized(MobEssence.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TAINTED_MOD_REROLLS =
            DATA_COMPONENTS.registerComponentType("tainted_mod_rerolls",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(0, 4))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    // The beam puzzle a relic has open, rolled each time it's opened
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RelicPuzzle>> RELIC_PUZZLE =
            DATA_COMPONENTS.registerComponentType("relic_puzzle",
                    b -> b.persistent(RelicPuzzle.CODEC).networkSynchronized(RelicPuzzle.STREAM_CODEC));

    // The loot table a relic was found in (a chest, a vault, brushed sand), which it can hand out an item from when cracked
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.resources.ResourceLocation>> RELIC_SOURCE =
            DATA_COMPONENTS.registerComponentType("relic_source",
                    b -> b.persistent(net.minecraft.resources.ResourceLocation.CODEC)
                            .networkSynchronized(net.minecraft.resources.ResourceLocation.STREAM_CODEC));

    /** The creature a Containment shulker box holds, saved (on the placed box, and on its item). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.world.item.component.CustomData>> CAPTURED_MOB =
            DATA_COMPONENTS.registerComponentType("captured_mob",
                    b -> b.persistent(net.minecraft.world.item.component.CustomData.CODEC)
                            .networkSynchronized(net.minecraft.world.item.component.CustomData.STREAM_CODEC));

    // Legacy: whether a Tainted Transmuter's caged skull is a wither skeleton's. Superseded by SKULL_SKIN and only
    // still read so transmuters caught before stray and bogged skulls keep theirs (see RemnantSkin#ofSkull).
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> WITHER_SKULL =
            DATA_COMPONENTS.registerComponentType("wither_skull",
                    b -> b.persistent(com.mojang.serialization.Codec.BOOL)
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL));

    // The skin of a Tainted Transmuter's caged skull, taken from the head of the Remnant it caught
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RemnantSkin>> SKULL_SKIN =
            DATA_COMPONENTS.registerComponentType("skull_skin",
                    b -> b.persistent(RemnantSkin.CODEC).networkSynchronized(RemnantSkin.STREAM_CODEC));

    // Draconic Overguard: the health stored in a chestplate's dragon hearts
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> DRACONIC_HEARTS =
            DATA_COMPONENTS.registerComponentType("draconic_hearts",
                    b -> b.persistent(com.mojang.serialization.Codec.floatRange(0.0F, 1024.0F))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.FLOAT));

    // Overguard: the health stored in a chestplate's overguard hearts
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> OVERGUARD_HEARTS =
            DATA_COMPONENTS.registerComponentType("overguard_hearts",
                    b -> b.persistent(com.mojang.serialization.Codec.floatRange(0.0F, 1024.0F))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.FLOAT));

    public static final DeferredItem<EnchantModItem> ENCHANT_MOD_ITEM =
            ITEMS.register("enchant_mod", () -> new EnchantModItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<TaintedModItem> TAINTED_MOD_ITEM =
            ITEMS.register("tainted_mod", () -> new TaintedModItem(new Item.Properties().stacksTo(1)));

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final DeferredRegister<net.minecraft.sounds.SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, MODID);
    // A relic tile turning: one of the grindstone's three sounds, each registered on its own
    public static final List<DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent>> RELIC_TURN_SOUNDS =
            java.util.stream.IntStream.rangeClosed(1, 3).mapToObj(i -> SOUND_EVENTS.register("relic_turn_" + i,
                    () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MODID, "relic_turn_" + i))))
                    .toList();
    /** Suction's pull: the elytra's wind (see sounds.json), carrying as far as any block sound. */
    public static final DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent> SUCTION_WIND =
            SOUND_EVENTS.register("suction_wind",
                    () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MODID, "suction_wind")));
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);

    public static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MODID);
    /** Suction's white motes, drawn into an open shulker box (see {@link ShulkerBoxBehaviour}). */
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, net.minecraft.core.particles.SimpleParticleType>
            SUCTION_MOTE = PARTICLE_TYPES.register("suction_mote", () -> new net.minecraft.core.particles.SimpleParticleType(false));
    /** Suction's motes squeezed out of the seam as the lid seals: the same, each a random size. */
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, net.minecraft.core.particles.SimpleParticleType>
            SUCTION_SEAL_MOTE = PARTICLE_TYPES.register("suction_seal_mote", () -> new net.minecraft.core.particles.SimpleParticleType(false));

    public static final DeferredHolder<MenuType<?>, MenuType<ModMenu>> MOD_MENU =
            MENUS.register("mod_menu", () -> IMenuTypeExtension.create(ModMenu::fromNetwork));

    public static final DeferredHolder<MenuType<?>, MenuType<net.funky_nightshade.funkysenchants.gui.RelicMenu>> RELIC_MENU =
            MENUS.register("relic_menu", () -> IMenuTypeExtension.create(net.funky_nightshade.funkysenchants.gui.RelicMenu::fromNetwork));


    public static final DeferredBlock<Block> MODDING_BENCH_BLOCK = BLOCKS.register("modding_bench_block", () -> new ModdingBenchBlock(BlockBehaviour.Properties.of()
            .destroyTime(5.0f)
            .strength(4.0f, 10.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(SoundType.STONE)
            .mapColor(MapColor.STONE)));
    public static final DeferredBlock<Block> TRANSMUTER_CAGE_BLOCK = BLOCKS.register("transmuter_cage", () -> new net.funky_nightshade.funkysenchants.block.TransmuterCageBlock(BlockBehaviour.Properties.of()
            .strength(2.0f, 6.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(SoundType.METAL)
            .mapColor(MapColor.METAL)));
    public static final DeferredBlock<Block> TAINTED_TRANSMUTER_BLOCK = BLOCKS.register("tainted_transmuter", () -> new TaintedTransmuterBlock(BlockBehaviour.Properties.of()
            .destroyTime(5.0f)
            .strength(4.0f, 10.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(SoundType.METAL)
            .mapColor(MapColor.STONE)));
    public static final DeferredBlock<Block> SPECTRAL_STRIDE_SUPPORT_BLOCK =
            BLOCKS.register("spectral_stride_support", () -> new SpectralStrideBlock(
                    BlockBehaviour.Properties.of().noOcclusion().replaceable()));
    public static final DeferredItem<BlockItem> MODDING_BENCH_ITEM = ITEMS.registerSimpleBlockItem("modding_bench_block", MODDING_BENCH_BLOCK);
    // The mod infuser, with an allay tethered to it: amethyst as it's placed and broken, stone otherwise
    private static final SoundType MOD_INFUSER_SOUNDS = new SoundType(1.0F, 1.0F, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_BREAK,
            net.minecraft.sounds.SoundEvents.STONE_STEP, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_PLACE,
            net.minecraft.sounds.SoundEvents.STONE_HIT, net.minecraft.sounds.SoundEvents.STONE_FALL);
    public static final DeferredBlock<Block> MOD_INFUSER_BLOCK = BLOCKS.register("mod_infuser", () -> new net.funky_nightshade.funkysenchants.block.ModInfuserBlock(BlockBehaviour.Properties.of()
            .destroyTime(5.0f)
            .strength(4.0f, 10.0f)
            .noOcclusion()
            .requiresCorrectToolForDrops()
            .sound(MOD_INFUSER_SOUNDS)
            .mapColor(MapColor.STONE)));
    public static final DeferredItem<BlockItem> MOD_INFUSER_ITEM = ITEMS.registerSimpleBlockItem("mod_infuser", MOD_INFUSER_BLOCK);
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.TransmuterCageItem> TRANSMUTER_CAGE_ITEM =
            ITEMS.register("transmuter_cage", () -> new net.funky_nightshade.funkysenchants.item.TransmuterCageItem(
                    TRANSMUTER_CAGE_BLOCK.get(), new Item.Properties()));
    public static final DeferredItem<BlockItem> TAINTED_TRANSMUTER_ITEM = ITEMS.registerSimpleBlockItem("tainted_transmuter", TAINTED_TRANSMUTER_BLOCK, new Item.Properties().stacksTo(1));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> INSTALLED_MODS =
            DATA_COMPONENTS.registerComponentType("installed_mods",
                    b -> b.persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MOD_POINT_CAPACITY =
            DATA_COMPONENTS.registerComponentType("mod_point_capacity",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(20, 40))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MOD_SLOT_DRAIN_REDUCTIONS =
            DATA_COMPONENTS.registerComponentType("mod_slot_drain_reductions",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(0, (1 << net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu.MAX_MOD_SLOTS) - 1))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> BOUND_MOD_SLOTS =
            DATA_COMPONENTS.registerComponentType("bound_mod_slots",
                    b -> b.persistent(com.mojang.serialization.Codec.intRange(0, (1 << net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu.MAX_MOD_SLOTS) - 1))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    public static final DeferredItem<CursingPotionItem> CURSING_POTION_ITEM =
            ITEMS.register("cursing_potion", () -> new CursingPotionItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<CursingSplashPotionItem> CURSING_SPLASH_POTION_ITEM =
            ITEMS.register("cursing_splash_potion", () -> new CursingSplashPotionItem(new Item.Properties().stacksTo(1)));

    public static final int CURSING_POTION_COLOR = 0x4A1A6B;

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MODID);

    public static final Supplier<EntityType<ThrownCursingPotion>> THROWN_CURSING_POTION =
            ENTITY_TYPES.register("thrown_cursing_potion", () -> EntityType.Builder
                    .<ThrownCursingPotion>of(ThrownCursingPotion::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10)
                    .build("thrown_cursing_potion"));

    public static final Supplier<EntityType<CursedDragonFireball>> CURSED_DRAGON_FIREBALL =
            ENTITY_TYPES.register("cursed_dragon_fireball", () -> EntityType.Builder
                    .<CursedDragonFireball>of(CursedDragonFireball::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).clientTrackingRange(4).updateInterval(10)
                    .build("cursed_dragon_fireball"));

    public static final DeferredRegister<MobEffect> MOB_EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, MODID);
    public static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MODID);
    public static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<GearCapacityUpgradeRecipe>>
            GEAR_CAPACITY_UPGRADE = RECIPE_SERIALIZERS.register("gear_capacity_upgrade",
                    () -> GearCapacityUpgradeRecipe.SERIALIZER);
    public static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<TransmuterDyeRecipe>>
            TRANSMUTER_DYE = RECIPE_SERIALIZERS.register("transmuter_dye", () -> TransmuterDyeRecipe.SERIALIZER);
    public static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<ModBookShapedRecipe>>
            MOD_SHAPED = RECIPE_SERIALIZERS.register("mod_shaped", () -> ModBookShapedRecipe.SERIALIZER);
    public static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<ModBookShapelessRecipe>>
            MOD_SHAPELESS = RECIPE_SERIALIZERS.register("mod_shapeless", () -> ModBookShapelessRecipe.SERIALIZER);

    // Has no behavior of its own: DeteriorationEffect blocks the healing and the client turns the hearts black
    public static final DeferredHolder<MobEffect, SepsisMobEffect> SEPSIS =
            MOB_EFFECTS.register("sepsis", SepsisMobEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> DETERIORATION =
            MOB_EFFECTS.register("deterioration", () -> new MobEffect(MobEffectCategory.HARMFUL, 0x2C2A30) {});

    // Chained to the ground by Imprisoning Aspect: see ImprisoningAspectEffect
    public static final DeferredHolder<MobEffect, ImprisonedMobEffect> IMPRISONED =
            MOB_EFFECTS.register("imprisoned", ImprisonedMobEffect::new);

    // Spotter: only tells a marked player they're marked, it does nothing itself
    public static final DeferredHolder<MobEffect, MobEffect> MARKED =
            MOB_EFFECTS.register("marked", () -> new MobEffect(MobEffectCategory.NEUTRAL, 0xD9481C) {});

    // Drains health into the dragon hearts after drinking Dragon's Breath: see DraconicOverguardEffect
    public static final DeferredHolder<MobEffect, MobEffect> DRACONIC_OVERGUARD_EFFECT =
            MOB_EFFECTS.register("draconic_overguard", () -> new MobEffect(MobEffectCategory.NEUTRAL, 0xB13CF0) {});

    // Stacking mods' stacks, shown as icon-only effects: see StackStatus
    public static final DeferredHolder<MobEffect, StackStatus.StackEffect> AUGMENTING_PROTECTION_STACKS =
            MOB_EFFECTS.register("augmenting_protection_stacks", StackStatus.effect(0x8FA8C8));
    public static final DeferredHolder<MobEffect, StackStatus.StackEffect> BERSERKERS_EDGE_STACKS =
            MOB_EFFECTS.register("berserkers_edge_stacks", StackStatus.effect(0xB22222));
    public static final DeferredHolder<MobEffect, StackStatus.StackEffect> LUCKY_LURE_STACKS =
            MOB_EFFECTS.register("lucky_lure_stacks", StackStatus.effect(0x3FA9D6));
    public static final DeferredHolder<MobEffect, StackStatus.StackEffect> SCALING_EFFICIENCY_STACKS =
            MOB_EFFECTS.register("scaling_efficiency_stacks", StackStatus.effect(0xE0B040));

    public static final DeferredItem<CursingArrowItem> CURSING_ARROW_ITEM =
            ITEMS.register("cursing_arrow", () -> new CursingArrowItem(new Item.Properties()));

    public static final Supplier<EntityType<CursingArrow>> CURSING_ARROW =
            ENTITY_TYPES.register("cursing_arrow", () -> EntityType.Builder
                    .<CursingArrow>of(CursingArrow::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20)
                    .build("cursing_arrow"));

    public static final Supplier<EntityType<SpectralSlash>> SPECTRAL_SLASH =
            ENTITY_TYPES.register("spectral_slash", () -> EntityType.Builder
                    .<SpectralSlash>of(SpectralSlash::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).noSave().fireImmune().clientTrackingRange(4).updateInterval(20)
                    .build("spectral_slash"));

    public static final Supplier<EntityType<Remnant>> REMNANT =
            ENTITY_TYPES.register("remnant", () -> EntityType.Builder
                    .of(Remnant::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.99F).eyeHeight(1.74F).ridingOffset(-0.7F).clientTrackingRange(8)
                    .build("remnant"));

    public static final Supplier<EntityType<PlayerBody>> PLAYER_BODY =
            ENTITY_TYPES.register("player_body", () -> EntityType.Builder
                    .<PlayerBody>of(PlayerBody::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(10)
                    .build("player_body"));

    public static final DeferredItem<DeferredSpawnEggItem> REMNANT_SPAWN_EGG =
            ITEMS.register("remnant_spawn_egg", () -> new DeferredSpawnEggItem(
                    REMNANT, 0x161616, 0xFFFFFF, new Item.Properties()));

    public static final DeferredItem<UnbindingCompoundItem> UNBINDING_COMPOUND_ITEM =
            ITEMS.register("unbinding_compound", () -> new UnbindingCompoundItem(new Item.Properties().durability(UnbindingCompoundItem.USES)));

    // A Unbinding Compound that's refilled with Potions of Cursing instead of breaking
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.BoundCipherItem> BOUND_CIPHER_ITEM =
            ITEMS.register("bound_cipher", () -> new net.funky_nightshade.funkysenchants.item.BoundCipherItem(
                    new Item.Properties().durability(net.funky_nightshade.funkysenchants.item.BoundCipherItem.USES)
                            .rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final DeferredItem<ModPointUpgradeItem> MOD_POINT_UPGRADE_ITEM =
            ITEMS.register("mod_point_upgrade", ModPointUpgradeItem::new);

    // Shimmers like a nether star
    public static final DeferredItem<Item> NETHER_STAR_SHARD_ITEM = ITEMS.registerSimpleItem("nether_star_shard",
            new Item.Properties().component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));

    // Goes in a Smithing Table with a Mod Capacity Upgrade to raise gear's mod point capacity. Shimmers like a nether star
    public static final DeferredItem<Item> CAPACITY_AUGMENT_ITEM = ITEMS.registerSimpleItem("capacity_augment",
            new Item.Properties().component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));

    // Open a beam puzzle when used: a 3x3 one with one beam, a 4x4 one with two, or a 5x5 one with three
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.RelicItem> COMMON_RELIC_ITEM = ITEMS.register("common_relic",
            () -> new net.funky_nightshade.funkysenchants.item.RelicItem(new Item.Properties().stacksTo(1), 3, 1));
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.RelicItem> EPIC_RELIC_ITEM = ITEMS.register("epic_relic",
            () -> new net.funky_nightshade.funkysenchants.item.RelicItem(new Item.Properties().stacksTo(1), 4, 2));
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.RelicItem> LEGENDARY_RELIC_ITEM = ITEMS.register("legendary_relic",
            () -> new net.funky_nightshade.funkysenchants.item.RelicItem(new Item.Properties().stacksTo(1), 5, 3));

    // Set in a relic's sources to beam their gem's colour; each wears a point per relic cracked
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.LensItem> DIAMOND_LENS_ITEM = ITEMS.register("diamond_lens",
            () -> new net.funky_nightshade.funkysenchants.item.LensItem(new Item.Properties().durability(16), RelicPuzzle.DIAMOND));
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.LensItem> AMETHYST_LENS_ITEM = ITEMS.register("amethyst_lens",
            () -> new net.funky_nightshade.funkysenchants.item.LensItem(new Item.Properties().durability(16), RelicPuzzle.AMETHYST));
    public static final DeferredItem<net.funky_nightshade.funkysenchants.item.LensItem> EMERALD_LENS_ITEM = ITEMS.register("emerald_lens",
            () -> new net.funky_nightshade.funkysenchants.item.LensItem(new Item.Properties().durability(16), RelicPuzzle.EMERALD));

    // Shimmers blue (ModGlints recolours its glint)
    public static final DeferredItem<DrainReducerItem> DRAIN_REDUCER_ITEM =
            ITEMS.register("drain_reducer", () -> new DrainReducerItem(new Item.Properties().stacksTo(64)
                    .component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)));

    public static final DeferredHolder<MenuType<?>, MenuType<ModdingBenchMenu>> MODDING_BENCH_MENU =
            MENUS.register("modding_bench_menu", () -> new MenuType<>(ModdingBenchMenu::new, FeatureFlags.DEFAULT_FLAGS));

    /** A Capacity shulker box's menu, one for each height from 4 rows to 8. */
    public static final List<DeferredHolder<MenuType<?>, MenuType<net.funky_nightshade.funkysenchants.gui.CapacityShulkerMenu>>>
            CAPACITY_SHULKER_MENUS = capacityShulkerMenus();

    private static List<DeferredHolder<MenuType<?>, MenuType<net.funky_nightshade.funkysenchants.gui.CapacityShulkerMenu>>> capacityShulkerMenus() {
        List<DeferredHolder<MenuType<?>, MenuType<net.funky_nightshade.funkysenchants.gui.CapacityShulkerMenu>>> menus = new ArrayList<>();
        for (int height = CapacityShulker.VANILLA_ROWS + 1; height <= CapacityShulker.MAX_ROWS; height++) {
            final int rows = height;
            menus.add(MENUS.register("shulker_box_" + rows + "_rows",
                    () -> new MenuType<net.funky_nightshade.funkysenchants.gui.CapacityShulkerMenu>(
                            (id, inventory) -> net.funky_nightshade.funkysenchants.gui.CapacityShulkerMenu.client(rows, id, inventory),
                            FeatureFlags.DEFAULT_FLAGS)));
        }
        return List.copyOf(menus);
    }



    // Creates a creative tab with the id "examplemod:example_tab" for the example item, that is placed after the combat tab
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.funkysenchants")) //The language key for the title of your CreativeModeTab
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> MOD_POINT_UPGRADE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(MODDING_BENCH_ITEM.get());
                if (FunkysConfig.INFUSER_ENABLED.get()) output.accept(MOD_INFUSER_ITEM.get());
                if (FunkysConfig.TRANSMUTER_ENABLED.get()) output.accept(TRANSMUTER_CAGE_ITEM.get());
                if (FunkysConfig.TRANSMUTER_ENABLED.get()) output.accept(TAINTED_TRANSMUTER_ITEM.get());
                if (FunkysConfig.TAINTED_ENABLED.get()) output.accept(TAINTED_MOD_ITEM.get());
                output.accept(MOD_POINT_UPGRADE_ITEM.get());
                output.accept(DRAIN_REDUCER_ITEM.get());
                output.accept(UNBINDING_COMPOUND_ITEM.get());
                output.accept(BOUND_CIPHER_ITEM.get());
                output.accept(NETHER_STAR_SHARD_ITEM.get());
                output.accept(CAPACITY_AUGMENT_ITEM.get());
                // Relics switched off: neither they nor the lenses set in them are listed
                if (FunkysConfig.RELICS_ENABLED.get()) {
                    output.accept(COMMON_RELIC_ITEM.get());
                    output.accept(EPIC_RELIC_ITEM.get());
                    output.accept(LEGENDARY_RELIC_ITEM.get());
                    output.accept(DIAMOND_LENS_ITEM.get());
                    output.accept(AMETHYST_LENS_ITEM.get());
                    output.accept(EMERALD_LENS_ITEM.get());
                }
                // The mods themselves have their own tabs, one per source of enchantments (see EnchantmentTabs)
            }).build());

    /** One level 1 stack of every enchantment mod, plus a blank Mob Essence. */
    public static List<ItemStack> allMods(HolderLookup.Provider registries) {
        List<ItemStack> mods = new ArrayList<>();
        // Like the tainted mod, a single blank entry: it captures its creature when used to kill one
        if (FunkysConfig.isModEnabled(MobEssence.ENCHANTMENT)) mods.add(MobEssence.createBlank());
        registries.lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(holder -> {
            if (holder.key().equals(MobEssence.ENCHANTMENT)) return;
            // A switched-off mod doesn't exist: not in the creative tabs or JEI either
            if (!FunkysConfig.isModEnabled(holder.key())) return;
            ItemStack stack = new ItemStack(ENCHANT_MOD_ITEM.get());
            stack.set(ENCHANT_MOD.get(), new EnchantMod(holder.key(), 1));
            mods.add(stack);
        });
        return mods;
    }

    public static final Supplier<BlockEntityType<ModdingBenchEntity>> MODDINGBENCH_BE = BLOCK_ENTITIES.register("moddingbench_be", () -> BlockEntityType.Builder.of(ModdingBenchEntity::new, MODDING_BENCH_BLOCK.get()).build(null));
    public static final Supplier<BlockEntityType<net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity>> MOD_INFUSER_BE = BLOCK_ENTITIES.register("mod_infuser_be", () -> BlockEntityType.Builder.of(net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity::new, MOD_INFUSER_BLOCK.get()).build(null));
    public static final Supplier<BlockEntityType<net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity>> TAINTED_TRANSMUTER_BE =
            BLOCK_ENTITIES.register("tainted_transmuter_be", () -> BlockEntityType.Builder.of(
                    net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity::new, TAINTED_TRANSMUTER_BLOCK.get()).build(null));

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public FunkysEnchants(IEventBus modEventBus, ModContainer modContainer) {
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(DisorientationWobblePayload::register);
        modEventBus.addListener(NegativeLoyaltyFlight::register);
        modEventBus.addListener(SpectralSlashSwingPayload::register);
        modEventBus.addListener(AvianFlightEffect::register);
        modEventBus.addListener(UpdraftEffect::register);
        modEventBus.addListener(DefuserEffect::register);
        modEventBus.addListener(GamblerHitPayload::register);
        modEventBus.addListener(LightningAspectPayload::register);
        modEventBus.addListener(ImprisonmentPayload::register);
        modEventBus.addListener(ResurrectionPayload::register);
        modEventBus.addListener(DismembermentPayload::register);
        modEventBus.addListener(AllayClick.Payload::register);
        modEventBus.addListener(StackStatus.Payload::register);
        modEventBus.addListener(MobEssenceAbilities::register);
        modEventBus.addListener(EssenceCapturePayload::register);
        modEventBus.addListener(TracerPayload::register);
        modEventBus.addListener(ContainmentChainPayload::register);
        modEventBus.addListener(StriderHeatPayload::register);
        modEventBus.addListener(RetrievedItemPayload::register);
        modEventBus.addListener(ModDataSyncPayload::register);
        NeoForge.EVENT_BUS.addListener(ModDataSyncPayload::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(GiveModCommand::register);
        NeoForge.EVENT_BUS.addListener(UpgradeCommand::register);
        NeoForge.EVENT_BUS.addListener(BlazeChamberEffect::onImpact);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, BlazeChamberEffect::onPhase);
        NeoForge.EVENT_BUS.addListener(TestOutpostCommand::register);
        // A relic open when its player leaves: its gems and reward are settled in time to be saved
        NeoForge.EVENT_BUS.addListener(net.funky_nightshade.funkysenchants.gui.RelicMenu::onLoggedOut);
        modEventBus.addListener(MobEssenceEffects::makeEssenceFoodsEdible);
        modEventBus.addListener(this::registerEntityAttributes);
        modEventBus.addListener(this::registerSpawnPlacements);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so items get registered
        // Their old ids, from before they were renamed to match their names, so ones already in worlds carry over
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(MODID, "bound_compound"),
                ResourceLocation.fromNamespaceAndPath(MODID, "unbinding_compound"));
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(MODID, "mod_drain_upgrade"),
                ResourceLocation.fromNamespaceAndPath(MODID, "drain_reducer"));
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(MODID, "relic"),
                ResourceLocation.fromNamespaceAndPath(MODID, "common_relic"));
        ITEMS.register(modEventBus);

        DATA_COMPONENTS.register(modEventBus);
        GLOBAL_LOOT_MODIFIER_SERIALIZERS.register(modEventBus);

        BLOCK_ENTITIES.register(modEventBus);

        MENUS.register(modEventBus);
        PARTICLE_TYPES.register(modEventBus);
        SOUND_EVENTS.register(modEventBus);

        ENTITY_TYPES.register(modEventBus);

        MOB_EFFECTS.register(modEventBus);
        RECIPE_SERIALIZERS.register(modEventBus);

        // Register the Deferred Register to the mod event bus so tabs get registered
        EnchantmentTabs.register();
        CREATIVE_MODE_TABS.register(modEventBus);

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (ExampleMod) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new TaintedModEffects());
        NeoForge.EVENT_BUS.register(new TaintedNegativeEffects());
        NeoForge.EVENT_BUS.register(new SpectralStrideEffect());
        NeoForge.EVENT_BUS.register(new SpiderLegsEffect());
        NeoForge.EVENT_BUS.register(new LiveReelEffect());
        NeoForge.EVENT_BUS.register(new DisarmingEffect());
        NeoForge.EVENT_BUS.register(new VelocityEffect());
        NeoForge.EVENT_BUS.register(new CurseOfDisorientationEffect());
        NeoForge.EVENT_BUS.register(new CurseOfEncumbermentEffect());
        NeoForge.EVENT_BUS.register(new DestructiveSneakEffect());
        NeoForge.EVENT_BUS.register(new PhoenixEffect());
        NeoForge.EVENT_BUS.register(new ResurrectionEffect());
        NeoForge.EVENT_BUS.register(new MobEssenceEffects());
        NeoForge.EVENT_BUS.register(new MobEssenceAbilities());
        NeoForge.EVENT_BUS.register(new SilverfishSniff());
        NeoForge.EVENT_BUS.register(new SquidCrawl());
        NeoForge.EVENT_BUS.register(new CurseOfClumsinessEffect());
        NeoForge.EVENT_BUS.register(new CurseOfHostilityEffect());
        NeoForge.EVENT_BUS.register(new net.funky_nightshade.funkysenchants.block.entity.VexPurification());
        NeoForge.EVENT_BUS.register(new LaundryDayEffect());
        NeoForge.EVENT_BUS.register(new ConscriptionEffect());
        NeoForge.EVENT_BUS.register(new ConscriptShields());
        NeoForge.EVENT_BUS.register(new DismembermentEffect());
        NeoForge.EVENT_BUS.register(new AugmentingProtectionEffect());
        NeoForge.EVENT_BUS.register(new ScalingEfficiencyEffect());
        NeoForge.EVENT_BUS.register(new StackStatus());
        NeoForge.EVENT_BUS.register(new HeatingEffect());
        NeoForge.EVENT_BUS.register(new ModdedGrindstone());
        NeoForge.EVENT_BUS.register(new CapacityEviction());
        NeoForge.EVENT_BUS.register(new AfterburnerEffect());
        NeoForge.EVENT_BUS.register(new AvianFlightEffect());
        NeoForge.EVENT_BUS.register(new UpdraftEffect());
        NeoForge.EVENT_BUS.register(new BrewBlasterEffect());
        NeoForge.EVENT_BUS.register(new UnmoddedEnchantmentRemover());
        NeoForge.EVENT_BUS.register(new AnimalHusbandryEffect());
        NeoForge.EVENT_BUS.register(new ReapingEffect());
        NeoForge.EVENT_BUS.register(new LightFootedEffect());
        NeoForge.EVENT_BUS.register(new TreeFellerEffect());
        NeoForge.EVENT_BUS.register(new StowingEffect());
        NeoForge.EVENT_BUS.register(new EndboundEffect());
        NeoForge.EVENT_BUS.register(new Containment());
        NeoForge.EVENT_BUS.register(new CoatingEffect());
        NeoForge.EVENT_BUS.register(new EnchantmentDescriptionsCompat());
        NeoForge.EVENT_BUS.register(new ExperienceDistillationEffect());
        NeoForge.EVENT_BUS.register(new ModBooks());
        NeoForge.EVENT_BUS.register(new TracerEffect());
        NeoForge.EVENT_BUS.register(new DraconicOverguardEffect());
        NeoForge.EVENT_BUS.register(new OverguardEffect());
        NeoForge.EVENT_BUS.register(new ConditionalModDrops());
        NeoForge.EVENT_BUS.register(new NeatFreakEffect());
        NeoForge.EVENT_BUS.register(new ExperiencedHunterEffect());
        NeoForge.EVENT_BUS.register(new RemnantSpawner());
        NeoForge.EVENT_BUS.register(new DeteriorationEffect());
        NeoForge.EVENT_BUS.register(new SpectralSlashEffect());
        NeoForge.EVENT_BUS.register(new HomingEffect());
        NeoForge.EVENT_BUS.register(new SeekingDeflectionEffect());
        NeoForge.EVENT_BUS.register(new ShrapnelEffect());
        NeoForge.EVENT_BUS.register(new ShieldBashEffect());
        NeoForge.EVENT_BUS.register(new ShieldRetaliationEffect());
        NeoForge.EVENT_BUS.register(new SpotterEffect());
        NeoForge.EVENT_BUS.register(new ExplosiveArrowsEffect());
        NeoForge.EVENT_BUS.register(new ResidualHarmEffect());
        NeoForge.EVENT_BUS.register(new PhaseEffect());
        NeoForge.EVENT_BUS.register(new BridgingEffect());
        NeoForge.EVENT_BUS.register(new GamblerEffect());
        NeoForge.EVENT_BUS.register(new BackstabberEffect());
        NeoForge.EVENT_BUS.register(new DefuserEffect());
        NeoForge.EVENT_BUS.register(new SwiftReloadEffect());
        NeoForge.EVENT_BUS.register(new ImbibitionEffect());
        NeoForge.EVENT_BUS.register(new CursedDragonFireball.Spawner());
        NeoForge.EVENT_BUS.register(new ReconstructionEffect());
        NeoForge.EVENT_BUS.register(new SepsisEffect());
        NeoForge.EVENT_BUS.addListener(net.funky_nightshade.funkysenchants.block.entity.ModdedGear::onTagsUpdated);
        NeoForge.EVENT_BUS.register(new LightningAspectEffect());
        NeoForge.EVENT_BUS.register(new ImprisoningAspectEffect());
        NeoForge.EVENT_BUS.register(new ModAdvancements());
        NeoForge.EVENT_BUS.register(new CurseOfDuplicationEffect());
        NeoForge.EVENT_BUS.register(new CurseOfAffiliationEffect());
        NeoForge.EVENT_BUS.register(new CurseOfBuoyancyEffect());
        NeoForge.EVENT_BUS.register(new CurseOfDeconstructionEffect());
        NeoForge.EVENT_BUS.register(new CurseOfMagnetismEffect());
        NeoForge.EVENT_BUS.register(new TransmuterPotionSplash());
        NeoForge.EVENT_BUS.register(new WolfArmorEffects());
        NeoForge.EVENT_BUS.register(new HorseCompanionEffect());
        NeoForge.EVENT_BUS.register(new OutpostBasementSpawner());
        NeoForge.EVENT_BUS.register(new SacrificialPawnEffect());
        NeoForge.EVENT_BUS.register(new LoyalRetrieverEffect());
        NeoForge.EVENT_BUS.register(new SummonerEffect());
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, FunkysConfig::onGetEnchantmentLevel);

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);
        modEventBus.addListener(this::removeVanillaEnchantingItems);

        // The settings: a server config per world, synced to players, editable in game with mods like Configured
        modContainer.registerConfig(ModConfig.Type.SERVER, FunkysConfig.SPEC);
        // What must be settled before a world loads (which built-in data packs exist)
        modContainer.registerConfig(ModConfig.Type.COMMON, StartupConfig.SPEC);
        modEventBus.addListener(ModConfigEvent.Loading.class, FunkysConfig::onConfigChanged);
        modEventBus.addListener(ModConfigEvent.Reloading.class, FunkysConfig::onConfigChanged);
        modEventBus.addListener(ModConfigEvent.Unloading.class, FunkysConfig::onConfigChanged);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        // The dispenser registry isn't thread safe, and this event runs in parallel with other mods
        event.enqueueWork(() -> {
            DispenserBlock.registerProjectileBehavior(CURSING_SPLASH_POTION_ITEM.get());
            DispenserBlock.registerProjectileBehavior(CURSING_ARROW_ITEM.get());
        });
    }

    private void registerEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(REMNANT.get(), Remnant.createAttributes().build());
        event.put(PLAYER_BODY.get(), PlayerBody.createAttributes().build());
    }

    private void registerSpawnPlacements(RegisterSpawnPlacementsEvent event) {
        event.register(REMNANT.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, RemnantSpawner::checkNightSpawn,
                RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        // Vanilla's potions are the last entries in this tab, so these land right after them
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) {
            if (FunkysConfig.CURSING_ITEMS_ENABLED.get()) {
                event.accept(CURSING_POTION_ITEM);
                event.accept(CURSING_SPLASH_POTION_ITEM);
            }
        }
        // Vanilla's tipped arrows are the last entries in this tab, so this lands right after them
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            if (FunkysConfig.CURSING_ITEMS_ENABLED.get()) event.accept(CURSING_ARROW_ITEM);
        }
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(REMNANT_SPAWN_EGG);
        }
    }

    private void removeVanillaEnchantingItems(BuildCreativeModeTabContentsEvent event) {
        if (!FunkysConfig.ENCHANTING_TABLE_ENABLED.get()) removeCreativeItem(event, new ItemStack(Items.ENCHANTING_TABLE));
        // With mods as books, vanilla's enchanted books stay in the Ingredients tab and search
        if (ModBooks.enabled()) return;
        // Each book entry has its own stored enchantments, so a plain book stack wouldn't match them.
        java.util.List<ItemStack> entries = new java.util.ArrayList<>(event.getParentEntries());
        entries.addAll(event.getSearchEntries());
        entries.stream()
                .filter(stack -> stack.is(Items.ENCHANTED_BOOK))
                .forEach(stack -> removeCreativeItem(event, stack));
    }

    private static void removeCreativeItem(BuildCreativeModeTabContentsEvent event, ItemStack stack) {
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
        event.addListener(new ModDropTableManager());
    }

    // Enchanting tables can't be placed or used unless the config switches them on
    @SubscribeEvent
    public void onEnchantingTableUse(PlayerInteractEvent.RightClickBlock event) {
        if (!FunkysConfig.ENCHANTING_TABLE_ENABLED.get()
                && event.getLevel().getBlockState(event.getPos()).is(Blocks.ENCHANTING_TABLE)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public void onEnchantingTablePlace(BlockEvent.EntityPlaceEvent event) {
        if (!FunkysConfig.ENCHANTING_TABLE_ENABLED.get() && event.getPlacedBlock().is(Blocks.ENCHANTING_TABLE)) {
            event.setCanceled(true);
        }
    }

    /** Whether this block is one switched off in the config: the Mod Infuser or the Tainted Transmuter. */
    private static boolean isSwitchedOff(net.minecraft.world.level.block.state.BlockState state) {
        return !FunkysConfig.INFUSER_ENABLED.get() && state.is(MOD_INFUSER_BLOCK.get())
                || !FunkysConfig.TRANSMUTER_ENABLED.get() && state.is(TAINTED_TRANSMUTER_BLOCK.get());
    }

    // A switched-off Mod Infuser or Tainted Transmuter can't be used or placed, like a switched-off enchanting table
    @SubscribeEvent
    public void onSwitchedOffBlockUse(PlayerInteractEvent.RightClickBlock event) {
        if (isSwitchedOff(event.getLevel().getBlockState(event.getPos()))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public void onSwitchedOffBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (isSwitchedOff(event.getPlacedBlock())) event.setCanceled(true);
    }

    /** What an enchanting table puts on gear is installed as mods straight away, bound if the config says so. */
    @SubscribeEvent
    public void onEnchantingTableEnchant(net.neoforged.neoforge.event.entity.player.PlayerEnchantItemEvent event) {
        if (event.getEntity().level().isClientSide) return;
        ModdedGear.installUnmoddedEnchantments(event.getEnchantedItem(),
                event.getEntity().level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT),
                FunkysConfig.ENCHANTING_TABLE_BINDS.get(), key -> true);
    }

    /** With the config's say-so, two identical mods combine in an anvil into one a level higher. */
    @SubscribeEvent
    public void onModAnvilUpgrade(AnvilUpdateEvent event) {
        // Books standing for mods upgrade just as the mods do
        ItemStack left = ModBooks.asMod(event.getLeft());
        ItemStack right = ModBooks.asMod(event.getRight());
        if (!FunkysConfig.ANVIL_MOD_UPGRADING.get() || !left.is(ENCHANT_MOD_ITEM.get())
                || left.getCount() != 1 || !ItemStack.isSameItemSameComponents(left, right)) return;
        net.minecraft.world.level.Level level = event.getPlayer().level();
        if (!InfuserBaseEntity.canUpgrade(left, level)) return;
        EnchantMod mod = left.get(ENCHANT_MOD.get());
        ItemStack result = left.copy();
        result.set(ENCHANT_MOD.get(), mod.withLevel(mod.level() + 1));
        event.setOutput(result);
        event.setCost(InfuserBaseEntity.upgradeCost(left, level));
        event.setMaterialCost(1);
    }

    // Last, so that with mods as books a mod recipe (upgrading, Phoenix, Icarus) that took the books has made its
    // output by now: that stands. Anything else done with a book, like putting it on gear, is turned away.
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public void onEnchantedBookAnvilUse(AnvilUpdateEvent event) {
        if (event.getLeft().is(Items.ENCHANTED_BOOK) || event.getRight().is(Items.ENCHANTED_BOOK)) {
            if (ModBooks.enabled() && !event.getOutput().isEmpty()) return;
            event.setCanceled(true);
        }
    }

    // Merging would copy the right item's enchantments without its mods, and the result would then be deleted.
    @SubscribeEvent
    public void onEnchantedGearAnvilMerge(AnvilUpdateEvent event) {
        // Two books standing for mods are left to the mod recipes
        if (ModBooks.isModBook(event.getLeft()) && ModBooks.isModBook(event.getRight())) return;
        if (event.getLeft().is(event.getRight().getItem())
                && EnchantmentHelper.hasAnyEnchantments(event.getRight())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onIcarusAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack elytra = findElytra(event.getLeft(), event.getRight());
        ItemStack legendaryMod = findLegendaryMod(event.getLeft(), event.getRight(),
                event.getPlayer().level().registryAccess());
        if (elytra.isEmpty() || legendaryMod.isEmpty()) return;

        ItemStack result = new ItemStack(ENCHANT_MOD_ITEM.get());
        result.set(ENCHANT_MOD.get(), new EnchantMod(SpecialModType.ICARUS.enchantmentKey(), 1));
        event.setOutput(result);
        event.setCost(10);
        event.setMaterialCost(1);
    }

    @SubscribeEvent
    public void onIcarusAnvilCraft(AnvilRepairEvent event) {
        if (event.getEntity().level().isClientSide
                || SpecialModType.of(ModBooks.asMod(event.getOutput())) != SpecialModType.ICARUS) return;
        ModAdvancements.award(event.getEntity(), ModAdvancements.ARMORED_FLIGHT);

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
        if (net.funky_nightshade.funkysenchants.block.entity.ModdedGear.isElytra(first)) return first;
        if (net.funky_nightshade.funkysenchants.block.entity.ModdedGear.isElytra(second)) return second;
        return ItemStack.EMPTY;
    }

    private static ItemStack findLegendaryMod(ItemStack first, ItemStack second, HolderLookup.Provider registries) {
        if (isLegendaryMod(first, registries)) return first;
        if (isLegendaryMod(second, registries)) return second;
        return ItemStack.EMPTY;
    }

    /** Any mod of legendary rarity (the same rarity its item shows), but not an Icarus mod itself. */
    public static boolean isLegendaryMod(ItemStack stack, HolderLookup.Provider registries) {
        stack = ModBooks.asMod(stack);
        if (!stack.is(ENCHANT_MOD_ITEM.get()) || SpecialModType.of(stack) == SpecialModType.ICARUS) return false;
        return ModRarity.of(stack, registries) == ModRarity.LEGENDARY;
    }

    @SubscribeEvent
    public void onRegisterBrewingRecipes(RegisterBrewingRecipesEvent event) {
        event.getBuilder().addRecipe(new CursingSplashPotionRecipe());
    }

    @SubscribeEvent
    public void onVillagerTrades(VillagerTradesEvent event) {
        event.getTrades().values().forEach(trades -> {
            // Librarians' book trades stay only with mods as books and the config allowing them. Trades are set up
            // before a world's config loads, so it's read when the villager picks them; one it may not sell gives no
            // offer.
            trades.replaceAll(trade -> {
                if (!(trade instanceof VillagerTrades.EnchantBookForEmeralds)) return trade;
                return (trader, random) -> ModBooks.enabled() && FunkysConfig.LIBRARIAN_BOOK_TRADES.get()
                        ? trade.getOffer(trader, random) : null;
            });
            // Enchanted gear (an armorer's diamond armor, a toolsmith's tools...) is sold plain instead, if the config
            // says so. Trades are set up before a world's config loads, so it's read when the villager picks them.
            trades.replaceAll(trade -> {
                if (!(trade instanceof VillagerTrades.EnchantedItemForEmeralds enchanted)) return trade;
                VillagerTrades.ItemListing plain = plainVersion(enchanted);
                return (trader, random) -> FunkysConfig.VILLAGERS_REMOVE_ENCHANTMENTS.get()
                        ? plain.getOffer(trader, random) : enchanted.getOffer(trader, random);
            });
        });
    }

    /**
     * The same trade with the item unenchanted, at vanilla's base price (without the markup it adds for the
     * enchantments), with the same uses, villager XP and price multiplier.
     */
    private static VillagerTrades.ItemListing plainVersion(VillagerTrades.EnchantedItemForEmeralds enchanted) {
        int baseCost = net.neoforged.fml.util.ObfuscationReflectionHelper.getPrivateValue(
                VillagerTrades.EnchantedItemForEmeralds.class, enchanted, "baseEmeraldCost");
        return (trader, random) -> {
            net.minecraft.world.item.trading.MerchantOffer offer = enchanted.getOffer(trader, random);
            if (offer == null) return null;
            ItemStack plain = new ItemStack(offer.getResult().getItem());
            maybeAddVillagerMod(trader, plain, random);
            return new net.minecraft.world.item.trading.MerchantOffer(
                    new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, Math.min(baseCost, 64)),
                    plain, offer.getMaxUses(), offer.getXp(), offer.getPriceMultiplier());
        };
    }

    /**
     * Now and then, gear a villager sells plain comes with one of the mods that villager's profession can sell
     * (drops.trades.villagers.mods) that fits it, at level I and bound, so it's part of the item rather than a mod to
     * take off.
     */
    private static void maybeAddVillagerMod(net.minecraft.world.entity.Entity trader, ItemStack gear,
                                            net.minecraft.util.RandomSource random) {
        if (!(trader instanceof net.minecraft.world.entity.npc.Villager villager)
                || random.nextFloat() >= FunkysConfig.DROPS_TRADES_VILLAGERS_GEAR_MOD_CHANCE.get()) return;
        ResourceLocation profession = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION
                .getKey(villager.getVillagerData().getProfession());
        var lookup = villager.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        List<net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment>> fitting = new ArrayList<>();
        for (FunkysConfig.VillagerTrade trade : FunkysConfig.VILLAGER_TRADES.get()) {
            if (!trade.profession().equals(profession) || !FunkysConfig.isModEnabled(trade.mod())) continue;
            lookup.get(trade.mod()).filter(holder -> ModdedGear.supports(holder, gear)).ifPresent(fitting::add);
        }
        if (fitting.isEmpty()) return;
        var chosen = fitting.get(random.nextInt(fitting.size()));
        gear.enchant(chosen, 1);
        var key = chosen.unwrapKey().orElseThrow();
        ModdedGear.installUnmoddedEnchantments(gear, lookup, true, key::equals);
    }

    public static java.util.Optional<TaintedMod> generateTaintedMod(net.minecraft.core.RegistryAccess registryAccess) {
        // Tainted mods switched off: none can be made, so none drop, are bartered or revealed
        if (!FunkysConfig.TAINTED_ENABLED.get()) return java.util.Optional.empty();
        return TaintedModSettingsManager.generate(registryAccess);
    }

    @SubscribeEvent
    public void onGrindstonePlace(GrindstoneEvent.OnPlaceItem event) {
        ItemStack top = event.getTopItem();
        ItemStack bottom = event.getBottomItem();
        if (ModdedGear.modKeys(top).isEmpty() && ModdedGear.modKeys(bottom).isEmpty()) return; // vanilla behavior

        boolean merging = !top.isEmpty() && !bottom.isEmpty();
        ItemStack base = top.isEmpty() ? bottom : top;
        // In singleplayer CommonHooks returns the server's registry on the client thread too, and a client
        // stack holding server enchantments can't be encoded, which disconnects the player.
        var lookup = EffectiveSide.get().isClient()
                ? ClientHooks.resolveLookup(Registries.ENCHANTMENT)
                : CommonHooks.resolveLookup(Registries.ENCHANTMENT);
        // The bottom item is used up by a merge, so its bound mods would be lost with it.
        boolean mergeAllowed = !merging || (top.is(bottom.getItem()) && top.isDamageableItem()
                && top.getCount() == 1 && bottom.getCount() == 1 && !ModdedGear.hasBoundMod(bottom));
        if (lookup == null || !mergeAllowed) {
            event.setCanceled(true);
            return;
        }

        ItemStack output = base.copy();
        removeUnboundMods(output, lookup);
        if (merging) {
            repairFromMerge(output, top, bottom);
        } else if (ItemStack.matches(output, base)) {
            event.setCanceled(true); // only bound mods, so there's nothing to grind
            return;
        }
        event.setOutput(output);

        // Bound mods stay on the output, so they pay nothing. A merge also grinds up all of the bottom item's mods.
        int total = xpValue(base, ModdedGear.modKeys(output)) + (merging ? xpValue(bottom, Set.of()) : 0);
        if (total > 0) {
            int half = (int) Math.ceil(total / 2.0);
            event.setXp(half + RandomSource.create().nextInt(half));
        } else {
            event.setXp(0);
        }
    }

    private static void removeUnboundMods(
            ItemStack gear, net.minecraft.core.HolderLookup.RegistryLookup<Enchantment> lookup) {
        List<ItemStack> before = ModdedGear.installedMods(gear);
        List<ItemStack> after = new ArrayList<>(before.size());
        for (int slot = 0; slot < before.size(); slot++) {
            after.add(ModdedGear.isSlotBound(gear, slot) ? before.get(slot) : ItemStack.EMPTY);
        }
        ModdingBenchMenu.applyMods(gear, before, after, lookup);
        if (after.stream().allMatch(ItemStack::isEmpty)) gear.remove(INSTALLED_MODS.get());
    }

    // Vanilla's grindstone repair formula: the two items' durability plus a 5% bonus.
    private static void repairFromMerge(ItemStack output, ItemStack top, ItemStack bottom) {
        int maxDamage = Math.max(top.getMaxDamage(), bottom.getMaxDamage());
        int topDurability = top.getMaxDamage() - top.getDamageValue();
        int bottomDurability = bottom.getMaxDamage() - bottom.getDamageValue();
        int durability = topDurability + bottomDurability + maxDamage * 5 / 100;
        output.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, maxDamage);
        output.setDamageValue(Math.max(maxDamage - durability, 0));
    }

    private static int xpValue(ItemStack stack, Set<ResourceKey<Enchantment>> keptKeys) {
        int total = 0;
        for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
            Holder<Enchantment> h = entry.getKey();
            if (!h.unwrapKey().map(keptKeys::contains).orElse(false)) {
                total += h.value().getMinCost(entry.getIntValue());
            }
        }
        return total;
    }

}
