package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.item.CursingPotionItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.List;

/**
 * Coating (swords): a potion carried onto the sword in the inventory with a right-click, as a bundle takes items,
 * coats it. Each melee hit then uses one up, even if the potion does nothing to the target, and puts the potion's effects on what it hit, for 5 seconds (instant
 * ones at once), until the coating's uses run out: 8 for a potion, 1 for a Potion of Cursing (which curses the gear of
 * a player it hits, or an armored pet's armor). Potions with nothing to put on what's hit (water, awkward, mundane,
 * thick) won't coat it, nor will one with an omen.
 */
public final class CoatingEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "coating"));
    /** Effects a coating can never carry: omens set off raids and trials, not anything a blade should pass on. */
    private static final List<Holder<MobEffect>> OMENS = List.of(MobEffects.BAD_OMEN, MobEffects.RAID_OMEN, MobEffects.TRIAL_OMEN);

    /** A sword's coating: the potion it was coated with (one of it), the hits it has left, and the hits it started with. */
    public record Coating(ItemStack potion, int uses, int maxUses) {
        public static final Codec<Coating> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemStack.CODEC.fieldOf("potion").forGetter(Coating::potion),
                Codec.INT.fieldOf("uses").forGetter(Coating::uses),
                // Coatings from before this was kept count what they have left as what they started with
                Codec.INT.optionalFieldOf("max_uses", 0).forGetter(Coating::maxUses)
        ).apply(instance, (potion, uses, max) -> new Coating(potion, uses, Math.max(max, uses))));
        public static final StreamCodec<RegistryFriendlyByteBuf, Coating> STREAM_CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Coating::potion,
                ByteBufCodecs.VAR_INT, Coating::uses,
                ByteBufCodecs.VAR_INT, Coating::maxUses,
                Coating::new);
    }

    /** Set while a coated hit's instant effects land, so the damage they do isn't taken for another coated hit. */
    private boolean applying;

    CoatingEffect() {}

    private static boolean isCursing(ItemStack stack) {
        return stack.is(FunkysEnchants.CURSING_POTION_ITEM.get()) || stack.is(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get());
    }

    /** Whether a sword can be coated with this: a Potion of Cursing, or a potion with effects and no omen among them. */
    public static boolean canCoat(ItemStack stack) {
        if (isCursing(stack)) return true;
        if (!stack.is(Items.POTION) && !stack.is(Items.SPLASH_POTION) && !stack.is(Items.LINGERING_POTION)) return false;
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!contents.hasEffects()) return false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (OMENS.stream().anyMatch(effect::is)) return false;
        }
        return true;
    }

    private static int usesOf(ItemStack potion) {
        return isCursing(potion) ? 1 : Math.max(1, FunkysConfig.TUNING_COATING_USES.get());
    }

    // ---------------------------------------------------------------- coating the sword

    /** A potion right-clicked onto a Coating sword in the inventory coats it, leaving an empty bottle. */
    @SubscribeEvent
    public void onStackedOnOther(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() != ClickAction.SECONDARY) return;
        ItemStack weapon = event.getStackedOnItem();
        ItemStack potion = event.getCarriedItem();
        if (!canCoat(potion) || ModdedGear.netLevel(weapon, KEY) <= 0) return;
        // Handled here, not swapped: the server coats it, and the client is sent the result
        event.setCanceled(true);
        Player player = event.getPlayer();
        if (player.level().isClientSide) return;

                int uses = usesOf(potion);
        weapon.set(FunkysEnchants.COATING.get(), new Coating(potion.copyWithCount(1), uses, uses));
        event.getSlot().setChanged();
        if (!player.hasInfiniteMaterials()) {
            ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
            potion.shrink(1);
            if (potion.isEmpty()) event.getCarriedSlotAccess().set(bottle);
            else if (!player.getInventory().add(bottle)) player.drop(bottle, false);
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1.0F, 1.0F);
        player.level().playSound(null, player.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.4F, 1.4F);
    }

    // ---------------------------------------------------------------- hitting with it

    /** A coated sword's melee hit puts its potion on what it hits and uses up one of the coating's uses, even if it had no effect. */
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity target = event.getEntity();
        if (applying || target.level().isClientSide) return;
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) return;
        if (!source.is(DamageTypes.PLAYER_ATTACK) && !source.is(DamageTypes.MOB_ATTACK)
                && !source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) return;
        if (source.is(DamageTypeTags.IS_PROJECTILE)) return;
        ItemStack weapon = attacker.getMainHandItem();
        Coating coating = weapon.get(FunkysEnchants.COATING.get());
        if (coating == null || coating.uses() <= 0 || ModdedGear.netLevel(weapon, KEY) <= 0) return;

        // The coating comes off on whatever is hit next, whether or not it does anything to it
        if (target.isAlive()) {
            applying = true;
            try {
                apply(coating.potion(), target, attacker);
            } finally {
                applying = false;
            }
        }
        int left = coating.uses() - 1;
        if (left <= 0) weapon.remove(FunkysEnchants.COATING.get());
        else weapon.set(FunkysEnchants.COATING.get(), new Coating(coating.potion(), left, coating.maxUses()));
    }

    /** Puts the coating on what was hit. Whether it took. */
    private static boolean apply(ItemStack potion, LivingEntity target, LivingEntity attacker) {
        if (isCursing(potion)) {
            // Curses go on gear: a player's, or an armored pet's armor. Anything else has none to take them
            if (target instanceof Player player) {
                CursingPotionItem.applyTo(player);
                return true;
            }
            if (target instanceof Mob pet && ArmoredPets.isArmoredPetType(pet)) {
                CursingPotionItem.applyTo(pet);
                return true;
            }
            return false;
        }
        int duration = Math.max(1, FunkysConfig.TUNING_COATING_DURATION.get());
        boolean any = false;
        for (MobEffectInstance effect : potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            MobEffect type = effect.getEffect().value();
            if (type.isInstantenous()) {
                type.applyInstantenousEffect(attacker, attacker, target, effect.getAmplifier(), 1.0);
                any = true;
            } else if (target.addEffect(new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(), false, true), attacker)) {
                any = true;
            }
        }
        return any;
    }

    /** A coated sword says what it's coated with, and how many hits it has left. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        Coating coating = event.getItemStack().get(FunkysEnchants.COATING.get());
        if (coating == null) return;
        event.getToolTip().add(1, Component.translatable("tooltip.funkysenchants.coating",
                coating.potion().getHoverName(), coating.uses(), coating.maxUses()).withStyle(ChatFormatting.DARK_AQUA));
    }
}
