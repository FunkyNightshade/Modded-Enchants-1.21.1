package net.funky_nightshade.funkysenchants.item;

import net.funky_nightshade.funkysenchants.CurseOfAffiliationEffect;
import net.funky_nightshade.funkysenchants.ModAdvancements;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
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
import net.minecraft.world.entity.animal.Wolf;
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
        for (ResourceKey<Enchantment> key : ModdedGear.activeCurses()) {
            if (!net.funky_nightshade.funkysenchants.FunkysConfig.isModEnabled(key)) continue;
            // Curse of Affiliation can go on more than once, each time against something new
            if (existing.contains(key) && !(CurseOfAffiliationEffect.isCurse(key) && CurseOfAffiliationEffect.hasRoomFor(gear))) continue;
            lookup.get(key).filter(holder -> ModdedGear.supports(holder, gear)).ifPresent(curses::add);
        }
        return curses;
    }

    public static List<ItemStack> targets(Player player) {
        Inventory inventory = player.getInventory();
        List<ItemStack> targets = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            // Shields and elytra, other mods' included: anything that blocks as a shield or glides as elytra
            boolean eligible = ModdedGear.isCursable(stack)
                    || stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)
                    || stack.getItem() instanceof ElytraItem || stack.canElytraFly(player);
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
        return bindRandomCurse(gear, player, replaced -> player.getInventory().placeItemBackInInventory(
                net.funky_nightshade.funkysenchants.ModBooks.asBook(replaced, player.level().registryAccess())));
    }

    /** @param giveBack gets the unbound mod the curse replaced, if it replaced one */
    private static Holder<Enchantment> bindRandomCurse(ItemStack gear, LivingEntity holder,
                                                       java.util.function.Consumer<ItemStack> giveBack) {
        RandomSource random = holder.getRandom();
        Level level = holder.level();
        Holder<Enchantment> curse = Util.getRandom(availableCurses(gear, level), random);

        List<ItemStack> before = ModdedGear.installedMods(gear);
        List<Integer> emptySlots = new ArrayList<>();
        List<Integer> unboundSlots = new ArrayList<>();
        for (int slot = 0; slot < before.size(); slot++) {
            if (before.get(slot).isEmpty()) emptySlots.add(slot);
            else if (!ModdedGear.isSlotBound(gear, slot)) unboundSlots.add(slot);
        }
        int slot = Util.getRandom(emptySlots.isEmpty() ? unboundSlots : emptySlots, random);

        List<ItemStack> after = new ArrayList<>(before);
        ResourceKey<Enchantment> curseKey = curse.unwrapKey().orElseThrow();
        after.set(slot, CurseOfAffiliationEffect.isCurse(curseKey)
                ? CurseOfAffiliationEffect.curseModFor(gear, random) : ModdedGear.curseMod(curseKey));
        ModdingBenchMenu.applyMods(gear, before, after,
                level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT));
        ModdedGear.setSlotBound(gear, slot, true);

        ItemStack replaced = before.get(slot);
        if (!replaced.isEmpty()) giveBack.accept(replaced); // a player's inventory drops it if full
        return curse;
    }

    /**
     * Curses a wolf's or horse's armor, if it wears any that can take a curse. Server side only. A mod the curse pushes out
     * drops at the pet's feet, and its owner is told, the same as a player drinking the potion.
     */
    public static void applyTo(net.minecraft.world.entity.Mob wolf) {
        ItemStack armor = wolf.getBodyArmorItem();
        if (armor.isEmpty() || !ModdedGear.hasSlotForCurse(armor) || availableCurses(armor, wolf.level()).isEmpty()) return;
        Holder<Enchantment> curse = bindRandomCurse(armor, wolf, wolf::spawnAtLocation);
        wolf.level().playSound(null, wolf.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.NEUTRAL, 0.5F, 1.0F);
        if (net.funky_nightshade.funkysenchants.ArmoredPets.owner(wolf) instanceof Player owner) {
            owner.displayClientMessage(Component.translatable("item.funkysenchants.cursing_potion.applied_wolf",
                    wolf.getDisplayName(), Enchantment.getFullname(curse, 1)), true);
        }
    }

    /** Curses a random piece of the player's gear, if any can take a curse. Server side only. */
    public static void applyTo(Player player) {
        // Witch essence: shrugs off its own kind's brew
        if (net.funky_nightshade.funkysenchants.MobEssence.is(player,
                net.funky_nightshade.funkysenchants.MobEssence.WITCH)) return;
        List<ItemStack> targets = targets(player);
        if (targets.isEmpty()) return;
        ItemStack gear = Util.getRandom(targets, player.getRandom());
        Holder<Enchantment> curse = bindRandomCurse(gear, player);
        ModAdvancements.award(player, ModAdvancements.BOUND_CURSES);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.5F, 1.0F);
        player.displayClientMessage(Component.translatable("item.funkysenchants.cursing_potion.applied",
                gear.getHoverName(), Enchantment.getFullname(curse, 1)), true);
    }

    /** A Potion of Cursing (either kind) while they're switched off: it can't be drunk or thrown. */
    public static InteractionResultHolder<ItemStack> switchedOff(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide) player.displayClientMessage(
                Component.translatable("item.funkysenchants.cursing_potion.disabled"), true);
        return InteractionResultHolder.fail(player.getItemInHand(hand));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.CURSING_ITEMS_ENABLED.get()) return switchedOff(level, player, hand);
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
        tooltip.add(Component.translatable("item.funkysenchants.cursing_potion.description")
                .withStyle(ChatFormatting.GRAY));
    }
}
