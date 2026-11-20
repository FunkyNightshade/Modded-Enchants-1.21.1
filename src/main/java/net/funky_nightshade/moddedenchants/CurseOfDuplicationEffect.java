package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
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
 * Melee hits that leave a hostile mob below half health may split off an exact copy of it, equipment and all.
 * The chance starts at 10% and grows by 5% for each full heart below half, up to 30%. Bosses are never copied.
 * <p>
 * Copies are phantoms: they vanish in a puff of smoke when killed or after 30 seconds, and never drop anything,
 * so the curse can't be used to duplicate items or farm loot.
 */
public final class CurseOfDuplicationEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "curse_of_duplication")
    );
    static final Set<EntityType<?>> BOSSES = Set.of(
            EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.ELDER_GUARDIAN, EntityType.WARDEN);
    private static final float BASE_CHANCE = 0.10F;
    private static final float CHANCE_PER_HEART = 0.05F;
    private static final float MAX_CHANCE = 0.30F;
    private static final float HEALTH_PER_HEART = 2.0F;
    private static final int LIFETIME_TICKS = 30 * 20;
    // Stored in the copy's persistent data, so it survives the chunk unloading. Holds the ticks it has existed.
    private static final String DUPLICATE_TAG = ModdedEnchants.MODID + ":duplicate_age";

    CurseOfDuplicationEffect() {}

    public static boolean isDuplicate(Entity entity) {
        return entity.getPersistentData().contains(DUPLICATE_TAG);
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Mob victim) || !(victim.level() instanceof ServerLevel level)
                || !(victim instanceof Enemy) || BOSSES.contains(victim.getType())
                // A copied merchant could finish a barter or drop the mod it's holding
                || victim instanceof SkeletonMerchant
                // A copy of a summon would carry its tags and vanish at once, so it isn't made at all
                || SummonerEffect.isSummon(victim)
                || !victim.isAlive() || event.getNewDamage() <= 0.0F) return;

        DamageSource source = event.getSource();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        if (!melee || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker
                || !ModdedGear.modKeys(ModdedGear.attackGear(attacker)).contains(CURSE_KEY)) return;

        float chance = duplicationChance(victim);
        if (chance > 0.0F && victim.getRandom().nextFloat() < chance) duplicate(level, victim, attacker);
    }

    // Counts down each copy's 30 seconds, and swaps the death animation for a puff of smoke
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob copy) || !(copy.level() instanceof ServerLevel level)
                || !isDuplicate(copy) || copy.isRemoved()) return;

        int age = copy.getPersistentData().getInt(DUPLICATE_TAG) + 1;
        copy.getPersistentData().putInt(DUPLICATE_TAG, age);
        if (copy.isDeadOrDying() || age >= LIFETIME_TICKS) vanish(level, copy);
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

    /** 0 at half health or above, otherwise 10% plus 5% for every full heart below half, capped at 30%. */
    private static float duplicationChance(LivingEntity victim) {
        float half = victim.getMaxHealth() / 2.0F;
        if (victim.getHealth() >= half) return 0.0F;
        int heartsBelowHalf = Mth.floor((half - victim.getHealth()) / HEALTH_PER_HEART);
        return Math.min(BASE_CHANCE + CHANCE_PER_HEART * heartsBelowHalf, MAX_CHANCE);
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
