package net.funky_nightshade.funkysenchants.item;

import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.MobEssence;
import net.funky_nightshade.funkysenchants.ModSettings;
import net.funky_nightshade.funkysenchants.ModSettingsManager;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ModPointSystem;
import net.funky_nightshade.funkysenchants.ModRarity;
import net.funky_nightshade.funkysenchants.SpecialModType;
import net.funky_nightshade.funkysenchants.gui.ModCard;
import net.funky_nightshade.funkysenchants.gui.ModMenu;
import net.funky_nightshade.funkysenchants.gui.EnchantmentLevelText;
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

    /**
     * A mod for another mod's enchantment counts as that mod's item, so JEI, tooltips and "@mod" searches name the mod
     * the enchantment comes from. Vanilla enchantments, this mod's own and special mods stay this mod's.
     */
    @Override
    public String getCreatorModId(ItemStack stack) {
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod != null && !stack.has(FunkysEnchants.SPECIAL_MOD.get()) && !stack.has(FunkysEnchants.MOB_ESSENCE.get())) {
            String namespace = mod.enchantment().location().getNamespace();
            if (!namespace.equals("minecraft") && !namespace.equals(FunkysEnchants.MODID)
                    && net.neoforged.fml.ModList.get().isLoaded(namespace)) {
                return namespace;
            }
        }
        return super.getCreatorModId(stack);
    }

    // Epic, legendary and curse mods shimmer like enchanted items (legendary in emerald and curses in red, see
    // ModGlints). Only rendering asks this, so the rarity table the client has already built (from the texture
    // lookup) is enough; no registries needed here.
    @Override
    public boolean isFoil(ItemStack stack) {
        ModRarity rarity = ModRarity.of(stack, null);
        return rarity == ModRarity.EPIC || rarity == ModRarity.LEGENDARY || rarity == ModRarity.CURSE
                || super.isFoil(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        MobEssence essence = stack.get(FunkysEnchants.MOB_ESSENCE.get());
        if (essence != null) {
            return Component.translatable("item.funkysenchants.mob_essence", Component.translatable(essence.translationKey()));
        }
        SpecialModType special = stack.get(FunkysEnchants.SPECIAL_MOD.get());
        if (special != null) return Component.translatable(special.translationKey());
        EnchantMod t = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (t == null) return super.getName(stack);
        return Component.translatable(Util.makeDescriptionId("enchantment", t.enchantment().location()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        EnchantMod t = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (t != null) {
            SpecialModType special = stack.get(FunkysEnchants.SPECIAL_MOD.get());
            if (special != null) {
                tooltip.add(Component.translatable("item.funkysenchants.special_mod.description." + special.id())
                        .withStyle(ChatFormatting.GRAY));
            }
            MobEssence essence = stack.get(FunkysEnchants.MOB_ESSENCE.get());
            if (MobEssence.isBlank(stack)) {
                tooltip.add(Component.translatable("item.funkysenchants.mob_essence.blank")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            if (essence != null) {
                tooltip.add(Component.literal("+ ").append(Component.translatable(essence.translationKey() + ".positive"))
                        .withStyle(ChatFormatting.GREEN));
                // Not every essence has a downside (Piglin has none)
                String negative = essence.translationKey() + ".negative";
                if (net.minecraft.locale.Language.getInstance().has(negative)) {
                    tooltip.add(Component.literal("- ").append(Component.translatable(negative))
                            .withStyle(ChatFormatting.RED));
                }
                if (essence.hasAbility()) {
                    tooltip.add(Component.translatable("item.funkysenchants.mob_essence.ability",
                                    Component.keybind("key.funkysenchants.ability"))
                            .withStyle(ChatFormatting.DARK_GRAY));
                }
            }
            if (t.level() > 1) {
                tooltip.add(Component.literal("Level:" + EnchantmentLevelText.suffix(t.level()))
                        .withStyle(ChatFormatting.GRAY));
            }
            tooltip.add(Component.translatable("gui.funkysenchants.card.drain", ModPointSystem.drain(stack))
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

    // Creative only: shift + right-click cycles the mod's level. Otherwise right-click opens the mod's info screen.
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        EnchantMod t = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (t == null) return InteractionResultHolder.pass(stack);
        SpecialModType special = stack.get(FunkysEnchants.SPECIAL_MOD.get());

        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            ModSettings base = ModSettingsManager.get(t.enchantment());
            // A Curse of Affiliation mod's card names the mob it's bound to; a Mob Essence's lists its traits. A special
            // mod borrowing a vanilla enchantment leaves out what that enchantment's levels add.
            List<String> description = special == null || special.hasCustomEnchantment()
                    ? base.description() : ModSettings.withoutPerLevel(base.description());
            ModSettings s = new ModSettings(base.enchantment(), base.maxLevel(), base.drain(), base.drainPerLevel(),
                    base.incompatible(),
                    net.funky_nightshade.funkysenchants.MobEssence.describe(stack,
                            net.funky_nightshade.funkysenchants.CurseOfAffiliationEffect.describe(stack, description)),
                    base.overlays(),
                    // A special mod borrowing a vanilla enchantment isn't that enchantment, so it keeps its own text
                    base.bookDescription() && (special == null || special.hasCustomEnchantment()));

            int max = ModCard.maxLevel(t, special, s, level.registryAccess());

            // Every mod with more than one level, special mods included
            if (max > 1 && player.isShiftKeyDown() && player.isCreative()) {
                stack.set(FunkysEnchants.ENCHANT_MOD.get(), t.withLevel(t.level() % max + 1));
            } else {
                Component title = ModCard.title(stack, t, special, level.registryAccess());

                net.funky_nightshade.funkysenchants.gui.CardArt art =
                        net.funky_nightshade.funkysenchants.gui.CardArt.of(ModRarity.of(stack, level.registryAccess()));
                sp.openMenu(
                        new SimpleMenuProvider((id, inv, p) ->
                                new ModMenu(id, inv, s, t.level(), max, ModPointSystem.drain(stack), List.of(), "", art),
                                title),
                        buf -> {
                            ModSettings.STREAM_CODEC.encode(buf, s);
                            buf.writeVarInt(t.level());
                            buf.writeVarInt(max);
                            buf.writeVarInt(ModPointSystem.drain(stack));
                            buf.writeVarInt(0);
                            buf.writeUtf("");
                            buf.writeVarInt(art.ordinal());
                        });
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}