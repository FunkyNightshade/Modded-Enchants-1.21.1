package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Dismemberment (axes): every kill with it tears the mob apart. Its parts burst away from its killer with a spray of blood
 * (bone dust for skeletons), and each of its six body parts (head, body, two arms, two legs) has a 5% chance per
 * level to be severed: a severed part rolls the mob's loot table again where it lands, except a head severed by a
 * killing blow to the head, which drops the mob's vanilla head instead, if it has one. The corpse and its usual death animation never show. Most mobs come apart on
 * screen into their model's own parts (see DismembermentClient); a baby, or a mob whose model can't be taken apart, just
 * bursts. Bosses are never dismembered.
 */
public final class DismembermentEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "dismemberment"));
    /** The head is the top quarter of the mob: a killing blow landing this far up it (or higher) is a headshot. */
    private static final double HEAD_FROM = 0.75;
    static final int PARTS = 6;
    static final int HEAD = 0;
    /** How long a part lies where it landed before turning into its loot. */
    static final int LIE_TICKS = 10;
    private static final double SEND_RANGE = 64.0;

    /**
     * {@code distilled}: made with Experience Distillation, so the loot comes out as experience instead.
     * {@code stowing}: made with Stowing, so the loot goes into the killer's inventory (null if not).
     */
    private record PendingLoot(ServerLevel level, LivingEntity victim, DamageSource source, Vec3 at, long when,
                               boolean head, boolean bloody, boolean distilled, StowingEffect.Kill stowing) {}

    private static final List<PendingLoot> pending = new ArrayList<>();
    private static final List<Entity> toRemove = new ArrayList<>();

    DismembermentEffect() {}

    // Last, so a death another mod cancels (a totem, Phoenix) isn't severed
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || victim instanceof Player
                || victim.getType().is(Tags.EntityTypes.BOSSES)) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        int dismemberment = ModdedGear.netLevel(ModdedGear.attackGear(attacker), KEY);
        if (dismemberment <= 0) return;

        RandomSource random = victim.getRandom();
        int severed = 0;
        for (int part = 0; part < PARTS; part++) {
            if (random.nextFloat() < FunkysConfig.TUNING_DISMEMBERMENT_CHANCE_PER_LEVEL.get() * dismemberment) severed |= 1 << part;
        }
        // Every kill comes apart; only the severed parts roll extra loot
        dismember(level, victim, event.getSource(), severed, headshot(victim, event.getSource(), attacker), random);
    }

    /**
     * Whether the killing blow landed on the mob's head: the top quarter of it, where the head part sits (see
     * {@link DismembermentPhysics#offset}). For a projectile, where it struck; otherwise where the killer was
     * looking (a sweep or anything else that didn't hit where they aimed never counts).
     */
    private static boolean headshot(LivingEntity victim, DamageSource source, LivingEntity attacker) {
        net.minecraft.world.phys.AABB box = victim.getBoundingBox();
        Vec3 hit;
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile) {
            hit = projectile.position();
        } else {
            Vec3 eye = attacker.getEyePosition();
            Vec3 end = eye.add(attacker.getViewVector(1.0F).scale(16.0));
            hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit == null) return false;
        }
        return hit.y >= victim.getY() + victim.getBbHeight() * HEAD_FROM;
    }

    private static void dismember(ServerLevel level, LivingEntity victim, DamageSource source, int severed,
                                  boolean headshot, RandomSource random) {
        boolean bloody = !(victim instanceof AbstractSkeleton);
        // Decided now, while the killer still holds the weapon they made the kill with
        boolean distilled = ExperienceDistillationEffect.distills(victim, source);
        StowingEffect.Kill stowing = StowingEffect.forKill(source);
        float yaw = victim.yBodyRot;
        Vec3 origin = victim.position();
        float scale = victim.getBbHeight() / 1.95F;
        List<Vector3f> velocities = new ArrayList<>();
        for (int part = 0; part < PARTS; part++) {
            // Blown away from whoever made the kill, with some spread and lift (the client flies its pieces the same)
            Vec3 away = victim.position().subtract(source.getEntity() != null ? source.getEntity().position() : victim.position())
                    .multiply(1, 0, 1);
            away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(0.32);
            Vec3 velocity = new Vec3(away.x + (random.nextDouble() - 0.5) * 0.2, 0.26 + random.nextDouble() * 0.14,
                    away.z + (random.nextDouble() - 0.5) * 0.2);
            velocities.add(velocity.toVector3f());
            if ((severed & 1 << part) == 0) continue;
            // Where it'll land, worked out the same way the client flies it there
            DismembermentPhysics.Landing landing = DismembermentPhysics.land(level,
                    origin.add(DismembermentPhysics.offset(part, yaw, scale)), velocity);
            pending.add(new PendingLoot(level, victim, source, landing.at(),
                    level.getGameTime() + landing.ticks() + LIE_TICKS, part == HEAD && headshot, bloody, distilled, stowing));
        }
        PacketDistributor.sendToPlayersNear(level, null, origin.x, origin.y, origin.z, SEND_RANGE,
                new DismembermentPayload(victim.getId(), origin.toVector3f(), yaw, scale, severed, bloody, velocities));
        burst(level, victim.getBoundingBox().getCenter(), bloody, 30);
        level.playSound(null, origin.x, origin.y, origin.z, bloody ? SoundEvents.SLIME_SQUISH : SoundEvents.SKELETON_HURT,
                SoundSource.HOSTILE, 1.0F, 0.6F);

        // Its usual drops and XP still come; then it's gone at once, rather than lying there and puffing away
        if (victim instanceof Mob mob && level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT)) {
            ExperienceOrb.award(level, origin, mob.getExperienceReward(level, source.getEntity()));
        }
        toRemove.add(victim);
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        for (Entity entity : toRemove) {
            if (!entity.isRemoved()) entity.discard();
        }
        toRemove.clear();

        Iterator<PendingLoot> iterator = pending.iterator();
        while (iterator.hasNext()) {
            PendingLoot loot = iterator.next();
            if (loot.level().getGameTime() < loot.when()) continue;
            iterator.remove();
            dropLoot(loot);
        }
    }

    /** One more roll of the mob's loot table where a severed part came to rest, and its head for a severed head. */
    private static void dropLoot(PendingLoot loot) {
        ServerLevel level = loot.level();
        LivingEntity victim = loot.victim();
        burst(level, loot.at().add(0, 0.2, 0), loot.bloody(), 10);
        level.playSound(null, loot.at().x, loot.at().y, loot.at().z, SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE,
                0.4F, 0.6F);
        if (!level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT)) return;

        var tableKey = victim.getLootTable();
        LootTable table = level.getServer().reloadableRegistries().getLootTable(tableKey);
        LootParams.Builder params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, victim)
                .withParameter(LootContextParams.ORIGIN, loot.at())
                .withParameter(LootContextParams.DAMAGE_SOURCE, loot.source())
                .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, loot.source().getEntity())
                .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, loot.source().getDirectEntity());
        if (loot.source().getEntity() instanceof Player player) {
            params.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player).withLuck(player.getLuck());
        }
        // A head severed by a blow to the head drops the mob's own head instead (when it has one); any other part,
        // and a head knocked off by a blow elsewhere, rolls the mob's loot again
        ItemStack head = loot.head() ? HEADS.getOrDefault(victim.getType(), ItemStack.EMPTY) : ItemStack.EMPTY;
        List<ItemStack> drops = !head.isEmpty() ? List.of(head.copy())
                : table.getRandomItems(params.create(LootContextParamSets.ENTITY));
        // Experience Distillation: the extra roll comes out as experience too (a mob head counts as a rare drop)
        if (loot.distilled()) {
            ExperienceDistillationEffect.distill(level, victim, loot.at().add(0, 0.1, 0), drops, !head.isEmpty());
            return;
        }
        List<ItemEntity> items = new ArrayList<>();
        for (ItemStack drop : drops) {
            ItemEntity item = new ItemEntity(level, loot.at().x, loot.at().y + 0.1, loot.at().z, drop);
            item.setDefaultPickUpDelay();
            items.add(item);
        }
        // Stowing: into the killer's inventory, and whatever doesn't fit drops where the part landed
        if (loot.stowing() != null) StowingEffect.stow(loot.stowing(), items);
        for (ItemEntity item : items) level.addFreshEntity(item);
    }

    /** The mobs with a vanilla head item, which a severed head drops. */
    private static final Map<EntityType<?>, ItemStack> HEADS = Map.of(
            EntityType.ZOMBIE, new ItemStack(Items.ZOMBIE_HEAD),
            EntityType.SKELETON, new ItemStack(Items.SKELETON_SKULL),
            EntityType.WITHER_SKELETON, new ItemStack(Items.WITHER_SKELETON_SKULL),
            EntityType.CREEPER, new ItemStack(Items.CREEPER_HEAD),
            EntityType.PIGLIN, new ItemStack(Items.PIGLIN_HEAD));

    /** Blood (or, for skeletons, bone dust). */
    private static void burst(ServerLevel level, Vec3 at, boolean bloody, int count) {
        DustParticleOptions dust = new DustParticleOptions(bloody ? new Vector3f(0.55F, 0.0F, 0.0F)
                : new Vector3f(0.9F, 0.88F, 0.8F), 1.2F);
        level.sendParticles(dust, at.x, at.y, at.z, count, 0.3, 0.3, 0.3, 0.05);
    }

    /** Where a body part starts on the mob and how it flies, the same on the server (for its loot) and the client. */
    public static final class DismembermentPhysics {
        private static final double GRAVITY = 0.07, DRAG = 0.98;
        private static final int MAX_TICKS = 60;

        public record Landing(Vec3 at, int ticks) {}

        private DismembermentPhysics() {}

        /** The part's centre relative to the mob's feet, turned with its body: head, body, right/left arm, right/left leg. */
        public static Vec3 offset(int part, float yaw, float scale) {
            double side = switch (part) {
                case 2 -> -0.375;
                case 3 -> 0.375;
                case 4 -> -0.12;
                case 5 -> 0.12;
                default -> 0.0;
            };
            double height = switch (part) {
                case 0 -> 1.75;
                case 1, 2, 3 -> 1.12;
                default -> 0.37;
            };
            double radians = Math.toRadians(yaw);
            return new Vec3(side * Math.cos(radians), height, side * Math.sin(radians)).scale(scale);
        }

        /** Flies a part from {@code start} until it hits the ground (or gives up), tick by tick. */
        public static Landing land(Level level, Vec3 start, Vec3 velocity) {
            Vec3 pos = start;
            Vec3 motion = velocity;
            for (int tick = 1; tick <= MAX_TICKS; tick++) {
                motion = new Vec3(motion.x, motion.y - GRAVITY, motion.z);
                Vec3 next = pos.add(motion);
                BlockPos below = BlockPos.containing(next);
                if (motion.y < 0 && !level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                    return new Landing(new Vec3(next.x, below.getY() + 1.0, next.z), tick);
                }
                pos = next;
                motion = motion.scale(DRAG);
            }
            return new Landing(pos, MAX_TICKS);
        }
    }
}
