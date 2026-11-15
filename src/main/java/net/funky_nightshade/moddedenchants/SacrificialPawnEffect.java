package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Wolf and horse armor mod. When its owner takes a killing blow, the nearest of their wolves or horses within
 * {@link ArmoredPets#RANGE} blocks wearing this mod takes it instead: the owner is left exactly as they were
 * before the hit, and the wolf dies. The blow ignores wolf armor, so the armor can't soak it up.
 * <p>
 * The mod isn't used up. If Phoenix or Resurrection is also on the wolf's armor, it saves the wolf (and is used up
 * as usual), and the wolf can take a later killing blow too.
 * <p>
 * Two cooldowns, both per owner, stop one burst of damage from burning through a whole pack's Phoenix and
 * Resurrection mods one wolf after another:
 * <ul>
 *   <li>after a sacrifice, none of the owner's wolves can take another blow for {@link #SACRIFICE_COOLDOWN_TICKS}
 *   ticks;</li>
 *   <li>after any of the owner's wolves is brought back, none of them can take a blow for
 *   {@link #REVIVAL_GRACE_TICKS} ticks.</li>
 * </ul>
 * During either cooldown, killing blows land on the owner as normal.
 * <p>
 * The owner's own held totem and Phoenix are used first; Sacrificial Pawn only steps in when they don't save them,
 * and before Resurrection, which only acts once the owner has actually died.
 */
public final class SacrificialPawnEffect {
    private static final ResourceKey<Enchantment> SACRIFICIAL_PAWN_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "sacrificial_pawn")
    );
    public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "sacrificial_pawn"));

    /** How long after a sacrifice before the owner's wolves can take another blow. */
    private static final int SACRIFICE_COOLDOWN_TICKS = 100;
    /** How long after one of the owner's wolves is brought back before any of them can take a blow. */
    private static final int REVIVAL_GRACE_TICKS = 40;

    // Health and absorption just before the latest hit landed, so a transferred blow can be undone completely
    private static final Map<Player, float[]> healthBeforeHit = new WeakHashMap<>();
    // Server tick of each owner's latest sacrifice, and of the latest time one of their wolves was brought back
    private static final Map<UUID, Integer> lastSacrifice = new HashMap<>();
    private static final Map<UUID, Integer> lastRevival = new HashMap<>();

    SacrificialPawnEffect() {}

    // Before absorption and health are taken off, and after every reduction
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDamagePre(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            healthBeforeHit.put(player, new float[] {player.getHealth(), player.getAbsorptionAmount()});
        }
    }

    /**
     * Called when a player would die and neither a held totem nor Phoenix saved them.
     *
     * @return true if a wolf took the blow and the player lives
     */
    public static boolean trySacrifice(LivingEntity entity, DamageSource source) {
        if (!(entity instanceof ServerPlayer player) || player.isSpectator()) return false;
        // Void and /kill: the same blows a totem can't stop
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;

        UUID owner = player.getUUID();
        int now = player.server.getTickCount();
        if (isCooling(lastSacrifice, owner, now, SACRIFICE_COOLDOWN_TICKS)
                || isCooling(lastRevival, owner, now, REVIVAL_GRACE_TICKS)) return false;

        for (Mob wolf : ArmoredPets.armoredPetsNear(player)) {
            if (!ModdedGear.modKeys(wolf.getBodyArmorItem()).contains(SACRIFICIAL_PAWN_KEY)) continue;
            if (!wolf.hurt(sacrificeSource(wolf), Float.MAX_VALUE)) continue;

            lastSacrifice.put(owner, now);
            float[] before = healthBeforeHit.remove(player);
            player.setHealth(before != null ? Math.max(before[0], 1.0F) : 1.0F);
            if (before != null) player.setAbsorptionAmount(before[1]);
            effects(player, wolf);
            return true;
        }
        return false;
    }

    /** Called when Resurrection or Phoenix brings an entity back; a wolf's whole pack then sits out a few blows. */
    public static void markRevived(LivingEntity entity) {
        UUID ownerId = entity instanceof Mob pet ? ArmoredPets.ownerId(pet) : null;
        if (ownerId != null && entity.getServer() != null) {
            lastRevival.put(ownerId, entity.getServer().getTickCount());
        }
    }

    private static boolean isCooling(Map<UUID, Integer> times, UUID owner, int now, int length) {
        Integer time = times.get(owner);
        if (time == null) return false;
        int since = now - time;
        if (since >= 0 && since < length) return true;
        times.remove(owner);
        return false;
    }

    private static DamageSource sacrificeSource(Mob wolf) {
        return new DamageSource(wolf.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DAMAGE_TYPE));
    }

    private static void effects(ServerPlayer player, Mob wolf) {
        ServerLevel level = player.serverLevel();
        for (LivingEntity entity : new LivingEntity[] {player, wolf}) {
            level.sendParticles(ParticleTypes.SOUL, entity.getX(), entity.getY() + entity.getBbHeight() / 2.0,
                    entity.getZ(), 20, entity.getBbWidth() / 2.0, entity.getBbHeight() / 3.0, entity.getBbWidth() / 2.0,
                    0.03);
        }
        // A whine for a wolf, a pained whinny for a horse
        net.minecraft.sounds.SoundEvent cry = wolf instanceof net.minecraft.world.entity.animal.horse.AbstractHorse
                ? SoundEvents.HORSE_HURT : SoundEvents.WOLF_WHINE;
        level.playSound(null, player.getX(), player.getY(), player.getZ(), cry,
                player.getSoundSource(), 1.0F, 0.8F);
        level.playSound(null, wolf.getX(), wolf.getY(), wolf.getZ(), cry,
                wolf.getSoundSource(), 1.0F, 0.8F);
        player.displayClientMessage(Component.translatable(wolf.isAlive()
                        ? "enchantment.moddedenchants.sacrificial_pawn.survived"
                        : "enchantment.moddedenchants.sacrificial_pawn.sacrificed",
                wolf.getDisplayName()), true);
        if (!wolf.isAlive()) ModAdvancements.award(player, ModAdvancements.PET_SACRIFICE);
    }
}
