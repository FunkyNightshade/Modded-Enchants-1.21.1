package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.SwiftReloadEffect;
import net.funky_nightshade.funkysenchants.TaintedNegativeEffects;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

@Mixin(CrossbowItem.class)
public abstract class CrossbowItemMixin {
    /** A loaded potion (Brew Blaster) goes off as a cone of spray instead of being shot. */
    @Inject(method = "performShooting", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$brewBlast(Level level, LivingEntity shooter, InteractionHand hand, ItemStack weapon,
                                          float velocity, float inaccuracy, @Nullable LivingEntity target, CallbackInfo ci) {
        if (net.funky_nightshade.funkysenchants.BrewBlasterEffect.tryBlast(level, shooter, hand, weapon, target)) ci.cancel();
    }

    // Right before the loaded projectiles are cleared, which is after a cancelled ArrowLooseEvent would have bailed out
    @Inject(
            method = "performShooting",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;set(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;")
    )
    private void funkysenchants$startSwiftReloadShot(Level level, LivingEntity shooter, InteractionHand hand, ItemStack weapon,
                                                     float velocity, float inaccuracy, @Nullable LivingEntity target, CallbackInfo ci) {
        SwiftReloadEffect.onShoot(weapon);
    }

    /**
     * A loaded fire charge (see {@link net.funky_nightshade.funkysenchants.BlazeChamberEffect}) flies as a small fireball, as from a dispenser or a blaze: from the shooter's eyes, like a
     * firework, setting fire where it lands. It goes at a dispensed fire charge's speed (see below).
     */
    /** A loaded splash or lingering potion (Brew Blaster) is shot whole, as an arrow is, breaking where it lands. */
    @Inject(method = "createProjectile", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$shootThrownPotion(Level level, LivingEntity shooter, ItemStack weapon, ItemStack ammo,
                                                  boolean isCrit, CallbackInfoReturnable<Projectile> cir) {
        Projectile thrown = net.funky_nightshade.funkysenchants.BrewBlasterEffect.thrownPotion(level, shooter, weapon, ammo);
        if (thrown != null) cir.setReturnValue(thrown);
    }

    @Inject(method = "createProjectile", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$shootFireCharge(Level level, LivingEntity shooter, ItemStack weapon, ItemStack ammo,
                                                boolean isCrit, CallbackInfoReturnable<Projectile> cir) {
        if (!ammo.is(net.minecraft.world.item.Items.FIRE_CHARGE)) return;
        var fireball = new net.minecraft.world.entity.projectile.SmallFireball(level, shooter, net.minecraft.world.phys.Vec3.ZERO);
        fireball.setPos(shooter.getX(), shooter.getEyeY() - 0.15F, shooter.getZ());
        fireball.setItem(ammo.copyWithCount(1));
        // The shot itself (CrossbowItem#shootProjectile) aims it and sets its speed; Swift Reload still tags it, and
        // the crossbow's Homing and Spotter steer it as they would an arrow
        SwiftReloadEffect.tagProjectile(weapon, fireball);
        net.funky_nightshade.funkysenchants.BlazeChamberEffect.tagShot(fireball, weapon);
        cir.setReturnValue(fireball);
    }

    /**
     * The shot aims the fireball at an arrow's speed; it's slowed back to a dispensed fire charge's: setting off at its
     * acceleration (0.1 blocks a tick) and speeding up in flight, keeping the shot's aim and spread.
     */
    @Inject(method = "shootProjectile", at = @At("TAIL"))
    private void funkysenchants$fireChargeSpeed(LivingEntity shooter, Projectile projectile, int index, float velocity,
                                                float inaccuracy, float angle, @Nullable LivingEntity target, CallbackInfo ci) {
        // A shot potion (Brew Blaster) sets off at its own, slower speed
        net.funky_nightshade.funkysenchants.BrewBlasterEffect.afterShot(projectile);
        if (projectile instanceof net.minecraft.world.entity.projectile.SmallFireball fireball) {
            // Velocity speeds it up: its push, and so its top speed, 15% more a level (x1.75 at V); less for a
            // negative trait. The crossbow is whichever hand holds the one that fired
            ItemStack crossbow = shooter.getMainHandItem().getItem() instanceof CrossbowItem
                    ? shooter.getMainHandItem() : shooter.getOffhandItem();
            fireball.accelerationPower *= net.funky_nightshade.funkysenchants.VelocityEffect.rangeScale(crossbow);
            fireball.setDeltaMovement(fireball.getDeltaMovement().normalize().scale(fireball.accelerationPower));
            // A fire charge's own whoosh, as from a dispenser, on top of the crossbow's shot
            shooter.level().playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.FIRECHARGE_USE,
                    shooter.getSoundSource(), 1.0F, (shooter.getRandom().nextFloat() - shooter.getRandom().nextFloat()) * 0.2F + 1.0F);
        }
    }

    @Inject(method = "createProjectile", at = @At("RETURN"))
    private void funkysenchants$tagSwiftReloadShot(Level level, LivingEntity shooter, ItemStack weapon, ItemStack ammo,
                                                   boolean isCrit, CallbackInfoReturnable<Projectile> cir) {
        SwiftReloadEffect.tagProjectile(weapon, cir.getReturnValue());
        // A firework rocket, like a fire charge, carries the crossbow's Homing and Spotter with it
        if (cir.getReturnValue() instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity rocket) {
            net.funky_nightshade.funkysenchants.BlazeChamberEffect.tagShot(rocket, weapon);
        }
    }

    @Inject(method = "getChargeDuration", at = @At("RETURN"), cancellable = true)
    private static void funkysenchants$applySwiftReload(ItemStack stack, LivingEntity shooter, CallbackInfoReturnable<Integer> cir) {
        int duration = SwiftReloadEffect.modifyChargeDuration(stack, cir.getReturnValueI());
        cir.setReturnValue(TaintedNegativeEffects.slowCrossbowCharge(stack, duration));
    }
}
