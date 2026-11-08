package net.funky_nightshade.moddedenchants.item;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.SmithingTemplateItem;

import java.util.List;

public class ModPointUpgradeItem extends SmithingTemplateItem {
    public ModPointUpgradeItem() {
        super(
                Component.translatable("item.moddedenchants.mod_point_upgrade.applies_to"),
                Component.translatable("item.moddedenchants.mod_point_upgrade.ingredients"),
                Component.translatable("item.moddedenchants.mod_point_upgrade.template_title"),
                Component.translatable("item.moddedenchants.mod_point_upgrade.base_slot"),
                Component.translatable("item.moddedenchants.mod_point_upgrade.addition_slot"),
                // Vanilla has no empty-slot icons for bows, crossbows, tridents, maces, fishing rods or elytra,
                // so those are this mod's own silhouettes in the same style
                List.of(
                        ResourceLocation.withDefaultNamespace("item/empty_slot_sword"),
                        ResourceLocation.withDefaultNamespace("item/empty_slot_axe"),
                        ResourceLocation.withDefaultNamespace("item/empty_slot_pickaxe"),
                        ResourceLocation.withDefaultNamespace("item/empty_slot_shovel"),
                        ResourceLocation.withDefaultNamespace("item/empty_slot_hoe"),
                        ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "item/empty_slot_bow"),
                        ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "item/empty_slot_crossbow"),
                        ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "item/empty_slot_trident"),
                        ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "item/empty_slot_mace"),
                        ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "item/empty_slot_fishing_rod"),
                        ResourceLocation.withDefaultNamespace("item/empty_armor_slot_shield"),
                        ResourceLocation.withDefaultNamespace("item/empty_armor_slot_helmet"),
                        ResourceLocation.withDefaultNamespace("item/empty_armor_slot_chestplate"),
                        ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "item/empty_slot_elytra"),
                        ResourceLocation.withDefaultNamespace("item/empty_armor_slot_leggings"),
                        ResourceLocation.withDefaultNamespace("item/empty_armor_slot_boots")),
                List.of(ResourceLocation.withDefaultNamespace("item/empty_slot_amethyst_shard")));
    }
}
