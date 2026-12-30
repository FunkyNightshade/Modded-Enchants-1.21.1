package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.ThrownCursingPotion;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Witch.class)
public abstract class WitchMixin {
    // Only players have an inventory to curse. The aim and throw match the witch's vanilla potions.
    @Inject(method = "performRangedAttack", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$throwCursingPotion(LivingEntity target, float distanceFactor, CallbackInfo callback) {
        Witch witch = (Witch) (Object) this;
        if (!(target instanceof Player) || witch.isDrinkingPotion()
                || !net.funky_nightshade.funkysenchants.FunkysConfig.CURSING_ITEMS_ENABLED.get()
                || witch.getRandom().nextFloat() >= net.funky_nightshade.funkysenchants.FunkysConfig.WITCH_CURSING_THROW_CHANCE.get()) return;

        Vec3 movement = target.getDeltaMovement();
        double x = target.getX() + movement.x - witch.getX();
        double y = target.getEyeY() - 1.1F - witch.getY();
        double z = target.getZ() + movement.z - witch.getZ();
        double horizontal = Math.sqrt(x * x + z * z);

        ThrownCursingPotion potion = new ThrownCursingPotion(witch.level(), witch);
        potion.setXRot(potion.getXRot() + 20.0F);
        potion.shoot(x, y + horizontal * 0.2, z, 0.75F, 8.0F);
        if (!witch.isSilent()) {
            witch.level().playSound(null, witch.getX(), witch.getY(), witch.getZ(), SoundEvents.WITCH_THROW,
                    witch.getSoundSource(), 1.0F, 0.8F + witch.getRandom().nextFloat() * 0.4F);
        }
        witch.level().addFreshEntity(potion);
        callback.cancel();
    }
}
