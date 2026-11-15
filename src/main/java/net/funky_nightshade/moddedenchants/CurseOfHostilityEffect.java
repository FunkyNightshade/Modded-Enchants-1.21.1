package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Piglins use a brain instead of goals, so they are handled by PiglinAiMixin. */
public final class CurseOfHostilityEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "curse_of_hostility")
    );
    private static final int TARGET_CHECK_INTERVAL = 10;

    CurseOfHostilityEffect() {}

    @SubscribeEvent
    public void onMobJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (event.getEntity() instanceof Mob mob && isNeutral(mob)) {
            mob.targetSelector.addGoal(0, new TargetCursedGoal<>(mob, Player.class));
            mob.targetSelector.addGoal(0, new TargetCursedGoal<>(mob, Wolf.class));
            mob.targetSelector.addGoal(0, new TargetCursedGoal<>(mob, net.minecraft.world.entity.animal.horse.AbstractHorse.class));
        } else if (event.getEntity() instanceof Mob mob && mob instanceof net.minecraft.world.entity.monster.Enemy) {
            // A cursed wolf or horse draws every hostile mob too, ahead of other targets. Cursed players only anger
            // neutral mobs, since hostile ones attack players anyway.
            mob.targetSelector.addGoal(1, new TargetCursedGoal<>(mob, Wolf.class));
            mob.targetSelector.addGoal(1, new TargetCursedGoal<>(mob, net.minecraft.world.entity.animal.horse.AbstractHorse.class));
        }
    }

    // Spiders, dolphins, llamas and pandas act neutral without implementing NeutralMob
    private static boolean isNeutral(Mob mob) {
        return mob instanceof NeutralMob || mob instanceof Spider || mob instanceof Dolphin
                || mob instanceof Llama || mob instanceof Panda;
    }

    public static boolean hasCurse(Player player) {
        for (ItemStack armor : player.getArmorSlots()) {
            if (ModdedGear.modKeys(armor).contains(CURSE_KEY)) return true;
        }
        return false;
    }

    /** A player wearing the curse on any armor piece, or a wolf or horse wearing it on its body armor. */
    public static boolean hasCurse(LivingEntity entity) {
        if (entity instanceof Player player) return hasCurse(player);
        return ModdedGear.modKeys(ArmoredPets.armorOf(entity)).contains(CURSE_KEY);
    }

    private static final class TargetCursedGoal<T extends LivingEntity> extends NearestAttackableTargetGoal<T> {
        private TargetCursedGoal(Mob mob, Class<T> targetType) {
            super(mob, targetType, TARGET_CHECK_INTERVAL, true, false,
                    target -> isHostile(mob, target));
        }

        private static boolean isHostile(Mob mob, LivingEntity target) {
            boolean tamed = mob instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null;
            return !tamed && target != mob && hasCurse(target);
        }

        @Override
        public void start() {
            super.start();
            // Bees only attack while angry, and wolves and others use anger to keep chasing
            if (mob instanceof NeutralMob neutral && target != null) {
                neutral.setPersistentAngerTarget(target.getUUID());
                neutral.startPersistentAngerTimer();
            }
        }
    }
}
