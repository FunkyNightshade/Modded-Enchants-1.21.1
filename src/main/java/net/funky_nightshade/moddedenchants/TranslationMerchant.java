package net.funky_nightshade.moddedenchants;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.Optional;

public final class TranslationMerchant implements Merchant {
    private final LivingEntity trader;
    private final MerchantOffers offers;
    private Player tradingPlayer;

    public TranslationMerchant(LivingEntity trader) {
        this.trader = trader;
        this.offers = trader instanceof net.minecraft.world.entity.monster.piglin.Piglin
                ? piglinOffers() : witchOffers();
    }

    @Override
    public void setTradingPlayer(Player player) {
        tradingPlayer = player;
    }

    @Override
    public Player getTradingPlayer() {
        return tradingPlayer;
    }

    @Override
    public MerchantOffers getOffers() {
        return offers;
    }

    @Override
    public void overrideOffers(MerchantOffers offers) {}

    @Override
    public void notifyTrade(MerchantOffer offer) {}

    @Override
    public void notifyTradeUpdated(ItemStack stack) {}

    @Override
    public int getVillagerXp() {
        return 0;
    }

    @Override
    public void overrideXp(int xp) {}

    @Override
    public boolean showProgressBar() {
        return false;
    }

    @Override
    public SoundEvent getNotifyTradeSound() {
        return trader instanceof net.minecraft.world.entity.monster.piglin.Piglin
                ? SoundEvents.PIGLIN_ADMIRING_ITEM : SoundEvents.WITCH_CELEBRATE;
    }

    @Override
    public boolean isClientSide() {
        return trader.level().isClientSide;
    }

    private static MerchantOffers piglinOffers() {
        MerchantOffers offers = new MerchantOffers();
        add(offers, Items.GOLD_INGOT, 2, new ItemStack(Items.GRAVEL, 8));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.LEATHER, 2));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.NETHER_BRICK, 2));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.QUARTZ, 5));
        add(offers, Items.GOLD_INGOT, 2, new ItemStack(Items.GLOWSTONE_DUST, 5));
        add(offers, Items.GOLD_INGOT, 2, new ItemStack(Items.CRYING_OBSIDIAN, 1));
        add(offers, Items.GOLD_INGOT, 2, new ItemStack(Items.OBSIDIAN, 1));
        add(offers, Items.GOLD_INGOT, 3, new ItemStack(Items.ENDER_PEARL, 2));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.STRING, 3));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.FIRE_CHARGE, 1));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.SOUL_SAND, 2));
        add(offers, Items.GOLD_INGOT, 1, new ItemStack(Items.BLACKSTONE, 8));
        add(offers, Items.GOLD_INGOT, 2, new ItemStack(Items.MAGMA_CREAM, 2));
        add(offers, Items.GOLD_INGOT, 2, new ItemStack(Items.SPECTRAL_ARROW, 6));
        add(offers, Items.GOLD_INGOT, 8, enchantMod("looting"));
        add(offers, Items.GOLD_INGOT, 2, potion(Items.POTION, Potions.FIRE_RESISTANCE));
        add(offers, Items.GOLD_INGOT, 2, potion(Items.SPLASH_POTION, Potions.FIRE_RESISTANCE));
        add(offers, Items.GOLD_INGOT, 1, potion(Potions.WATER));
        return offers;
    }

    private static MerchantOffers witchOffers() {
        MerchantOffers offers = new MerchantOffers();
        add(offers, Items.EMERALD, 1, new ItemStack(Items.NETHER_WART, 3));
        add(offers, Items.EMERALD, 1, new ItemStack(Items.REDSTONE, 4));
        add(offers, Items.EMERALD, 1, new ItemStack(Items.GLOWSTONE_DUST, 3));
        add(offers, Items.EMERALD, 1, new ItemStack(Items.GUNPOWDER, 3));
        add(offers, Items.EMERALD, 2, new ItemStack(Items.BLAZE_POWDER, 2));
        add(offers, Items.EMERALD, 2, new ItemStack(Items.GHAST_TEAR, 1));
        add(offers, Items.EMERALD, 2, new ItemStack(Items.MAGMA_CREAM, 2));
        add(offers, Items.EMERALD, 2, new ItemStack(Items.SPIDER_EYE, 2));
        add(offers, Items.EMERALD, 2, new ItemStack(Items.PHANTOM_MEMBRANE, 1));
        add(offers, Items.SPIDER_EYE, 2, new ItemStack(Items.FERMENTED_SPIDER_EYE, 1));
        add(offers, Items.SUGAR, 3, new ItemStack(Items.REDSTONE, 2));
        add(offers, Items.MAGMA_CREAM, 2, new ItemStack(Items.GLOWSTONE_DUST, 2));
        add(offers, Items.NETHER_WART, 2, potion(Potions.FIRE_RESISTANCE));
        add(offers, Items.SUGAR, 2, potion(Potions.SWIFTNESS));
        add(offers, Items.SPIDER_EYE, 2, potion(Potions.POISON));
        add(offers, Items.GHAST_TEAR, 2, potion(Potions.REGENERATION));
        add(offers, Items.RABBIT_FOOT, 2, potion(Potions.LEAPING));
        add(offers, Items.PUFFERFISH, 2, potion(Potions.WATER_BREATHING));
        add(offers, Items.GOLDEN_CARROT, 2, potion(Potions.NIGHT_VISION));
        add(offers, Items.POTION, 1, new ItemStack(Items.EMERALD, 2));
        add(offers, Items.SPLASH_POTION, 1, new ItemStack(Items.EMERALD, 2));
        add(offers, Items.LINGERING_POTION, 1, new ItemStack(Items.EMERALD, 2));
        return offers;
    }

    private static ItemStack potion(net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion) {
        return potion(Items.POTION, potion);
    }

    private static ItemStack potion(
            Item container, net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion
    ) {
        ItemStack stack = new ItemStack(container);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        return stack;
    }

    private static void add(MerchantOffers offers, Item currency, int price, ItemStack result) {
        offers.add(new MerchantOffer(
                new ItemCost(currency, price),
                Optional.empty(),
                result,
                0,
                9999,
                0,
                0.0F));
    }

    private static ItemStack enchantMod(String enchantment) {
        ItemStack stack = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
        stack.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(
                net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.ENCHANTMENT,
                        net.minecraft.resources.ResourceLocation.withDefaultNamespace(enchantment)),
                1));
        return stack;
    }
}
