package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Melee hits charge the target with lightning for one heart, which then jumps from it to enemies within
 * 4 blocks. Every struck target can branch to up to 3 more, a branch reaches at most 5 targets deep, and nothing
 * is struck twice by the same strike. Players only call it down with a fully charged swing.
 */
public final class LightningAspectEffect {
    private static final ResourceKey<Enchantment> LIGHTNING_ASPECT_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "lightning_aspect")
    );
    public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "lightning_aspect"));

    private static final float ZAP_VOLUME = 0.45F;
    /** Vanilla's own threshold for a charged swing (the one crits and sweeps need). */
    private static final float CHARGED = 0.9F;

    /**
     * The target of each player's swing, if it was charged. The charge resets before the damage lands, so it has
     * to be read when the swing starts.
     */
    private final Map<Player, Entity> chargedSwings = new WeakHashMap<>();

    LightningAspectEffect() {}

    private record Node(LivingEntity entity, int depth) {}

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        if (player.getAttackStrengthScale(0.5F) > CHARGED) {
            chargedSwings.put(player, event.getTarget());
        } else {
            chargedSwings.remove(player);
        }
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || event.getNewDamage() <= 0.0F) return;

        DamageSource source = event.getSource();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        if (!melee || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) return;
        if (attacker instanceof Player player && chargedSwings.remove(player) != victim) return;
        int lightningLevel = ModdedGear.netLevel(ModdedGear.attackGear(attacker), LIGHTNING_ASPECT_KEY);
        if (lightningLevel <= 0) return;

        strike(level, attacker, victim, lightningLevel);
    }

    /**
     * Each level is a jump: at level I the struck mob branches out to up to two more, at level II each of those
     * branches out to two more again (with the default config).
     */
    private static void strike(ServerLevel level, LivingEntity attacker, LivingEntity first, int lightningLevel) {
        // The struck mob is depth 1; the chain stops branching at the last jump's targets
        int maxDepth = 1 + lightningLevel * FunkysConfig.TUNING_LIGHTNING_ASPECT_JUMPS_PER_LEVEL.get();
        // Build the whole chain before dealing any damage, so deaths along the way don't change its shape
        List<LivingEntity> struck = new ArrayList<>();
        List<Vec3> segments = new ArrayList<>();
        Set<Entity> hit = new HashSet<>();
        Deque<Node> queue = new ArrayDeque<>();

        // The chain starts at the first target itself: bolts only run between targets
        hit.add(first);
        struck.add(first);
        queue.add(new Node(first, 1));

        // Targets where the lightning stops (struck alone, or the last of a chain), which it arcs around instead
        List<Vec3> arcs = new ArrayList<>();
        while (!queue.isEmpty()) {
            Node node = queue.poll();
            LivingEntity from = node.entity();
            Vec3 fromCenter = center(from);
            List<LivingEntity> next = node.depth() >= maxDepth ? List.of() : level.getEntitiesOfClass(
                            LivingEntity.class, from.getBoundingBox().inflate(FunkysConfig.TUNING_LIGHTNING_ASPECT_CHAIN_RANGE.get()),
                            candidate -> !hit.contains(candidate) && isEnemy(attacker, candidate)
                                    && candidate.distanceTo(from) <= FunkysConfig.TUNING_LIGHTNING_ASPECT_CHAIN_RANGE.get())
                    .stream()
                    .sorted(Comparator.comparingDouble(candidate -> candidate.distanceToSqr(from)))
                    .limit(FunkysConfig.TUNING_LIGHTNING_ASPECT_CHAIN_BRANCHES.get())
                    .toList();
            if (next.isEmpty()) {
                arcs.add(fromCenter);
                arcs.add(new Vec3(from.getBbWidth() * 0.5, from.getBbHeight() * 0.5, 0.0));
            }
            int maxChained = FunkysConfig.TUNING_LIGHTNING_ASPECT_MAX_CHAINED.get();
            for (LivingEntity target : next) {
                // The configured cap on chained mobs (the first struck mob doesn't count)
                if (maxChained > 0 && struck.size() - 1 >= maxChained) break;
                hit.add(target);
                struck.add(target);
                segments.add(fromCenter);
                segments.add(center(target));
                queue.add(new Node(target, node.depth() + 1));
            }
        }

        List<Vec3> smoke = struck.stream().map(LightningAspectEffect::center).toList();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(first, new LightningAspectPayload(segments, smoke, arcs));
        // An electric zap from every target (a respawn anchor charging, pitched up to a short buzz), each a little
        // different, and one spark crackle where the chain starts
        for (LivingEntity target : struck) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE,
                    SoundSource.PLAYERS, ZAP_VOLUME, 1.6F + level.random.nextFloat() * 0.3F);
        }
        level.playSound(null, first.getX(), first.getY(), first.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE,
                SoundSource.PLAYERS, ZAP_VOLUME * 0.5F, 1.6F + level.random.nextFloat() * 0.2F);

        DamageSource source = new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE_TYPE), attacker);
        for (LivingEntity target : struck) {
            if (target.isAlive()) target.hurt(source, FunkysConfig.TUNING_LIGHTNING_ASPECT_CHAIN_DAMAGE.get());
        }
    }

    /** Monsters, and anything else that's currently after the attacker. Never the attacker's own side. */
    private static boolean isEnemy(LivingEntity attacker, LivingEntity candidate) {
        if (candidate == attacker || !candidate.isAlive() || candidate.isSpectator()) return false;
        if (candidate instanceof ArmorStand || candidate.isAlliedTo(attacker)) return false;
        if (candidate instanceof OwnableEntity pet && pet.getOwner() == attacker) return false;
        if (candidate instanceof Mob mob && mob.getTarget() == attacker) return true;
        return candidate instanceof Enemy && !(attacker instanceof Enemy);
    }

    private static Vec3 center(LivingEntity entity) {
        return entity.position().add(0.0, entity.getBbHeight() * 0.5, 0.0);
    }
}
