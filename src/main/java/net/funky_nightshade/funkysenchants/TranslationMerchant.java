package net.funky_nightshade.funkysenchants;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Trades offered by piglins and witches to a player wearing Translation. Each mob rolls
 * {@link #TRADE_COUNT} distinct trades once, weighted by rarity, and keeps them for life. Every
 * trade has a finite stock shared by all players that never restocks.
 */
public final class TranslationMerchant implements Merchant {
    private static final int TRADE_COUNT = 5;
    private static final String OFFERS_TAG = "FunkysEnchantsTranslationOffers";

    // Shared by every open trading screen on the same mob, so two players can't both buy the last one
    private static final Map<LivingEntity, MerchantOffers> LIVE_OFFERS = new WeakHashMap<>();

    private final LivingEntity trader;
    private final MerchantOffers offers;
    private Player tradingPlayer;

    public TranslationMerchant(LivingEntity trader) {
        this.trader = trader;
        this.offers = LIVE_OFFERS.computeIfAbsent(trader, TranslationMerchant::loadOrRoll);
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
    public void notifyTrade(MerchantOffer offer) {
        offer.increaseUses();
        save(trader, offers);
    }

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
    public boolean canRestock() {
        return false;
    }

    @Override
    public SoundEvent getNotifyTradeSound() {
        return trader instanceof Piglin ? SoundEvents.PIGLIN_ADMIRING_ITEM : SoundEvents.WITCH_CELEBRATE;
    }

    @Override
    public boolean isClientSide() {
        return trader.level().isClientSide;
    }

    // --- Persistence ---

    private static MerchantOffers loadOrRoll(LivingEntity trader) {
        CompoundTag data = trader.getPersistentData();
        if (data.contains(OFFERS_TAG)) {
            Optional<MerchantOffers> saved = MerchantOffers.CODEC
                    .parse(trader.registryAccess().createSerializationContext(NbtOps.INSTANCE), data.get(OFFERS_TAG))
                    .result();
            if (saved.isPresent()) return saved.get();
        }
        MerchantOffers rolled = roll(trader instanceof Piglin ? PIGLIN_POOL : WITCH_POOL, trader.getRandom());
        save(trader, rolled);
        return rolled;
    }

    private static void save(LivingEntity trader, MerchantOffers offers) {
        MerchantOffers.CODEC
                .encodeStart(trader.registryAccess().createSerializationContext(NbtOps.INSTANCE), offers)
                .result()
                .ifPresent(tag -> trader.getPersistentData().put(OFFERS_TAG, tag));
    }

    // --- Rolling ---

    private enum Rarity {
        COMMON(55, 8, 12),
        UNCOMMON(28, 4, 6),
        RARE(13, 2, 3),
        EPIC(4, 1, 1);

        final int weight;
        final int minStock;
        final int maxStock;

        Rarity(int weight, int minStock, int maxStock) {
            this.weight = weight;
            this.minStock = minStock;
            this.maxStock = maxStock;
        }
    }

    private record Trade(Rarity rarity, Item currency, int price, Supplier<ItemStack> result) {
        MerchantOffer create(RandomSource random) {
            ItemStack stack = result.get();
            // Potions are one-of-a-kind regardless of rarity
            int stock = stack.has(DataComponents.POTION_CONTENTS) ? 1
                    : rarity.minStock + random.nextInt(rarity.maxStock - rarity.minStock + 1);
            return new MerchantOffer(new ItemCost(currency, price), Optional.empty(), stack, 0, stock, 0, 0.0F);
        }
    }

    private static MerchantOffers roll(List<Trade> pool, RandomSource random) {
        Map<Rarity, List<Trade>> remaining = new EnumMap<>(Rarity.class);
        for (Trade trade : pool) remaining.computeIfAbsent(trade.rarity(), r -> new ArrayList<>()).add(trade);

        List<Trade> picked = new ArrayList<>();
        while (picked.size() < TRADE_COUNT && !remaining.isEmpty()) {
            int total = 0;
            for (Rarity rarity : remaining.keySet()) total += rarity.weight;
            int pick = random.nextInt(total);
            Rarity chosen = null;
            for (Rarity rarity : remaining.keySet()) {
                pick -= rarity.weight;
                if (pick < 0) {
                    chosen = rarity;
                    break;
                }
            }
            List<Trade> tier = remaining.get(chosen);
            picked.add(tier.remove(random.nextInt(tier.size())));
            if (tier.isEmpty()) remaining.remove(chosen);
        }
        // Commons first, rarest last, so the list reads the same way on every mob
        picked.sort((a, b) -> a.rarity().compareTo(b.rarity()));
        MerchantOffers offers = new MerchantOffers();
        for (Trade trade : picked) offers.add(trade.create(random));
        return offers;
    }

    private static final List<Trade> PIGLIN_POOL = List.of(
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 4, () -> new ItemStack(Items.GRAVEL, 8)),
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.LEATHER, 2)),
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.NETHER_BRICK, 2)),
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.QUARTZ, 5)),
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.STRING, 3)),
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.SOUL_SAND, 2)),
            new Trade(Rarity.COMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.BLACKSTONE, 8)),
            new Trade(Rarity.UNCOMMON, Items.GOLD_INGOT, 4, () -> new ItemStack(Items.GLOWSTONE_DUST, 5)),
            new Trade(Rarity.UNCOMMON, Items.GOLD_INGOT, 4, () -> new ItemStack(Items.OBSIDIAN, 1)),
            new Trade(Rarity.UNCOMMON, Items.GOLD_INGOT, 2, () -> new ItemStack(Items.FIRE_CHARGE, 1)),
            new Trade(Rarity.UNCOMMON, Items.GOLD_INGOT, 4, () -> new ItemStack(Items.MAGMA_CREAM, 2)),
            new Trade(Rarity.UNCOMMON, Items.GOLD_INGOT, 4, () -> new ItemStack(Items.SPECTRAL_ARROW, 6)),
            new Trade(Rarity.UNCOMMON, Items.GOLD_INGOT, 2, () -> potion(Items.POTION, Potions.WATER)),
            new Trade(Rarity.RARE, Items.GOLD_INGOT, 4, () -> new ItemStack(Items.CRYING_OBSIDIAN, 1)),
            new Trade(Rarity.RARE, Items.GOLD_INGOT, 6, () -> new ItemStack(Items.ENDER_PEARL, 2)),
            new Trade(Rarity.RARE, Items.GOLD_INGOT, 4, () -> potion(Items.POTION, Potions.FIRE_RESISTANCE)),
            new Trade(Rarity.RARE, Items.GOLD_INGOT, 4, () -> potion(Items.SPLASH_POTION, Potions.FIRE_RESISTANCE)),
            new Trade(Rarity.EPIC, Items.GOLD_INGOT, 16, () -> enchantMod("looting")));

    private static final List<Trade> WITCH_POOL = List.of(
            new Trade(Rarity.COMMON, Items.EMERALD, 1, () -> new ItemStack(Items.NETHER_WART, 3)),
            new Trade(Rarity.COMMON, Items.EMERALD, 1, () -> new ItemStack(Items.REDSTONE, 4)),
            new Trade(Rarity.COMMON, Items.EMERALD, 1, () -> new ItemStack(Items.LAPIS_LAZULI, 4)),
            new Trade(Rarity.COMMON, Items.EMERALD, 1, () -> new ItemStack(Items.GLOWSTONE_DUST, 3)),
            new Trade(Rarity.COMMON, Items.EMERALD, 1, () -> new ItemStack(Items.GUNPOWDER, 3)),
            new Trade(Rarity.COMMON, Items.EMERALD, 2, () -> new ItemStack(Items.SPIDER_EYE, 2)),
            new Trade(Rarity.COMMON, Items.SUGAR, 3, () -> new ItemStack(Items.REDSTONE, 2)),
            new Trade(Rarity.UNCOMMON, Items.EMERALD, 2, () -> new ItemStack(Items.BLAZE_POWDER, 2)),
            new Trade(Rarity.UNCOMMON, Items.EMERALD, 2, () -> new ItemStack(Items.MAGMA_CREAM, 2)),
            new Trade(Rarity.UNCOMMON, Items.SPIDER_EYE, 2, () -> new ItemStack(Items.FERMENTED_SPIDER_EYE, 1)),
            new Trade(Rarity.UNCOMMON, Items.MAGMA_CREAM, 2, () -> new ItemStack(Items.GLOWSTONE_DUST, 2)),
            new Trade(Rarity.UNCOMMON, Items.POTION, 1, () -> new ItemStack(Items.EMERALD, 2)),
            new Trade(Rarity.UNCOMMON, Items.SPLASH_POTION, 1, () -> new ItemStack(Items.EMERALD, 2)),
            new Trade(Rarity.UNCOMMON, Items.SUGAR, 2, () -> potion(Potions.SWIFTNESS)),
            new Trade(Rarity.UNCOMMON, Items.SPIDER_EYE, 2, () -> potion(Potions.POISON)),
            new Trade(Rarity.UNCOMMON, Items.RABBIT_FOOT, 2, () -> potion(Potions.LEAPING)),
            new Trade(Rarity.RARE, Items.EMERALD, 2, () -> new ItemStack(Items.GHAST_TEAR, 1)),
            new Trade(Rarity.RARE, Items.EMERALD, 2, () -> new ItemStack(Items.PHANTOM_MEMBRANE, 1)),
            new Trade(Rarity.RARE, Items.LINGERING_POTION, 1, () -> new ItemStack(Items.EMERALD, 2)),
            new Trade(Rarity.RARE, Items.NETHER_WART, 2, () -> potion(Potions.FIRE_RESISTANCE)),
            new Trade(Rarity.RARE, Items.PUFFERFISH, 2, () -> potion(Potions.WATER_BREATHING)),
            new Trade(Rarity.RARE, Items.GOLDEN_CARROT, 2, () -> potion(Potions.NIGHT_VISION)),
            new Trade(Rarity.EPIC, Items.GHAST_TEAR, 2, () -> potion(Potions.REGENERATION)),
            new Trade(Rarity.EPIC, Items.EMERALD, 10, () -> new ItemStack(FunkysEnchants.UNBINDING_COMPOUND_ITEM.get())),
            new Trade(Rarity.EPIC, Items.EMERALD, 16, () -> enchantMod("funkysenchants:overguard")),
            new Trade(Rarity.EPIC, Items.EMERALD, 16, () -> enchantMod("funkysenchants:coating")));

    private static ItemStack potion(Holder<Potion> potion) {
        return potion(Items.POTION, potion);
    }

    private static ItemStack potion(Item container, Holder<Potion> potion) {
        ItemStack stack = new ItemStack(container);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        return stack;
    }

    private static ItemStack enchantMod(String enchantment) {
        ItemStack stack = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        stack.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(
                ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(enchantment)),
                1));
        return ModBooks.asBook(stack);
    }
}
