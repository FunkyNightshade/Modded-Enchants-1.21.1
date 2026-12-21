package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Afterburner (epic, elytra): 3 seconds after a firework's boost runs out mid-glide, the next firework in the player's main hand
 * (or, failing that, their off hand) is set off by itself to keep the thrust going, for as long as there are fireworks
 * to burn. It only carries on a boost the player started: gliding alone never sets one off.
 */
public final class AfterburnerEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "afterburner"));
    /** How far from the player a rocket boosting them can be (it rides along at their position). */
    private static final double ATTACHED_RANGE = 3.0;

    /** How long after a boost runs out before the next firework is set off: 3 seconds. */
    private static final int DELAY_TICKS = 60;

    /**
     * Players with a boost going, or one that ran out not long ago: the tick count it ran out at, or -1 while it's
     * still going. Weak, so players who leave drop out.
     */
    private static final Map<ServerPlayer, Integer> BOOSTED = new WeakHashMap<>();

    AfterburnerEffect() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.isFallFlying() || ModdedGear.netLevel(player.getItemBySlot(EquipmentSlot.CHEST), KEY) <= 0) {
            BOOSTED.remove(player);
            return;
        }
        if (isBoosted(player)) {
            BOOSTED.put(player, -1);
            return;
        }
        Integer ranOut = BOOSTED.get(player);
        if (ranOut == null) return;
        // The boost just ran out: the wait starts now
        if (ranOut < 0) {
            BOOSTED.put(player, player.tickCount);
            return;
        }
        if (player.tickCount - ranOut < DELAY_TICKS) return;
        // Waited long enough: light the next firework, if there is one to hand
        BOOSTED.remove(player);
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack fireworks = player.getItemInHand(hand);
            if (!fireworks.is(Items.FIREWORK_ROCKET)) continue;
            player.level().addFreshEntity(new FireworkRocketEntity(player.level(), fireworks, player));
            player.awardStat(Stats.ITEM_USED.get(Items.FIREWORK_ROCKET));
            fireworks.consume(1, player);
            BOOSTED.put(player, -1);
            return;
        }
    }

    /** Whether a firework the player set off is boosting them right now. */
    private static boolean isBoosted(ServerPlayer player) {
        return !player.level().getEntitiesOfClass(FireworkRocketEntity.class,
                player.getBoundingBox().inflate(ATTACHED_RANGE),
                rocket -> rocket.isAlive() && rocket.getOwner() == player).isEmpty();
    }
}
