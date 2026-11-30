package net.funky_nightshade.moddedenchants.compat.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.MobEssence;
import net.funky_nightshade.moddedenchants.ModDropInfo;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.funky_nightshade.moddedenchants.GearCapacityUpgradeRecipe;
import java.util.ArrayList;

import javax.annotation.Nullable;
import java.util.List;

/**
 * JEI integration, loaded only when JEI is installed. It tells each kind of mod apart (they're all one item with
 * different components), shows where mods drop and which creatures a Mob Essence captures, adds the Splash Potion of
 * Cursing brewing recipe, and gives the blocks and special items an info page.
 */
@JeiPlugin
public final class ModdedEnchantsJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(ModdedEnchants.ENCHANT_MOD_ITEM.get(), EnchantModSubtypes.INSTANCE);
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var guiHelper = registration.getJeiHelpers().getGuiHelper();
        ItemStack modIcon = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
        registration.addRecipeCategories(
                new ModDropsCategory(guiHelper, ModDropsCategory.TYPE, "jei.moddedenchants.category.mod_drops", modIcon),
                new ModDropsCategory(guiHelper, ModDropsCategory.CAPTURE_TYPE,
                        "jei.moddedenchants.category.essence_capture", MobEssence.createBlank()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) registration.addRecipes(ModDropsCategory.TYPE, ModDropInfo.all(connection.registryAccess()));
        registration.addRecipes(ModDropsCategory.CAPTURE_TYPE, ModDropInfo.essenceCaptures());

        registration.addRecipes(RecipeTypes.SMITHING, capacityUpgrades());

        registration.addRecipes(RecipeTypes.BREWING, List.of(registration.getVanillaRecipeFactory().createBrewingRecipe(
                List.of(new ItemStack(Items.GUNPOWDER)),
                new ItemStack(ModdedEnchants.CURSING_POTION_ITEM.get()),
                new ItemStack(ModdedEnchants.CURSING_SPLASH_POTION_ITEM.get()),
                ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "cursing_splash_potion"))));

        info(registration, ModdedEnchants.MODDING_BENCH_ITEM.get().getDefaultInstance(), "modding_bench");
        info(registration, ModdedEnchants.MOD_INFUSER_ITEM.get().getDefaultInstance(), "mod_infuser");
        info(registration, ModdedEnchants.TRANSMUTER_CAGE_ITEM.get().getDefaultInstance(), "transmuter_cage");
        info(registration, ModdedEnchants.TAINTED_TRANSMUTER_ITEM.get().getDefaultInstance(), "tainted_transmuter");
        info(registration, ModdedEnchants.TAINTED_MOD_ITEM.get().getDefaultInstance(), "tainted_mod");
        info(registration, ModdedEnchants.MOD_POINT_UPGRADE_ITEM.get().getDefaultInstance(), "mod_point_upgrade");
        info(registration, ModdedEnchants.REMNANT_SPAWN_EGG.get().getDefaultInstance(), "remnant");
        info(registration, MobEssence.createBlank(), "mob_essence");
        // These items already have a description for their tooltip
        registration.addItemStackInfo(ModdedEnchants.BOUND_COMPOUND_ITEM.get().getDefaultInstance(),
                Component.translatable("item.moddedenchants.bound_compound.description"));
        registration.addItemStackInfo(ModdedEnchants.DRAIN_REDUCER_ITEM.get().getDefaultInstance(),
                Component.translatable("item.moddedenchants.drain_reducer.description"));
        registration.addItemStackInfo(ModdedEnchants.CURSING_POTION_ITEM.get().getDefaultInstance(),
                Component.translatable("item.moddedenchants.cursing_potion.description"));
        registration.addItemStackInfo(ModdedEnchants.CURSING_SPLASH_POTION_ITEM.get().getDefaultInstance(),
                Component.translatable("item.moddedenchants.cursing_splash_potion.description"));
        registration.addItemStackInfo(ModdedEnchants.CURSING_ARROW_ITEM.get().getDefaultInstance(),
                Component.translatable("item.moddedenchants.cursing_arrow.description"));

        if (connection != null) {
            List<ItemStack> mods = ModdedEnchants.allMods(connection.registryAccess()).stream()
                    .filter(stack -> !MobEssence.isBlank(stack))
                    .toList();
            registration.addItemStackInfo(mods, Component.translatable("jei.moddedenchants.info.enchant_mod"));

            // Anvil: a totem of undying and any mod make Phoenix; an elytra and any legendary mod make Icarus
            var factory = registration.getVanillaRecipeFactory();
            List<ItemStack> anyMod = new ArrayList<>(mods);
            anyMod.add(new ItemStack(ModdedEnchants.TAINTED_MOD_ITEM.get()));
            ItemStack phoenix = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
            phoenix.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.ENCHANTMENT,
                    ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "phoenix")), 1));
            List<ItemStack> legendary = mods.stream()
                    .filter(stack -> ModdedEnchants.isLegendaryMod(stack, connection.registryAccess()))
                    .toList();
            ItemStack icarus = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
            icarus.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(SpecialModType.ICARUS.enchantmentKey(), 1));
            icarus.set(ModdedEnchants.SPECIAL_MOD.get(), SpecialModType.ICARUS);
            registration.addRecipes(RecipeTypes.ANVIL, List.of(
                    factory.createAnvilRecipe(new ItemStack(Items.TOTEM_OF_UNDYING), anyMod, List.of(phoenix),
                            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "phoenix_anvil")),
                    factory.createAnvilRecipe(new ItemStack(Items.ELYTRA), legendary, List.of(icarus),
                            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "icarus_anvil"))));
        }
    }

    /**
     * The capacity upgrade is one recipe matching any gear, which JEI can't list by itself, so it gets a plain
     * smithing recipe per piece of gear (other mods' included) to show and to look up by item.
     */
    private static List<RecipeHolder<SmithingRecipe>> capacityUpgrades() {
        Ingredient template = Ingredient.of(ModdedEnchants.MOD_POINT_UPGRADE_ITEM.get());
        Ingredient addition = Ingredient.of(ModdedEnchants.REDUCING_CATALYST_ITEM.get());
        List<RecipeHolder<SmithingRecipe>> recipes = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack gear = item.getDefaultInstance();
            if (!GearCapacityUpgradeRecipe.INSTANCE.isBaseIngredient(gear)) continue;
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID,
                    "jei/capacity_upgrade/" + itemId.getNamespace() + "/" + itemId.getPath());
            recipes.add(new RecipeHolder<>(id, new SmithingTransformRecipe(template, Ingredient.of(item), addition,
                    GearCapacityUpgradeRecipe.upgraded(gear))));
        }
        return recipes;
    }

    private static void info(IRecipeRegistration registration, ItemStack stack, String key) {
        registration.addItemStackInfo(stack, Component.translatable("jei.moddedenchants.info." + key));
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
            EnchantMod mod = stack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod == null) return null;
            SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());
            MobEssence essence = stack.get(ModdedEnchants.MOB_ESSENCE.get());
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
