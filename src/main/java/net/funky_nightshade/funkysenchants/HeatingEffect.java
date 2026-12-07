package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.lang.reflect.Method;

/**
 * Heating (chestplates): the wearer never freezes. Powder snow doesn't chill them, slow them or hurt them, and no
 * freezing damage gets through. A piglin or piglin brute wearing it is kept warm in the Overworld too, and so never
 * zombifies there, and it never despawns while wearing it; take it off again and it's back to how it was.
 */
public final class HeatingEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "heating"));
    /** On a piglin it made immune: whether the piglin was immune already, to put back when the chestplate comes off. */
    private static final String HEATED_TAG = FunkysEnchants.MODID + ":heated_was_immune";

    private static Method isImmuneToZombification;

    HeatingEffect() {}

    static boolean isHeated(LivingEntity entity) {
        return ModdedGear.netLevel(entity.getItemBySlot(EquipmentSlot.CHEST), KEY) > 0;
    }

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypeTags.IS_FREEZING) && isHeated(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || entity.level().isClientSide()) return;
        boolean piglin = entity instanceof AbstractPiglin;
        if (entity.getTicksFrozen() <= 0 && !piglin) return;
        boolean heated = isHeated(entity);
        // Never chilled: no frost on the screen, no slowness, no damage
        if (heated && entity.getTicksFrozen() > 0) entity.setTicksFrozen(0);
        if (piglin) keepWarm((AbstractPiglin) entity, heated);
    }

    /** A piglin given a Heating chestplate is worth keeping: it never despawns while it wears it. */
    @SubscribeEvent
    public void onDespawnCheck(MobDespawnEvent event) {
        if (event.getEntity() instanceof AbstractPiglin piglin && isHeated(piglin)) {
            event.setResult(MobDespawnEvent.Result.DENY);
        }
    }

    /** A heated piglin is immune to zombifying; once it isn't heated, it's put back as it was. */
    private static void keepWarm(AbstractPiglin piglin, boolean heated) {
        CompoundTag data = piglin.getPersistentData();
        boolean madeImmune = data.contains(HEATED_TAG);
        if (heated && !madeImmune) {
            data.putBoolean(HEATED_TAG, wasImmune(piglin));
            piglin.setImmuneToZombification(true);
        } else if (!heated && madeImmune) {
            piglin.setImmuneToZombification(data.getBoolean(HEATED_TAG));
            data.remove(HEATED_TAG);
        }
    }

    private static boolean wasImmune(AbstractPiglin piglin) {
        try {
            if (isImmuneToZombification == null) {
                isImmuneToZombification = ObfuscationReflectionHelper.findMethod(AbstractPiglin.class,
                        "isImmuneToZombification");
            }
            return (boolean) isImmuneToZombification.invoke(piglin);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
