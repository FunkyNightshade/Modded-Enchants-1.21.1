package net.funky_nightshade.funkysenchants;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AnimalArmorItem;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Pets whose body armor carries mods: wolves in wolf armor, and horses in horse armor. The wolf armor mods work
 * through here, so they apply to a horse's armor the same way.
 */
public final class ArmoredPets {
    /** How far a pet can be from its owner and still share the owner-linked mods (Mending, Sacrificial Pawn...). */
    public static final double RANGE = 32.0;

    private ArmoredPets() {}

    /** Wolves and horses: the pets that wear modded body armor. Donkeys, mules and llamas don't wear armor. */
    public static boolean isArmoredPetType(@Nullable Entity entity) {
        return entity instanceof Wolf || entity instanceof AbstractHorse;
    }

    /** The pet's body armor, or empty for anything that isn't a wolf or horse. */
    public static ItemStack armorOf(@Nullable Entity entity) {
        return isArmoredPetType(entity) ? ((Mob) entity).getBodyArmorItem() : ItemStack.EMPTY;
    }

    /** Horse armor of any material. It has no durability, unlike wolf armor. */
    public static boolean isWolfArmor(ItemStack stack) {
        return stack.getItem() instanceof AnimalArmorItem armor
                && armor.getBodyType() == AnimalArmorItem.BodyType.CANINE;
    }

    public static boolean isHorseArmor(ItemStack stack) {
        return stack.getItem() instanceof AnimalArmorItem armor
                && armor.getBodyType() == AnimalArmorItem.BodyType.EQUESTRIAN;
    }

    @Nullable
    public static UUID ownerId(Mob pet) {
        if (pet instanceof Wolf wolf) return wolf.getOwnerUUID();
        if (pet instanceof AbstractHorse horse && horse.isTamed()) return horse.getOwnerUUID();
        return null;
    }

    @Nullable
    public static Player owner(Mob pet) {
        UUID id = ownerId(pet);
        return id == null ? null : pet.level().getPlayerByUUID(id);
    }

    public static boolean isOwnedBy(Mob pet, Player player) {
        return player.getUUID().equals(ownerId(pet));
    }

    /** Living wolves and horses owned by this player within {@link #RANGE} blocks that wear armor, nearest first. */
    public static List<Mob> armoredPetsNear(Player owner) {
        return owner.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(RANGE),
                        pet -> isArmoredPetType(pet) && pet.isAlive() && isOwnedBy(pet, owner)
                                && !pet.getBodyArmorItem().isEmpty() && pet.distanceToSqr(owner) <= RANGE * RANGE)
                .stream()
                .sorted(Comparator.comparingDouble(pet -> pet.distanceToSqr(owner)))
                .toList();
    }
}
