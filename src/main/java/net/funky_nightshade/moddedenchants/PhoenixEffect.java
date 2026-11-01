package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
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
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.event.AnvilUpdateEvent;

import java.util.List;

public final class PhoenixEffect {
    private static final ResourceKey<Enchantment> PHOENIX_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "phoenix")
    );
    private static final int ANVIL_COST = 10;

    PhoenixEffect() {}

    @SubscribeEvent
    public void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();
        boolean validInputs = (left.is(Items.TOTEM_OF_UNDYING) && isMod(right))
                || (right.is(Items.TOTEM_OF_UNDYING) && isMod(left));
        if (!validInputs) return;

        ItemStack result = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());
        result.set(ModdedEnchants.ENCHANT_MOD.get(), new EnchantMod(PHOENIX_KEY, 1));
        event.setOutput(result);
        event.setCost(ANVIL_COST);
        event.setMaterialCost(1);
    }

    private static boolean isMod(ItemStack stack) {
        return stack.is(ModdedEnchants.ENCHANT_MOD_ITEM.get()) || stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get());
    }

    public static boolean hasPhoenix(ItemStack chestplate) {
        return ModdedGear.modKeys(chestplate).contains(PHOENIX_KEY);
    }

    /** Called when an entity would die and a held totem didn't save it. Mirrors the vanilla totem. */
    public static boolean tryRevive(LivingEntity entity, DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (!consumePhoenix(entity.getItemBySlot(EquipmentSlot.CHEST))) return false;

        revive(entity);
        return true;
    }

    private static boolean consumePhoenix(ItemStack chestplate) {
        List<ItemStack> mods = ModdedGear.installedMods(chestplate);
        for (int slot = 0; slot < mods.size(); slot++) {
            EnchantMod mod = mods.get(slot).get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod != null && mod.enchantment().equals(PHOENIX_KEY)) {
                mods.set(slot, ItemStack.EMPTY);
                chestplate.set(ModdedEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(mods));
                EnchantmentHelper.updateEnchantments(chestplate, mutable ->
                        mutable.removeIf(holder -> holder.is(PHOENIX_KEY)));
                return true;
            }
        }
        return false;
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
        // Plays the totem animation, sound and particles on the client
        entity.level().broadcastEntityEvent(entity, (byte) 35);
    }
}
