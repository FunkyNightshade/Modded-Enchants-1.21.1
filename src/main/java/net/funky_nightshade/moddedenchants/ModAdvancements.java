package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Awards the mod's advancements (data/moddedenchants/advancement). Most of them use an "impossible" criterion
 * named {@link #CRITERION} that only this class grants, from wherever the event happens. "Modded Enchants!" is
 * plain vanilla inventory_changed and needs nothing here.
 * <p>
 * Gotta Catch Em' All has one criterion per {@link MobEssence}, named after its id: add a new essence to its
 * JSON too.
 */
public final class ModAdvancements {
    public static final String CRITERION = "done";

    public static final String REROLL_TAINTED = "reroll_tainted";
    public static final String TAINTED_DEATH = "tainted_death";
    public static final String DISARM_PIGLIN_BRUTE = "disarm_piglin_brute";
    public static final String ARMORED_FLIGHT = "armored_flight";
    public static final String ALL_MOB_ESSENCES = "all_mob_essences";
    public static final String PET_SACRIFICE = "pet_sacrifice";
    public static final String BOUND_CURSES = "bound_curses";
    public static final String RESURRECTED = "resurrected";
    public static final String MERCHANT_VANISHED = "merchant_vanished";
    public static final String BAD_DEAL = "bad_deal";

    private static final int ESSENCE_CHECK_INTERVAL = 20;

    // Game time a negative tainted trait last hurt (or worsened a hit on) each player, for Bad Luck!
    private static final Map<Player, Long> TAINTED_HARM = new WeakHashMap<>();

    ModAdvancements() {}

    public static void award(Player player, String advancement) {
        award(player, advancement, CRITERION);
    }

    public static void award(Player player, String advancement, String criterion) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        AdvancementHolder holder = serverPlayer.server.getAdvancements()
                .get(ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, advancement));
        if (holder != null) serverPlayer.getAdvancements().award(holder, criterion);
    }

    /** A negative tainted trait just hurt this player, or made the hit they're taking worse. */
    public static void markTaintedHarm(Player player) {
        if (!player.level().isClientSide) TAINTED_HARM.put(player, player.level().getGameTime());
    }

    // Lowest priority, so a death another handler cancels doesn't count
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Long harmedAt = TAINTED_HARM.remove(player);
        if (harmedAt != null && harmedAt == player.level().getGameTime()) award(player, TAINTED_DEATH);
    }

    /** Essences count however they're collected: captured, picked up or traded for. */
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % ESSENCE_CHECK_INTERVAL != 0) return;
        for (ItemStack stack : player.getInventory().items) awardEssence(player, stack);
        for (ItemStack mod : ModdedGear.installedMods(player.getItemBySlot(EquipmentSlot.CHEST))) {
            awardEssence(player, mod);
        }
    }

    private static void awardEssence(Player player, ItemStack stack) {
        MobEssence essence = stack.get(ModdedEnchants.MOB_ESSENCE.get());
        if (essence != null) award(player, ALL_MOB_ESSENCES, essence.id());
    }
}
