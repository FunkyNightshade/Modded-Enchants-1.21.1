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

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(FunkysEnchants.ENCHANT_MOD_ITEM.get(), EnchantModSubtypes.INSTANCE);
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
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (!compactedAway.isEmpty()) jeiRuntime.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, compactedAway);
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
            icarus.set(FunkysEnchants.SPECIAL_MOD.get(), SpecialModType.ICARUS);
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
            SpecialModType special = stack.get(FunkysEnchants.SPECIAL_MOD.get());
            MobEssence essence = stack.get(FunkysEnchants.MOB_ESSENCE.get());
            return mod.enchantment().location() + "|" + (special == null ? "" : special.name())
                    + "|" + (essence == null ? "" : essence.id());
        }

        @Override
        public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
            Object data = getSubtypeData(stack, context);
            return data == null ? "" : data.toString();
        }
    }
}
