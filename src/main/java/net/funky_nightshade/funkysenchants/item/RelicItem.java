package net.funky_nightshade.funkysenchants.item;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.RelicPuzzle;
import net.funky_nightshade.funkysenchants.gui.RelicMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Right-click to open its beam puzzle: a new one each time, on a grid of this size with this many beams (the common relic
 * is 3x3 with one, the epic 4x4 with two, the legendary 5x5 with three). The open puzzle is kept on the relic while it's being solved.
 */
public class RelicItem extends Item {
    private final int size;
    private final int beams;

    public RelicItem(Properties properties, int size, int beams) {
        super(properties);
        this.size = size;
        this.beams = beams;
    }

    /**
     * The name, in the colour of the matching rarity's card (see CardLayout): diamond for common, amethyst for epic,
     * emerald for legendary, except common, which is gold. The puzzle's title takes it too.
     */
    @Override
    public net.minecraft.network.chat.Component getName(ItemStack stack) {
        int color = size <= 3 ? 0xFFAA00 : size == 4 ? 0xDA8CFF : 0x41F384;
        return super.getName(stack).copy().withStyle(style -> style.withColor(color));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // Relics switched off: it stays shut
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.RELICS_ENABLED.get()) {
            if (!level.isClientSide) player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("item.funkysenchants.relic.disabled"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            // A fresh puzzle every time it's opened
            RelicPuzzle opened = RelicPuzzle.generate(level.getRandom(), size, beams);
            stack.set(FunkysEnchants.RELIC_PUZZLE.get(), opened);
            // Opening it: an ender chest's lid and a vault waking, low
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    net.minecraft.sounds.SoundEvents.ENDER_CHEST_OPEN, net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.0F);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    net.minecraft.sounds.SoundEvents.VAULT_ACTIVATE, net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 0.5F);
            serverPlayer.openMenu(new SimpleMenuProvider(
                            (id, inventory, p) -> new RelicMenu(id, inventory, opened, hand), stack.getHoverName()),
                    buf -> {
                        buf.writeEnum(hand);
                        RelicPuzzle.STREAM_CODEC.encode(buf, opened);
                    });
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
