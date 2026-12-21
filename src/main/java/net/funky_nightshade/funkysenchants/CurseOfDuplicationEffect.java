package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Set;
import java.util.UUID;

/**
 * Melee hits on a hostile mob may split off an exact copy of it, equipment and all. The chance is 5% for every 10%
 * of its health it's missing, up to 50%. Bosses are never copied.
 * On a shield, blocking a melee strike copies the attacker the same way, by its own health.
 * <p>
 * Copies are phantoms: they vanish in a puff of smoke when killed or after 30 seconds, and never drop anything,
 * so the curse can't be used to duplicate items or farm loot.
 */
public final class CurseOfDuplicationEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_duplication")
    );
    static final Set<EntityType<?>> BOSSES = Set.of(
            EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.ELDER_GUARDIAN, EntityType.WARDEN);
    /** The chance grows for every this much of a mob's max health it's missing. */
    private static final float HEALTH_STEP = 0.1F;
    // Stored in the copy's persistent data, so it survives the chunk unloading. Holds the ticks it has existed.
    private static final String DUPLICATE_TAG = FunkysEnchants.MODID + ":duplicate_age";

    CurseOfDuplicationEffect() {}

    public static boolean isDuplicate(Entity entity) {
        return entity.getPersistentData().contains(DUPLICATE_TAG);
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Mob victim) || !canCopy(victim) || event.getNewDamage() <= 0.0F) return;

        DamageSource source = event.getSource();
        if (!isMelee(source) || !(source.getEntity() instanceof LivingEntity attacker)) return;
        ItemStack gear = ModdedGear.attackGear(attacker);
        // A cursed shield copies what it blocks, not what it's swung at
        if (gear.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)
                || !ModdedGear.modKeys(gear).contains(CURSE_KEY)) return;
        maybeDuplicate(victim, attacker);
    }

    /** A cursed shield that blocks a melee strike may copy the attacker, at the chance its own health gives. */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public void onShieldBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (!event.getBlocked()) return;
        LivingEntity blocker = event.getEntity();
        DamageSource source = event.getDamageSource();
        if (!isMelee(source) || !(source.getEntity() instanceof Mob attacker) || !canCopy(attacker)
                || !ModdedGear.modKeys(blocker.getUseItem()).contains(CURSE_KEY)) return;
        maybeDuplicate(attacker, blocker);
    }

    /** A melee hit: a player's or mob's attack, landed by the attacker itself rather than a projectile. */
    private static boolean isMelee(DamageSource source) {
        return (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK))
                && source.getEntity() != null && source.getDirectEntity() == source.getEntity();
    }

    /** A living hostile mob that may be copied: not a boss, a remnant or a summon, and not already gone. */
    private static boolean canCopy(Mob mob) {
        return mob.level() instanceof ServerLevel && mob instanceof Enemy && !BOSSES.contains(mob.getType())
                // A copied remnant could finish a barter or drop the mod it's holding
                && !(mob instanceof Remnant)
                // A copy of a summon would carry its tags and vanish at once, so it isn't made at all
                && !SummonerEffect.isSummon(mob)
                && mob.isAlive();
    }

    private static void maybeDuplicate(Mob mob, LivingEntity cursed) {
        float chance = duplicationChance(mob);
        if (chance > 0.0F && mob.getRandom().nextFloat() < chance) duplicate((ServerLevel) mob.level(), mob, cursed);
    }

    // Counts down each copy's 30 seconds, and swaps the death animation for a puff of smoke
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob copy) || !(copy.level() instanceof ServerLevel level)
                || !isDuplicate(copy) || copy.isRemoved()) return;

        int age = copy.getPersistentData().getInt(DUPLICATE_TAG) + 1;
        copy.getPersistentData().putInt(DUPLICATE_TAG, age);
        if (copy.isDeadOrDying() || age >= FunkysConfig.TUNING_CURSE_OF_DUPLICATION_LIFETIME.get()) vanish(level, copy);
    }

    @SubscribeEvent
    public void onDrops(LivingDropsEvent event) {
        if (isDuplicate(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onExperienceDrop(LivingExperienceDropEvent event) {
        if (isDuplicate(event.getEntity())) event.setCanceled(true);
    }

    // A copy that turned into a drowned, zombified piglin, etc. would lose the tag and keep the copied gear
    @SubscribeEvent
    public void onConversion(LivingConversionEvent.Pre event) {
        if (isDuplicate(event.getEntity())) event.setCanceled(true);
    }

    // Slimes and magma cubes would otherwise split into ordinary, lootable children
    @SubscribeEvent
    public void onSplit(MobSplitEvent event) {
        if (isDuplicate(event.getParent())) event.setCanceled(true);
    }

    /** 5% for every full 10% of its max health the mob is missing: 5% at 90% health, up to 50%. */
    private static float duplicationChance(LivingEntity victim) {
        float max = victim.getMaxHealth();
        if (max <= 0.0F) return 0.0F;
        int steps = Mth.floor((max - victim.getHealth()) / (max * HEALTH_STEP));
        return Math.min(FunkysConfig.TUNING_CURSE_OF_DUPLICATION_BASE_CHANCE.get()
                        + FunkysConfig.TUNING_CURSE_OF_DUPLICATION_CHANCE_PER_STEP.get() * steps,
                FunkysConfig.TUNING_CURSE_OF_DUPLICATION_MAX_CHANCE.get());
    }

    /** Everything is copied: equipment, health, effects, size, variant, name and so on. */
    private static void duplicate(ServerLevel level, Mob original, LivingEntity attacker) {
        Entity created = original.getType().create(level);
        if (!(created instanceof Mob copy)) return;

        CompoundTag data = original.saveWithoutId(new CompoundTag());
        data.remove("leash"); // can't share the original's lead
        copy.load(data);
        copy.setUUID(UUID.randomUUID());
        copy.getPersistentData().putInt(DUPLICATE_TAG, 0);
        removeItemLeaks(copy);
        if (copy.canAttack(attacker)) copy.setTarget(attacker);
        level.addFreshEntity(copy);

        puff(level, original);
        level.playSound(null, original.getX(), original.getY(), original.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                original.getSoundSource(), 1.0F, 1.0F);
    }

    /**
     * Closes the ways cloned items could leave a copy while it's alive. Death drops are cancelled separately,
     * and Disarming and broken modded gear check {@link #isDuplicate} themselves.
     */
    static void removeItemLeaks(Mob copy) {
        // Mobs drop their old gear when they pick up something better, at the slot's drop chance
        for (EquipmentSlot slot : EquipmentSlot.values()) copy.setDropChance(slot, 0.0F);
        // A piglin admiring gold would barter it for loot
        if (copy instanceof AbstractPiglin) copy.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        // An enderman would place its carried block back into the world
        if (copy instanceof EnderMan enderman) enderman.setCarriedBlock(null);
    }

    private static void vanish(ServerLevel level, Mob copy) {
        puff(level, copy);
        level.playSound(null, copy.getX(), copy.getY(), copy.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                copy.getSoundSource(), 1.0F, 0.6F);
        copy.discard();
    }

    static void puff(ServerLevel level, Mob mob) {
        level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() / 2.0, mob.getZ(),
                20, mob.getBbWidth() / 2.0, mob.getBbHeight() / 3.0, mob.getBbWidth() / 2.0, 0.02);
    }
}
