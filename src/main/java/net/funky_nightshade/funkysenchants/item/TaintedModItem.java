package net.funky_nightshade.funkysenchants.item;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ModPointSystem;
import net.funky_nightshade.funkysenchants.ModSettings;
import net.funky_nightshade.funkysenchants.ModSettingsManager;
import net.funky_nightshade.funkysenchants.TaintedMod;
import net.funky_nightshade.funkysenchants.gui.ModMenu;
import net.funky_nightshade.funkysenchants.gui.EnchantmentLevelText;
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
        // A revealed mod goes by its rolled name; an unrevealed one (or one from before names) is just "Tainted Mod"
        TaintedMod taintedMod = stack.get(FunkysEnchants.TAINTED_MOD.get());
        return taintedMod != null ? taintedMod.title() : Component.translatable("item.funkysenchants.tainted_mod");
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        TaintedMod taintedMod = stack.get(FunkysEnchants.TAINTED_MOD.get());
        if (taintedMod == null) {
            tooltip.add(Component.translatable("item.funkysenchants.tainted_mod.generate").withStyle(ChatFormatting.GRAY));
            return;
        }
        // Named after its roll, so what it is goes under the name
        if (taintedMod.name().isPresent()) {
            tooltip.add(Component.translatable("item.funkysenchants.tainted_mod").withStyle(ChatFormatting.DARK_PURPLE));
        }
        String target = taintedMod.targetTag().getPath();
        target = target.substring(target.lastIndexOf('/') + 1);
        tooltip.add(Component.translatable("item.funkysenchants.tainted_mod.applies_to",
                        Component.translatable("item.funkysenchants.tainted_mod.target." + target))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("gui.funkysenchants.card.drain", ModPointSystem.drain(stack))
                .withStyle(ChatFormatting.GRAY));
        taintedMod.positiveTraits().forEach(trait -> tooltip.add(traitLine(trait, false)));
        tooltip.add(Component.translatable("item.funkysenchants.tainted_mod.negative_effects")
                .withStyle(ChatFormatting.DARK_RED));
        taintedMod.negativeTraits().forEach(trait -> tooltip.add(traitLine(trait, true)));
    }

    public static Component traitLine(TaintedMod.Trait trait, boolean negative) {
        Component enchantment = Component.translatable(Util.makeDescriptionId("enchantment", trait.enchantment().location()));
        return Component.literal((negative ? "- " : "+ "))
                .append(enchantment)
                .append(EnchantmentLevelText.suffix(trait.level()))
                .withStyle(negative ? ChatFormatting.RED : ChatFormatting.LIGHT_PURPLE);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        TaintedMod taintedMod = stack.get(FunkysEnchants.TAINTED_MOD.get());
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (taintedMod == null) {
                var generated = FunkysEnchants.generateTaintedMod(level.registryAccess());
                if (generated.isEmpty()) {
                    serverPlayer.displayClientMessage(Component.translatable("item.funkysenchants.tainted_mod.no_config"), true);
                    return InteractionResultHolder.fail(stack);
                }
                taintedMod = generated.get();
                stack.set(FunkysEnchants.TAINTED_MOD.get(), taintedMod);
                // Revealed for the first time: its card plays its reveal animation
                openCard(serverPlayer, taintedMod, ModPointSystem.drain(stack), true);
            } else {
                openCard(serverPlayer, taintedMod, ModPointSystem.drain(stack), false);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Opens the tainted mod's card, playing its reveal animation the first time. */
    private static void openCard(ServerPlayer serverPlayer, TaintedMod card, int drain, boolean reveal) {
        var firstTrait = card.positiveTraits().getFirst();
        ModSettings settings = ModSettingsManager.get(firstTrait.enchantment());
        String targetKey = net.funky_nightshade.funkysenchants.gui.ModCard.taintedTargetKey(card);
        List<ModMenu.CardLine> lines = net.funky_nightshade.funkysenchants.gui.ModCard.taintedLines(card);
        serverPlayer.openMenu(new SimpleMenuProvider((id, inventory, p) ->
                        new ModMenu(id, inventory, settings, 0, 0, drain, lines, targetKey,
                                net.funky_nightshade.funkysenchants.gui.CardArt.TAINTED, reveal),
                        card.title()),
                buf -> {
                    ModSettings.STREAM_CODEC.encode(buf, settings);
                    buf.writeVarInt(0);
                    buf.writeVarInt(0);
                    buf.writeVarInt(drain);
                    buf.writeVarInt(lines.size());
                    for (ModMenu.CardLine line : lines) {
                        buf.writeUtf(line.translationKey());
                        buf.writeVarInt(line.level());
                        buf.writeBoolean(line.positive());
                    }
                    buf.writeUtf(targetKey);
                    buf.writeVarInt(net.funky_nightshade.funkysenchants.gui.CardArt.TAINTED.ordinal());
                    buf.writeBoolean(reveal);
                });
    }
}
