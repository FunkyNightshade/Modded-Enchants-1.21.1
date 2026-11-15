package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.item.CursingPotionItem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

public class ThrownCursingPotion extends ThrowableItemProjectile {
    private static final int SPLASH_PARTICLES_EVENT = 2002;
    private static final double SPLASH_RADIUS = 4.0;

    public ThrownCursingPotion(EntityType<? extends ThrownCursingPotion> type, Level level) {
        super(type, level);
    }

    public ThrownCursingPotion(Level level, LivingEntity shooter) {
        super(ModdedEnchants.THROWN_CURSING_POTION.get(), shooter, level);
    }

    public ThrownCursingPotion(Level level, double x, double y, double z) {
        super(ModdedEnchants.THROWN_CURSING_POTION.get(), x, y, z, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModdedEnchants.CURSING_SPLASH_POTION_ITEM.get();
    }

    @Override
    protected double getDefaultGravity() {
        return 0.05;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (level().isClientSide) return;

        // Same area as a vanilla splash potion
        splash(this, SPLASH_RADIUS, 2.0);
        discard();
    }

    /**
     * Curses every player and armored wolf or horse within {@code radius} of the source, with the splash potion's particles and sound.
     * Players have an inventory to curse; wolves and horses have their armor.
     */
    public static void splash(Entity source, double radius, double height) {
        curseArea(source, radius, height);
        source.level().levelEvent(SPLASH_PARTICLES_EVENT, source.blockPosition(), ModdedEnchants.CURSING_POTION_COLOR);
    }

    /** Curses every player and armored wolf or horse within {@code radius} of the source, with no particles or sound. */
    public static void curseArea(Entity source, double radius, double height) {
        var area = source.getBoundingBox().inflate(radius, height, radius);
        for (Player player : source.level().getEntitiesOfClass(Player.class, area)) {
            if (player.isAffectedByPotions() && !player.isSpectator()
                    && source.distanceToSqr(player) < radius * radius) {
                CursingPotionItem.applyTo(player);
            }
        }
        // Wolves and horses have no inventory, but their armor can be cursed
        for (net.minecraft.world.entity.Mob pet : source.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                area, ArmoredPets::isArmoredPetType)) {
            if (pet.isAffectedByPotions() && !pet.getBodyArmorItem().isEmpty()
                    && source.distanceToSqr(pet) < radius * radius) {
                CursingPotionItem.applyTo(pet);
            }
        }
    }
}
