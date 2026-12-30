package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Augmenting Protection (armor): every time the wearer is hurt by a type of damage they gain a stack against that
 * type, up to 9. A full set at level IV gives 80% at 9 stacks; each piece is a quarter of that and each level a
 * quarter of the piece, so one piece at level IV tops out at 20% and at level I at 5%. Each new stack sets that type's timer to 15 seconds; each time it
 * runs out one stack goes and it starts over. A hit adds a stack if the last for that kind of damage came at least 3
 * seconds before. The stacks already built up apply to
 * the hit before the new one is added. Taking a piece with it off loses every stack.
 * <p>
 * It adds on top of the armor's enchantment protection (tainted protection traits, as the Protection mods can't go
 * alongside it) on the damage left after armor, the two together never cutting a type of damage by more than 90%. Damage that ignores invulnerability (the
 * void, /kill) is never reduced.
 */
public final class AugmentingProtectionEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "augmenting_protection"));
    /** A full set's reduction per stack at level IV; each piece gives a quarter of it, and each level a quarter of that. */
    private static final float FULL_SET_PER_STACK = 0.80F / 9; // 80% at the 9-stack cap
    private static final int FULL_SET = 4, MAX_LEVEL = 4;
    private static final int MAX_STACKS = 9;

    /** Per wearer, per damage group: when each live stack runs out (soonest first), one timer's length apart. */
    private static final Map<LivingEntity, Map<String, Deque<Long>>> stacks = new WeakHashMap<>();
    /** Per wearer, per damage group: when the last stack was gained, for the delay between stacks. */
    private static final Map<LivingEntity, Map<String, Long>> lastAdded = new WeakHashMap<>();

    AugmentingProtectionEffect() {}

    // After armor, effects and enchantment protection, before absorption hearts and health
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Pre event) {
        LivingEntity wearer = event.getEntity();
        if (wearer.level().isClientSide()) return;
        int levels = levelsWorn(wearer);
        if (levels <= 0) return;
        var source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        String type = group(source);

        long now = wearer.level().getGameTime();
        Deque<Long> timers = stacks.computeIfAbsent(wearer, w -> new HashMap<>())
                .computeIfAbsent(type, t -> new ArrayDeque<>());
        while (!timers.isEmpty() && timers.peekFirst() <= now) timers.pollFirst();

        // What's built up so far protects against this hit, together with the enchantment protection
        if (!timers.isEmpty()) {
            DamageContainer container = event.getContainer();
            float enchantmentReduction = container.getReduction(DamageContainer.Reduction.ENCHANTMENTS);
            float beforeEnchantments = event.getNewDamage() + enchantmentReduction;
            if (beforeEnchantments > 0.0F) {
                float protection = enchantmentReduction / beforeEnchantments;
                float augmenting = FULL_SET_PER_STACK * levels / (FULL_SET * MAX_LEVEL) * timers.size();
                // The two add together, up to 90% against any one type of damage
                float total = Math.min(FunkysConfig.TUNING_AUGMENTING_PROTECTION_MAX_TOTAL_REDUCTION.get(), augmenting + protection);
                event.setNewDamage(beforeEnchantments * (1.0F - total));
            }
        }
        // Then this hit adds a stack, if the last one for this kind of damage came at least 3 seconds ago (at the cap it
        // just restarts the timer). The timer goes back to the full duration, and each time it runs out one stack goes
        // and it starts over: stack i (from 1) runs out i durations from now.
        Map<String, Long> added = lastAdded.computeIfAbsent(wearer, w -> new HashMap<>());
        Long last = added.get(type);
        boolean ready = timers.isEmpty() || last == null || last > now
                || now - last >= FunkysConfig.TUNING_AUGMENTING_PROTECTION_STACK_DELAY.get();
        if (ready) {
            added.put(type, now);
            int count = Math.min(MAX_STACKS, timers.size() + 1);
            long duration = Math.max(1, FunkysConfig.TUNING_AUGMENTING_PROTECTION_STACK_DURATION.get());
            timers.clear();
            for (int i = 1; i <= count; i++) timers.addLast(now + i * duration);
        }
    }

    /**
     * Taking off a piece with it (or swapping it for one with less) loses every stack, and the status effect with them.
     * A piece only changing (losing durability) doesn't count.
     */
    @SubscribeEvent
    public void onEquipmentChange(net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent event) {
        if (!event.getSlot().isArmor() || event.getEntity().level().isClientSide()) return;
        if (ModdedGear.netLevel(event.getFrom(), KEY) <= ModdedGear.netLevel(event.getTo(), KEY)) return;
        LivingEntity wearer = event.getEntity();
        stacks.remove(wearer);
        lastAdded.remove(wearer);
        wearer.removeEffect(FunkysEnchants.AUGMENTING_PROTECTION_STACKS);
    }

    /** The wearer's live stacks, by damage group: when each runs out (oldest first). For the status effect. */
    static Map<String, java.util.List<Long>> liveStacks(LivingEntity wearer) {
        long now = wearer.level().getGameTime();
        Map<String, java.util.List<Long>> live = new java.util.LinkedHashMap<>();
        stacks.getOrDefault(wearer, Map.of()).forEach((type, timers) -> {
            java.util.List<Long> left = timers.stream().filter(t -> t > now).toList();
            if (!left.isEmpty()) live.put(type, left);
        });
        return live;
    }

    /** What each stack takes off now, from the armor worn. */
    static float reductionPerStack(LivingEntity wearer) {
        return FULL_SET_PER_STACK * levelsWorn(wearer) / (FULL_SET * MAX_LEVEL);
    }

    static float maxTotalReduction() {
        return FunkysConfig.TUNING_AUGMENTING_PROTECTION_MAX_TOTAL_REDUCTION.get();
    }

    /**
     * The simple group a hit's damage counts as. Stacks build against the group, so an arrow and a trident both count
     * as projectile damage.
     */
    static String group(DamageSource source) {
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return "Blast Damage";
        if (source.is(DamageTypeTags.IS_PROJECTILE)) return "Projectile Damage";
        if (source.is(DamageTypeTags.IS_FIRE)) return "Fire Damage";
        if (source.is(DamageTypeTags.IS_FALL)) return "Fall Damage";
        if (source.is(DamageTypeTags.IS_DROWNING)) return "Drowning Damage";
        if (source.is(DamageTypeTags.IS_FREEZING)) return "Freezing Damage";
        if (source.is(DamageTypeTags.IS_LIGHTNING)) return "Lightning Damage";
        if (source.is(DamageTypeTags.WITCH_RESISTANT_TO) || source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.DRAGON_BREATH)) return "Magical Damage";
        if (source.is(DamageTypes.PLAYER_ATTACK)) return "Player Damage";
        if (source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.is(DamageTypes.STING)) return "Mob Damage";
        if (source.is(DamageTypes.FALLING_BLOCK) || source.is(DamageTypes.FALLING_ANVIL)
                || source.is(DamageTypes.FALLING_STALACTITE)) return "Fall Damage";
        if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH)) return "Thorn Damage";
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return "Suffocation Damage";
        if (source.is(DamageTypes.FLY_INTO_WALL)) return "Kinetic Damage";
        if (source.is(DamageTypes.STARVE)) return "Starvation Damage";
        // Anything else (another mod's damage) by its own name
        String path = source.typeHolder().unwrapKey().map(k -> k.location().getPath()).orElse("other");
        StringBuilder name = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
        }
        return name.append("Damage").toString();
    }

    /** Its levels across the armor worn, each piece counting up to IV. */
    private static int levelsWorn(LivingEntity wearer) {
        int levels = 0;
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET}) {
            levels += Math.min(MAX_LEVEL, Math.max(0, ModdedGear.netLevel(wearer.getItemBySlot(slot), KEY)));
        }
        return levels;
    }
}
