package net.funky_nightshade.funkysenchants.compat.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.MobEssence;
import net.funky_nightshade.funkysenchants.ModDropInfo;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.SpecialModType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.funky_nightshade.funkysenchants.GearCapacityUpgradeRecipe;
import java.util.ArrayList;

import javax.annotation.Nullable;
import java.util.List;

/**
 * JEI integration, loaded only when JEI is installed. It tells each kind of mod apart (they're all one item with
 * different components), shows where mods drop and which creatures a Mob Essence captures, adds the Splash Potion of
 * Cursing brewing recipe, and gives the blocks and special items an info page.
 */
@JeiPlugin
public final class FunkysEnchantsJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "jei_plugin");

    /** The per-color crafting recipes shown instead as one cycling recipe, hidden once JEI is running. */
    private List<RecipeHolder<CraftingRecipe>> compactedAway = List.of();
    /** Blank mod recipes to hide: all of them with duplication off, or with relics off the relic versions (shown with a mod instead). */
    private List<RecipeHolder<CraftingRecipe>> relicBlankRecipes = List.of();

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(FunkysEnchants.ENCHANT_MOD_ITEM.get(), EnchantModSubtypes.INSTANCE);
        registration.registerSubtypeInterpreter(FunkysEnchants.MODDING_BENCH_ITEM.get(), BenchSubtypes.INSTANCE);
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var guiHelper = registration.getJeiHelpers().getGuiHelper();
        ItemStack modIcon = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        registration.addRecipeCategories(
                new ModDropsCategory(guiHelper, ModDropsCategory.TYPE, "jei.funkysenchants.category.mod_drops", modIcon),
                new ModDropsCategory(guiHelper, ModDropsCategory.CAPTURE_TYPE,
                        "jei.funkysenchants.category.essence_capture", MobEssence.createBlank()));
    }

    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
        registration.getCraftingCategory().addExtension(CompactedCraftingRecipe.class, CompactedCraftingRecipe.EXTENSION);
        // Mod books in place of mod items while mods are books
        registration.getCraftingCategory().addExtension(net.funky_nightshade.funkysenchants.ModBookShapedRecipe.class,
                new ModBookCraftingExtension<>());
        registration.getCraftingCategory().addExtension(net.funky_nightshade.funkysenchants.ModBookShapelessRecipe.class,
                new ModBookCraftingExtension<>());
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (!compactedAway.isEmpty()) jeiRuntime.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, compactedAway);
        if (!relicBlankRecipes.isEmpty()) jeiRuntime.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, relicBlankRecipes);
        // Relics switched off: neither they nor their lenses are listed (JEI starts over on joining a world, so this
        // follows the world's config)
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.RELICS_ENABLED.get()) {
            java.util.List<net.minecraft.world.item.ItemStack> relicItems = java.util.stream.Stream.of(
                            FunkysEnchants.COMMON_RELIC_ITEM, FunkysEnchants.EPIC_RELIC_ITEM, FunkysEnchants.LEGENDARY_RELIC_ITEM,
                            FunkysEnchants.DIAMOND_LENS_ITEM, FunkysEnchants.AMETHYST_LENS_ITEM, FunkysEnchants.EMERALD_LENS_ITEM)
                    .map(item -> new net.minecraft.world.item.ItemStack(item.get()))
                    .toList();
            jeiRuntime.getIngredientManager().removeIngredientsAtRuntime(
                    mezz.jei.api.constants.VanillaTypes.ITEM_STACK, relicItems);
        }
        // A switched-off Mod Infuser or Tainted Transmuter: not listed
        java.util.List<net.minecraft.world.item.ItemStack> blocks = new java.util.ArrayList<>();
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.INFUSER_ENABLED.get()) {
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.MOD_INFUSER_ITEM.get()));
        }
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.TRANSMUTER_ENABLED.get()) {
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.TAINTED_TRANSMUTER_ITEM.get()));
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.TRANSMUTER_CAGE_ITEM.get()));
        }
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.DUPLICATION_ENABLED.get()) {
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.BLANK_COMMON_MOD_ITEM.get()));
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.BLANK_EPIC_MOD_ITEM.get()));
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.BLANK_LEGENDARY_MOD_ITEM.get()));
        }
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.CURSING_ITEMS_ENABLED.get()) {
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()));
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get()));
            blocks.add(new net.minecraft.world.item.ItemStack(FunkysEnchants.CURSING_ARROW_ITEM.get()));
        }
        if (!blocks.isEmpty()) {
            jeiRuntime.getIngredientManager().removeIngredientsAtRuntime(mezz.jei.api.constants.VanillaTypes.ITEM_STACK, blocks);
        }
        // Tainted mods switched off: not listed either
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.TAINTED_ENABLED.get()) {
            jeiRuntime.getIngredientManager().removeIngredientsAtRuntime(mezz.jei.api.constants.VanillaTypes.ITEM_STACK,
                    java.util.List.of(new net.minecraft.world.item.ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get())));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        // Recipes that differ only in a color show as one recipe cycling through the colors
        var level = Minecraft.getInstance().level;
        if (level != null) {
            List<RecipeHolder<CraftingRecipe>> replaced = new ArrayList<>();
            registration.addRecipes(RecipeTypes.CRAFTING, CompactedCraftingRecipe.compact(
                    level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING), level.registryAccess(), replaced));
            compactedAway = replaced;
            // Mod duplication switched off: no blank mod recipes at all
            if (!net.funky_nightshade.funkysenchants.FunkysConfig.DUPLICATION_ENABLED.get()) {
                relicBlankRecipes = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                        .filter(holder -> holder.value() instanceof net.funky_nightshade.funkysenchants.BlankModRecipe)
                        .toList();
            }
            // Relics switched off: blank mods take a mod of their rarity in the middle instead (see BlankModRecipe)
            else if (!net.funky_nightshade.funkysenchants.FunkysConfig.RELICS_ENABLED.get()) {
                List<RecipeHolder<CraftingRecipe>> relicVersions = new ArrayList<>();
                List<RecipeHolder<CraftingRecipe>> modVersions = new ArrayList<>();
                List<net.minecraft.world.item.ItemStack> allMods = FunkysEnchants.allMods(level.registryAccess());
                for (RecipeHolder<CraftingRecipe> holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
                    if (!(holder.value() instanceof net.funky_nightshade.funkysenchants.BlankModRecipe blank)) continue;
                    net.minecraft.core.NonNullList<net.minecraft.world.item.crafting.Ingredient> ingredients =
                            net.minecraft.core.NonNullList.create();
                    ingredients.addAll(blank.getIngredients());
                    if (ingredients.size() != 9) continue;
                    ingredients.set(net.funky_nightshade.funkysenchants.BlankModRecipe.CENTER,
                            net.minecraft.world.item.crafting.Ingredient.of(allMods.stream().filter(mod ->
                                    net.funky_nightshade.funkysenchants.BlankModRecipe.isModOfRarity(
                                            mod, blank.rarity(), level.registryAccess()))));
                    var pattern = new net.minecraft.world.item.crafting.ShapedRecipePattern(3, 3, ingredients, java.util.Optional.empty());
                    modVersions.add(new RecipeHolder<>(holder.id().withSuffix("_with_mod"),
                            new net.minecraft.world.item.crafting.ShapedRecipe(blank.getGroup(), blank.category(), pattern,
                                    blank.getResultItem(level.registryAccess()))));
                    relicVersions.add(holder);
                }
                registration.addRecipes(RecipeTypes.CRAFTING, modVersions);
                relicBlankRecipes = relicVersions;
            }
        }
        if (connection != null) registration.addRecipes(ModDropsCategory.TYPE, ModDropInfo.all(connection.registryAccess()));
        registration.addRecipes(ModDropsCategory.CAPTURE_TYPE, ModDropInfo.essenceCaptures());

        registration.addRecipes(RecipeTypes.SMITHING, capacityUpgrades());

        registration.addRecipes(RecipeTypes.BREWING, List.of(registration.getVanillaRecipeFactory().createBrewingRecipe(
                List.of(new ItemStack(Items.GUNPOWDER)),
                new ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()),
                new ItemStack(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get()),
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "cursing_splash_potion"))));

        info(registration, FunkysEnchants.MODDING_BENCH_ITEM.get().getDefaultInstance(), "modding_bench");
        info(registration, FunkysEnchants.MOD_INFUSER_ITEM.get().getDefaultInstance(), "mod_infuser");
        info(registration, FunkysEnchants.TRANSMUTER_CAGE_ITEM.get().getDefaultInstance(), "transmuter_cage");
        info(registration, FunkysEnchants.TAINTED_TRANSMUTER_ITEM.get().getDefaultInstance(), "tainted_transmuter");
        info(registration, FunkysEnchants.TAINTED_MOD_ITEM.get().getDefaultInstance(), "tainted_mod");
        info(registration, FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get().getDefaultInstance(), "mod_point_upgrade");
        info(registration, FunkysEnchants.REMNANT_SPAWN_EGG.get().getDefaultInstance(), "remnant");
        info(registration, MobEssence.createBlank(), "mob_essence");
        // These items already have a description for their tooltip
        registration.addItemStackInfo(FunkysEnchants.UNBINDING_COMPOUND_ITEM.get().getDefaultInstance(),
                Component.translatable("item.funkysenchants.unbinding_compound.description"));
        registration.addItemStackInfo(FunkysEnchants.BOUND_CIPHER_ITEM.get().getDefaultInstance(),
                Component.translatable("item.funkysenchants.bound_cipher.description"));
        registration.addItemStackInfo(FunkysEnchants.DRAIN_REDUCER_ITEM.get().getDefaultInstance(),
                Component.translatable("item.funkysenchants.drain_reducer.description"));
        registration.addItemStackInfo(FunkysEnchants.CURSING_POTION_ITEM.get().getDefaultInstance(),
                Component.translatable("item.funkysenchants.cursing_potion.description"));
        registration.addItemStackInfo(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get().getDefaultInstance(),
                Component.translatable("item.funkysenchants.cursing_splash_potion.description"));
        registration.addItemStackInfo(FunkysEnchants.CURSING_ARROW_ITEM.get().getDefaultInstance(),
                Component.translatable("item.funkysenchants.cursing_arrow.description"));

        if (connection != null) {
            List<ItemStack> mods = FunkysEnchants.allMods(connection.registryAccess()).stream()
                    .filter(stack -> !MobEssence.isBlank(stack))
                    // With mods as books, each shown as its book
                    .map(stack -> net.funky_nightshade.funkysenchants.ModBooks.asBook(stack, connection.registryAccess()))
                    .toList();
            registration.addItemStackInfo(mods, Component.translatable("jei.funkysenchants.info.enchant_mod"));

            // Anvil: a totem of undying and any mod make Phoenix; an elytra and any legendary mod make Icarus
            var factory = registration.getVanillaRecipeFactory();
            List<ItemStack> anyMod = new ArrayList<>(mods);
            anyMod.add(new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get()));
            ItemStack phoenix = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
            phoenix.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.ENCHANTMENT,
                    ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "phoenix")), 1));
            List<ItemStack> legendary = mods.stream()
                    .filter(stack -> FunkysEnchants.isLegendaryMod(stack, connection.registryAccess()))
                    .toList();
            ItemStack icarus = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
            icarus.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(SpecialModType.ICARUS.enchantmentKey(), 1));
            registration.addRecipes(RecipeTypes.ANVIL, List.of(
                    factory.createAnvilRecipe(new ItemStack(Items.TOTEM_OF_UNDYING), anyMod,
                            List.of(net.funky_nightshade.funkysenchants.ModBooks.asBook(phoenix, connection.registryAccess())),
                            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "phoenix_anvil")),
                    factory.createAnvilRecipe(new ItemStack(Items.ELYTRA), legendary,
                            List.of(net.funky_nightshade.funkysenchants.ModBooks.asBook(icarus, connection.registryAccess())),
                            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "icarus_anvil"))));
        }
    }

    /**
     * The capacity upgrade is one recipe matching any gear, which JEI can't list by itself, so it gets a plain
     * smithing recipe per piece of gear (other mods' included) to show and to look up by item.
     */
    private static List<RecipeHolder<SmithingRecipe>> capacityUpgrades() {
        Ingredient template = Ingredient.of(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get());
        Ingredient addition = Ingredient.of(FunkysEnchants.CAPACITY_AUGMENT_ITEM.get());
        List<RecipeHolder<SmithingRecipe>> recipes = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack gear = item.getDefaultInstance();
            if (!GearCapacityUpgradeRecipe.INSTANCE.isBaseIngredient(gear)) continue;
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID,
                    "jei/capacity_upgrade/" + itemId.getNamespace() + "/" + itemId.getPath());
            recipes.add(new RecipeHolder<>(id, new SmithingTransformRecipe(template, Ingredient.of(item), addition,
                    GearCapacityUpgradeRecipe.upgraded(gear))));
        }
        return recipes;
    }

    private static void info(IRecipeRegistration registration, ItemStack stack, String key) {
        registration.addItemStackInfo(stack, Component.translatable("jei.funkysenchants.info." + key));
    }

    /**
     * Every mod is the same item, told apart by its enchantment, special type and captured essence. The level is left
     * out so a recipe asking for a mod accepts it at any level, and JEI lists each mod once.
     */
    private enum EnchantModSubtypes implements ISubtypeInterpreter<ItemStack> {
        INSTANCE;

        @Override
        @Nullable
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod == null) return null;
            MobEssence essence = stack.get(FunkysEnchants.MOB_ESSENCE.get());
            return mod.enchantment().location()
                    + "|" + (essence == null ? "" : essence.id());
        }

        @Override
        public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
            Object data = getSubtypeData(stack, context);
            return data == null ? "" : data.toString();
        }
    }

    /**
     * Modding benches are one item, told apart by cloth colour (the block_state component), so a dye recipe's bench
     * slot cycles through every colour it accepts instead of JEI folding them into one.
     */
    private enum BenchSubtypes implements ISubtypeInterpreter<ItemStack> {
        INSTANCE;

        @Override
        @Nullable
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            var states = stack.get(net.minecraft.core.component.DataComponents.BLOCK_STATE);
            var color = states == null ? null
                    : states.get(net.funky_nightshade.funkysenchants.block.ModdingBenchBlock.COLOR);
            // Plain (red) benches, with or without a "none" colour, are one subtype
            return color == null || color == net.funky_nightshade.funkysenchants.block.ModdingBenchBlock.Color.NONE
                    ? null : color.getSerializedName();
        }

        @Override
        public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
            Object data = getSubtypeData(stack, context);
            return data == null ? "" : data.toString();
        }
    }
}
