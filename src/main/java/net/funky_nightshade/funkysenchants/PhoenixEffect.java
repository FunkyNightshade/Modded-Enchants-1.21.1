package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.event.AnvilUpdateEvent;

public final class PhoenixEffect {
    private static final ResourceKey<Enchantment> PHOENIX_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "phoenix")
    );


    PhoenixEffect() {}

    @SubscribeEvent
    public void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();
        boolean validInputs = (left.is(Items.TOTEM_OF_UNDYING) && isMod(right))
                || (right.is(Items.TOTEM_OF_UNDYING) && isMod(left));
        if (!validInputs) return;

        ItemStack result = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        result.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(PHOENIX_KEY, 1));
        event.setOutput(result);
        event.setCost(FunkysConfig.TUNING_PHOENIX_ANVIL_COST.get());
        event.setMaterialCost(1);
    }

    private static boolean isMod(ItemStack stack) {
        return stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) || stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || ModBooks.isModBook(stack);
    }

    public static boolean hasPhoenix(ItemStack chestplate) {
        return ModdedGear.modKeys(chestplate).contains(PHOENIX_KEY);
    }

    /** Called when an entity would die and a held totem didn't save it. Mirrors the vanilla totem. */
    public static boolean tryRevive(LivingEntity entity, DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        // Wolves wear it on their wolf armor, in the body slot
        if (!ModdedGear.consumeMod(entity.getItemBySlot(EquipmentSlot.CHEST), PHOENIX_KEY)
                && !ModdedGear.consumeMod(entity.getItemBySlot(EquipmentSlot.BODY), PHOENIX_KEY)) return false;

        revive(entity);
        return true;
    }

    private static void revive(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            player.awardStat(Stats.ITEM_USED.get(Items.TOTEM_OF_UNDYING), 1);
            CriteriaTriggers.USED_TOTEM.trigger(player, new ItemStack(Items.TOTEM_OF_UNDYING));
            player.gameEvent(GameEvent.ITEM_INTERACT_FINISH);
        }

        entity.setHealth(1.0F);
        entity.removeEffectsCuredBy(EffectCures.PROTECTED_BY_TOTEM);
        entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));
        entity.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
        entity.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));
        SacrificialPawnEffect.markRevived(entity);
        // Plays the totem animation, sound and particles on the client
        entity.level().broadcastEntityEvent(entity, (byte) 35);
    }
}
