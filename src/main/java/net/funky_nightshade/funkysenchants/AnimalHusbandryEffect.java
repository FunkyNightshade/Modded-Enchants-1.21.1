package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashSet;
import java.util.Set;

/** Helmet mod. The calm animals and taming parts live in the mixins, which call back into this class. */
public final class AnimalHusbandryEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "animal_husbandry")
    );
    /** Chance per player-caused breeding of dropping an Animal Husbandry mod. */
    public static final float BREEDING_DROP_CHANCE = 0.01F;
    private static final float TWINS_CHANCE = 0.05F;
    private static final int TAMING_ROLLS = 3;
    public static final int HORSE_TEMPER_GAIN = 15; // vanilla adds 5 each time you're thrown off
    /** Horse taming tries happen this many times as often: about every half second instead of every 2.5. */
    public static final int HORSE_ATTEMPT_SPEEDUP = 5;
    /** Added to the horse's temper (out of 100) for the taming check: 50% on the first try, then 65%, 80%, 95%. */
    public static final int HORSE_TAME_BONUS = 50;
    private static final double COOLDOWN_RADIUS = 16.0;
    private static final int COOLDOWN_INTERVAL_TICKS = 20;

    AnimalHusbandryEffect() {}

    public static boolean isWearing(Player player) {
        return ModdedGear.modKeys(player.getItemBySlot(EquipmentSlot.HEAD)).contains(KEY);
    }

    /** Replaces vanilla's {@code nextInt(bound) == 0} taming roll, giving a wearer several attempts. */
    public static int tamingRoll(RandomSource random, int bound, Player player) {
        int rolls = isWearing(player) ? TAMING_ROLLS : 1;
        for (int i = 0; i < rolls; i++) {
            if (random.nextInt(bound) == 0) return 0;
        }
        return 1;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBabySpawn(BabyEntitySpawnEvent event) {
        if (event.isCanceled() || event.getChild() == null
                || !(event.getParentA() instanceof Animal parent) || !(event.getParentB() instanceof Animal mate)
                || !(parent.level() instanceof ServerLevel level)) return;
        Player breeder = event.getCausedByPlayer();
        if (breeder == null) return;
        // The only way to get this mod: a player breeding any two animals
        if (parent.getRandom().nextFloat() < BREEDING_DROP_CHANCE) {
            parent.spawnAtLocation(ModdedGear.modFor(KEY, 1));
        }
        if (!isWearing(breeder) || parent.getRandom().nextFloat() >= TWINS_CHANCE) return;

        AgeableMob twin = parent.getBreedOffspring(level, mate);
        if (twin == null) return;
        twin.setBaby(true);
        twin.moveTo(parent.getX(), parent.getY(), parent.getZ(), 0.0F, 0.0F);
        level.addFreshEntityWithPassengers(twin);
    }

    // An adult's positive age is its breeding cooldown, which counts down 1 per tick. Taking off the same
    // amount again doubles the speed, which halves the wait. The set stops several wearers from stacking.
    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % COOLDOWN_INTERVAL_TICKS != 0) return;

        for (ServerLevel level : event.getServer().getAllLevels()) {
            Set<Animal> animals = new HashSet<>();
            for (ServerPlayer player : level.players()) {
                if (!isWearing(player)) continue;
                animals.addAll(level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(COOLDOWN_RADIUS),
                        animal -> animal.getAge() > 0
                                && animal.distanceToSqr(player) <= COOLDOWN_RADIUS * COOLDOWN_RADIUS));
            }
            for (Animal animal : animals) {
                animal.setAge(Math.max(0, animal.getAge() - COOLDOWN_INTERVAL_TICKS));
            }
        }
    }
}
