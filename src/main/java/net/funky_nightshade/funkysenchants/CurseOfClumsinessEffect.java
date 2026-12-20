package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;

public final class CurseOfClumsinessEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_clumsiness")
    );
    // Right-clicks that change the block, as opposed to clicks that do nothing or open a chest or door
    private static final List<ItemAbility> BLOCK_ACTIONS = List.of(
            ItemAbilities.AXE_STRIP,
            ItemAbilities.AXE_SCRAPE,
            ItemAbilities.AXE_WAX_OFF,
            ItemAbilities.SHOVEL_FLATTEN,
            ItemAbilities.SHOVEL_DOUSE,
            ItemAbilities.HOE_TILL
    );

    CurseOfClumsinessEffect() {}

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide && tryDrop(player, InteractionHand.MAIN_HAND)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (tryDrop(event.getPlayer(), InteractionHand.MAIN_HAND)) {
            event.setCanceled(true);
        }
    }

    // Bows, crossbows, tridents and fishing rods
    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player.level().isClientSide) return;
        if (stack.getUseDuration(player) <= 0 && !(stack.getItem() instanceof FishingRodItem)) return;

        if (tryDrop(player, event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // Stripping logs, making paths and tilling farmland
    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || !changesBlock(event)) return;

        if (tryDrop(player, event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // Shields only: the hit is still blocked, then the shield falls. Lowest priority so another mod's
    // listener has already decided whether this counts as a block.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onShieldBlock(LivingShieldBlockEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide
                || !event.getBlocked() || !player.isUsingItem()) return;

        InteractionHand hand = player.getUsedItemHand();
        if (isShield(player.getItemInHand(hand))) dropOnChance(player, hand);
    }

    private static boolean changesBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        BlockState state = event.getLevel().getBlockState(event.getPos());
        UseOnContext context = new UseOnContext(event.getEntity(), event.getHand(), event.getHitVec());
        for (ItemAbility ability : BLOCK_ACTIONS) {
            if (stack.canPerformAction(ability) && state.getToolModifiedState(context, ability, true) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean tryDrop(Player player, InteractionHand hand) {
        // Shields have their own trigger, so raising one or swinging it does nothing
        if (isShield(player.getItemInHand(hand))) return false;
        return dropOnChance(player, hand);
    }

    /** Any shield, other mods' included: anything that blocks as one. */
    private static boolean isShield(ItemStack stack) {
        return stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK);
    }

    private static boolean dropOnChance(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!ModdedGear.modKeys(stack).contains(CURSE_KEY)) return false;
        if (player.getRandom().nextFloat() >= FunkysConfig.TUNING_CURSE_OF_CLUMSINESS_DROP_CHANCE.get()) return false;

        player.setItemInHand(hand, ItemStack.EMPTY);
        ItemEntity dropped = player.drop(stack, false, true);
        // A wolf with Loyal Retriever fetches it back, though it ignores items its owner threw on purpose
        LoyalRetrieverEffect.markRetrievable(dropped);
        // And if it also carries Curse of Deconstruction, it blows up when it lands
        CurseOfDeconstructionEffect.arm(dropped);
        return true;
    }
}
