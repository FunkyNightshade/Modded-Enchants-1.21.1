package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.item.CursingPotionItem;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/** Curses aren't mob effects, so this can't be a vanilla tipped arrow with potion contents. */
public class CursingArrow extends AbstractArrow {
    public CursingArrow(EntityType<? extends CursingArrow> type, Level level) {
        super(type, level);
    }

    public CursingArrow(Level level, LivingEntity owner, ItemStack pickup, @Nullable ItemStack weapon) {
        super(FunkysEnchants.CURSING_ARROW.get(), owner, level, pickup, weapon);
    }

    public CursingArrow(Level level, double x, double y, double z, ItemStack pickup, @Nullable ItemStack weapon) {
        super(FunkysEnchants.CURSING_ARROW.get(), x, y, z, level, pickup, weapon);
    }

    @Override
    public void tick() {
        super.tick();
        // Same trail as a vanilla tipped arrow
        if (level().isClientSide && (!inGround || inGroundTime % 5 == 0)) {
            level().addParticle(
                    ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT,
                            FastColor.ARGB32.opaque(FunkysEnchants.CURSING_POTION_COLOR)),
                    getRandomX(0.5), getRandomY(), getRandomZ(0.5), 0.0, 0.0, 0.0);
        }
    }

    // Players have an inventory to curse and wolves have their armor; anything else just takes the damage
    @Override
    protected void doPostHurtEffects(LivingEntity target) {
        super.doPostHurtEffects(target);
        // Switched off: just an arrow
        if (!FunkysConfig.CURSING_ITEMS_ENABLED.get()) return;
        if (target instanceof Player player) CursingPotionItem.applyTo(player);
        else if (target instanceof net.minecraft.world.entity.Mob pet && ArmoredPets.isArmoredPetType(pet)) CursingPotionItem.applyTo(pet);
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return new ItemStack(FunkysEnchants.CURSING_ARROW_ITEM.get());
    }
}
