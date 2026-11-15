package net.funky_nightshade.moddedenchants.item;

import net.funky_nightshade.moddedenchants.EnchantMod;
import net.funky_nightshade.moddedenchants.MobEssence;
import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.ModPointSystem;
import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.gui.ModMenu;
import net.funky_nightshade.moddedenchants.gui.EnchantmentLevelText;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;

import java.util.List;

public class EnchantModItem extends Item {
    public EnchantModItem(Properties props) {
        super(props);
    }

    @Override
    public Component getName(ItemStack stack) {
        MobEssence essence = stack.get(ModdedEnchants.MOB_ESSENCE.get());
        if (essence != null) {
            return Component.translatable("item.moddedenchants.mob_essence", Component.translatable(essence.translationKey()));
        }
        SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());
        if (special != null) return Component.translatable(special.translationKey());
        EnchantMod t = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (t == null) return super.getName(stack);
        return Component.translatable(Util.makeDescriptionId("enchantment", t.enchantment().location()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        EnchantMod t = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (t != null) {
            SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());
            if (special != null) {
                tooltip.add(Component.translatable("item.moddedenchants.special_mod.description." + special.id())
                        .withStyle(ChatFormatting.GRAY));
            }
            MobEssence essence = stack.get(ModdedEnchants.MOB_ESSENCE.get());
            if (MobEssence.isBlank(stack)) {
                tooltip.add(Component.translatable("item.moddedenchants.mob_essence.blank")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            if (essence != null) {
                tooltip.add(Component.literal("+ ").append(Component.translatable(essence.translationKey() + ".positive"))
                        .withStyle(ChatFormatting.GREEN));
                tooltip.add(Component.literal("- ").append(Component.translatable(essence.translationKey() + ".negative"))
                        .withStyle(ChatFormatting.RED));
                if (essence.hasAbility()) {
                    tooltip.add(Component.translatable("item.moddedenchants.mob_essence.ability",
                                    Component.keybind("key.moddedenchants.ability"))
                            .withStyle(ChatFormatting.DARK_GRAY));
                }
            }
            if (t.level() > 1) {
                tooltip.add(Component.literal("Level:" + EnchantmentLevelText.suffix(t.level()))
                        .withStyle(ChatFormatting.GRAY));
            }
            tooltip.add(Component.translatable("gui.moddedenchants.card.drain", ModPointSystem.drain(stack))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false; // blocks the enchanting table
    }

    @Override
    public int getEnchantmentValue() {
        return 0; // enchantability of 0, so the table gives it nothing
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false; // blocks applying enchanted books in an anvil
    }

    // Example of editing a value: right-click to raise the level
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        EnchantMod t = stack.get(ModdedEnchants.ENCHANT_MOD.get());
        if (t == null) return InteractionResultHolder.pass(stack);
        SpecialModType special = stack.get(ModdedEnchants.SPECIAL_MOD.get());

        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            ModSettings s = ModSettingsManager.get(t.enchantment());

            var holder = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(t.enchantment());
            int enchantMax = holder.map(h -> h.value().getMaxLevel()).orElse(1);
            int max = special == null ? (s.maxLevel() > 0 ? s.maxLevel() : enchantMax) : special.maxLevel();

            if ((special == null || special == SpecialModType.SPECTRAL_STRIDE)
                    && player.isShiftKeyDown()) {
                stack.set(ModdedEnchants.ENCHANT_MOD.get(), t.withLevel(t.level() % max + 1));
            } else {
                Component title = special != null ? Component.translatable(special.translationKey()) : holder
                        .map(h -> t.level() == 1
                                ? Component.translatable(Util.makeDescriptionId(
                                "enchantment", t.enchantment().location()))
                                : Enchantment.getFullname(h, t.level()))
                        .orElse(Component.literal(t.enchantment().location().toString()));

                sp.openMenu(
                        new SimpleMenuProvider((id, inv, p) ->
                                new ModMenu(id, inv, s, t.level(), max, ModPointSystem.drain(stack), List.of()), title),
                        buf -> {
                            ModSettings.STREAM_CODEC.encode(buf, s);
                            buf.writeVarInt(t.level());
                            buf.writeVarInt(max);
                            buf.writeVarInt(ModPointSystem.drain(stack));
                            buf.writeVarInt(0);
                            buf.writeUtf("");
                        });
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}