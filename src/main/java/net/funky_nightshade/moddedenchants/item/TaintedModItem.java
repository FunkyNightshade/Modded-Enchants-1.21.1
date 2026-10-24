package net.funky_nightshade.moddedenchants.item;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.ModPointSystem;
import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModSettingsManager;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.gui.ModMenu;
import net.funky_nightshade.moddedenchants.gui.EnchantmentLevelText;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.level.Level;

import java.util.List;

public class TaintedModItem extends Item {
    public TaintedModItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public int getEnchantmentValue() {
        return 0;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.moddedenchants.tainted_mod");
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        TaintedMod taintedMod = stack.get(ModdedEnchants.TAINTED_MOD.get());
        if (taintedMod == null) {
            tooltip.add(Component.translatable("item.moddedenchants.tainted_mod.generate").withStyle(ChatFormatting.GRAY));
            return;
        }
        String target = taintedMod.targetTag().getPath();
        target = target.substring(target.lastIndexOf('/') + 1);
        tooltip.add(Component.translatable("item.moddedenchants.tainted_mod.target." + target)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("gui.moddedenchants.card.drain", ModPointSystem.drain(stack))
                .withStyle(ChatFormatting.GRAY));
        taintedMod.positiveTraits().forEach(trait -> tooltip.add(traitLine(trait, false)));
        tooltip.add(Component.translatable("item.moddedenchants.tainted_mod.negative_effects")
                .withStyle(ChatFormatting.DARK_RED));
        taintedMod.negativeTraits().forEach(trait -> tooltip.add(traitLine(trait, true)));
    }

    private static Component traitLine(TaintedMod.Trait trait, boolean negative) {
        Component enchantment = Component.translatable(Util.makeDescriptionId("enchantment", trait.enchantment().location()));
        return Component.literal((negative ? "- " : "+ "))
                .append(enchantment)
                .append(EnchantmentLevelText.suffix(trait.level()))
                .withStyle(negative ? ChatFormatting.RED : ChatFormatting.GREEN);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        TaintedMod taintedMod = stack.get(ModdedEnchants.TAINTED_MOD.get());
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (taintedMod == null) {
                var generated = ModdedEnchants.generateTaintedMod(level.registryAccess());
                if (generated.isEmpty()) {
                    serverPlayer.displayClientMessage(Component.translatable("item.moddedenchants.tainted_mod.no_config"), true);
                    return InteractionResultHolder.fail(stack);
                }
                taintedMod = generated.get();
                stack.set(ModdedEnchants.TAINTED_MOD.get(), taintedMod);
            }
            TaintedMod card = taintedMod;
            var firstTrait = card.positiveTraits().getFirst();
            ModSettings settings = ModSettingsManager.get(firstTrait.enchantment());
            String targetPath = card.targetTag().getPath();
            String targetKey = "item.moddedenchants.tainted_mod.target."
                    + targetPath.substring(targetPath.lastIndexOf('/') + 1);
            List<ModMenu.CardLine> lines = new java.util.ArrayList<>();
            card.positiveTraits().forEach(trait -> lines.add(new ModMenu.CardLine(
                    Util.makeDescriptionId("enchantment", trait.enchantment().location()), trait.level(), true)));
            card.negativeTraits().forEach(trait -> lines.add(new ModMenu.CardLine(
                    Util.makeDescriptionId("enchantment", trait.enchantment().location()), trait.level(), false)));
            serverPlayer.openMenu(new SimpleMenuProvider((id, inventory, p) ->
                            new ModMenu(id, inventory, settings, 0, 0, ModPointSystem.drain(stack), lines, targetKey),
                            Component.translatable("item.moddedenchants.tainted_mod")),
                    buf -> {
                        ModSettings.STREAM_CODEC.encode(buf, settings);
                        buf.writeVarInt(0);
                        buf.writeVarInt(0);
                        buf.writeVarInt(ModPointSystem.drain(stack));
                        buf.writeVarInt(lines.size());
                        for (ModMenu.CardLine line : lines) {
                            buf.writeUtf(line.translationKey());
                            buf.writeVarInt(line.level());
                            buf.writeBoolean(line.positive());
                        }
                        buf.writeUtf(targetKey);
                    });
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
