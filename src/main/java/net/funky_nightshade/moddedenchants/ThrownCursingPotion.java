package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.item.CursingPotionItem;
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

        // Same area as a vanilla splash potion. Only players have an inventory to curse.
        var area = getBoundingBox().inflate(SPLASH_RADIUS, 2.0, SPLASH_RADIUS);
        for (Player player : level().getEntitiesOfClass(Player.class, area)) {
            if (player.isAffectedByPotions() && !player.isSpectator()
                    && distanceToSqr(player) < SPLASH_RADIUS * SPLASH_RADIUS) {
                CursingPotionItem.applyTo(player);
            }
        }
        level().levelEvent(SPLASH_PARTICLES_EVENT, blockPosition(), ModdedEnchants.CURSING_POTION_COLOR);
        discard();
    }
}
