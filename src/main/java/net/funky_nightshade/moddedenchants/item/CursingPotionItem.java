package net.funky_nightshade.moddedenchants.item;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.funky_nightshade.moddedenchants.gui.ModdingBenchMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.ArrayList;
import java.util.List;

/** Binds a random curse into a random piece of gear in the drinker's inventory. */
public class CursingPotionItem extends Item {
    private static final int DRINK_TICKS = 32;

    public CursingPotionItem(Properties properties) {
        super(properties);
    }

    /** The curses this gear supports and doesn't already have. */
    private static List<Holder<Enchantment>> availableCurses(ItemStack gear, Level level) {
        var lookup = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var existing = ModdedGear.modKeys(gear);
        List<Holder<Enchantment>> curses = new ArrayList<>();
        for (ResourceKey<Enchantment> key : ModdedGear.CURSES) {
            if (existing.contains(key)) continue;
            lookup.get(key).filter(holder -> holder.value().isSupportedItem(gear)).ifPresent(curses::add);
        }
        return curses;
    }

    private static List<ItemStack> targets(Player player) {
        Inventory inventory = player.getInventory();
        List<ItemStack> targets = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            boolean eligible = ModdedGear.isCursable(stack)
                    || stack.getItem() instanceof ShieldItem || stack.getItem() instanceof ElytraItem;
            if (eligible && ModdedGear.hasSlotForCurse(stack)
                    && !availableCurses(stack, player.level()).isEmpty()) {
                targets.add(stack);
            }
        }
        return targets;
    }

    /**
     * Uses an empty slot if there is one, bound or not. Otherwise replaces an unbound mod and hands it back.
     * Filled bound slots are never touched.
     */
    private static Holder<Enchantment> bindRandomCurse(ItemStack gear, Player player) {
        RandomSource random = player.getRandom();
        Holder<Enchantment> curse = Util.getRandom(availableCurses(gear, player.level()), random);

        List<ItemStack> before = ModdedGear.installedMods(gear);
        List<Integer> emptySlots = new ArrayList<>();
        List<Integer> unboundSlots = new ArrayList<>();
        for (int slot = 0; slot < before.size(); slot++) {
            if (before.get(slot).isEmpty()) emptySlots.add(slot);
            else if (!ModdedGear.isSlotBound(gear, slot)) unboundSlots.add(slot);
        }
        int slot = Util.getRandom(emptySlots.isEmpty() ? unboundSlots : emptySlots, random);

        List<ItemStack> after = new ArrayList<>(before);
        after.set(slot, ModdedGear.curseMod(curse.unwrapKey().orElseThrow()));
        ModdingBenchMenu.applyMods(gear, before, after,
                player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT));
        ModdedGear.setSlotBound(gear, slot, true);

        ItemStack replaced = before.get(slot);
        if (!replaced.isEmpty()) player.getInventory().placeItemBackInInventory(replaced); // drops it if full
        return curse;
    }

    /** Curses a random piece of the player's gear, if any can take a curse. Server side only. */
    public static void applyTo(Player player) {
        List<ItemStack> targets = targets(player);
        if (targets.isEmpty()) return;
        ItemStack gear = Util.getRandom(targets, player.getRandom());
        Holder<Enchantment> curse = bindRandomCurse(gear, player);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.5F, 1.0F);
        player.displayClientMessage(Component.translatable("item.moddedenchants.cursing_potion.applied",
                gear.getHoverName(), Enchantment.getFullname(curse, 1)), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack potion, Level level, LivingEntity entity) {
        if (!(entity instanceof Player player)) return potion;
        if (!level.isClientSide) applyTo(player);
        if (player instanceof ServerPlayer serverPlayer) {
            CriteriaTriggers.CONSUME_ITEM.trigger(serverPlayer, potion);
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        entity.gameEvent(GameEvent.DRINK);
        potion.consume(1, player);
        // Like a vanilla potion, creative players keep the potion and get no bottle
        return potion.isEmpty() ? new ItemStack(Items.GLASS_BOTTLE) : potion;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return DRINK_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.moddedenchants.cursing_potion.description")
                .withStyle(ChatFormatting.GRAY));
    }
}
