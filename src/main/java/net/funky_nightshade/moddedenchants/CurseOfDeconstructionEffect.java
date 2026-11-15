package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;

/**
 * Gear with this curse blows up when its owner throws it out: once the thrown item lands it sets off the same
 * tiny, block-safe explosion as an Explosive Arrows arrow, which takes 50 durability from it (destroying it if it
 * has 50 or less left). Deliberate throws count (Q, or
 * dropping it out of an inventory screen), and so does gear another curse makes you drop (Clumsiness, see
 * {@link #arm}), but not gear knocked loose by Disarming.
 */
public final class CurseOfDeconstructionEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "curse_of_deconstruction")
    );
    /** Saved on the item entity, so it still goes off after a reload. */
    private static final String ARMED_TAG = ModdedEnchants.MODID + ":deconstructing";
    /**
     * Goes off by this age even if it never lands (falling into the void, stuck on a wall), and before a thrown
     * item's 40-tick pickup delay runs out, so it can't be caught again.
     */
    private static final int FUSE_TICKS = 39;
    private static final int DURABILITY_COST = 50;
    // Blocks per tick: lands roughly 2-5 blocks away
    private static final double FLING_SPEED_MIN = 0.25;
    private static final double FLING_SPEED_MAX = 0.5;
    private static final double FLING_UPWARD = 0.45;

    CurseOfDeconstructionEffect() {}

    @SubscribeEvent
    public void onToss(ItemTossEvent event) {
        arm(event.getEntity());
    }

    /** Makes this dropped item blow up when it lands, if it carries the curse. For drops that aren't tosses. */
    public static void arm(@Nullable ItemEntity item) {
        if (item == null || item.level().isClientSide()
                || !ModdedGear.modKeys(item.getItem()).contains(CURSE_KEY)) return;
        item.getPersistentData().putBoolean(ARMED_TAG, true);
    }

    @SubscribeEvent
    public void onItemTicked(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(item.level() instanceof ServerLevel level)
                || item.isRemoved() || !item.getPersistentData().getBoolean(ARMED_TAG)) return;
        if (!item.onGround() && !item.isInWater() && !item.isInLava() && !item.horizontalCollision
                && item.getAge() < FUSE_TICKS) return;

        item.getPersistentData().remove(ARMED_TAG);
        Entity thrower = item.getOwner();
        level.explode(item, level.damageSources().explosion(item, thrower), ExplosiveArrowsEffect.SPARE_ITEMS,
                item.getX(), item.getY(), item.getZ(), ExplosiveArrowsEffect.EXPLOSION_POWER, false,
                Level.ExplosionInteraction.NONE);
        wear(level, item);
    }

    /**
     * Takes {@link #DURABILITY_COST} durability, set directly so Unbreaking can't reduce it. Gear without that much
     * left is destroyed, and drops its installed mods like any broken gear. Gear without durability is always
     * destroyed: of what the curse goes on, that's the compass, the carved pumpkin and the mob heads.
     */
    /** Throws the surviving item off in a random direction, up and away, like the blast knocked it loose. */
    private static void fling(ServerLevel level, ItemEntity item) {
        double angle = level.random.nextDouble() * Math.PI * 2.0;
        double speed = FLING_SPEED_MIN + level.random.nextDouble() * (FLING_SPEED_MAX - FLING_SPEED_MIN);
        item.setDeltaMovement(Math.cos(angle) * speed, FLING_UPWARD, Math.sin(angle) * speed);
        item.setOnGround(false);
        item.hurtMarked = true;
    }

    private static void wear(ServerLevel level, ItemEntity item) {
        ItemStack stack = item.getItem();
        if (stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() > DURABILITY_COST) {
            ItemStack worn = stack.copy();
            worn.setDamageValue(stack.getDamageValue() + DURABILITY_COST);
            item.setItem(worn);
            fling(level, item);
            return;
        }

        level.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.ITEM_BREAK, SoundSource.NEUTRAL,
                0.8F, 0.8F + level.random.nextFloat() * 0.4F);
        ModdedGear.dropInstalledMods(stack, item);
        item.discard();
    }
}
