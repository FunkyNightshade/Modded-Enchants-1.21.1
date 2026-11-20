package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A weapon carrying this curse can't damage one randomly chosen kind of mob, or players: not in melee, not with
 * arrows or tridents it fires, and not with its Spectral Slash.
 * <p>
 * Like a tainted mod's traits, the chosen mob belongs to the mod item that carries the curse (a Curse of Affiliation
 * mod, or a tainted mod with it as a negative trait), not to the weapon. Moving that mod to another weapon brings
 * the same mob along. Both the mod and any weapon it's installed in show the mob in their tooltips.
 */
public final class CurseOfAffiliationEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "curse_of_affiliation")
    );
    // Stored in the mod item's custom data as the entity type's id
    private static final String AFFILIATION_TAG = ModdedEnchants.MODID + ":affiliation";
    private static final int INVENTORY_CHECK_INTERVAL = 20;

    @Nullable
    private static List<EntityType<?>> candidates;

    CurseOfAffiliationEffect() {}

    /**
     * Gives a mod item its mob if it carries this curse and doesn't have one yet. New curse mods get theirs when
     * they're made (ModdedGear.curseMod), and the inventory check below catches mods that came from anywhere else.
     */
    public static void assignIfNeeded(ItemStack mod, RandomSource random) {
        if (!carriesCurse(mod) || affiliationOf(mod) != null) return;
        List<EntityType<?>> pool = candidates();
        if (pool.isEmpty()) return;
        EntityType<?> chosen = pool.get(random.nextInt(pool.size()));
        CustomData.update(DataComponents.CUSTOM_DATA, mod,
                tag -> tag.putString(AFFILIATION_TAG, EntityType.getKey(chosen).toString()));
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.tickCount % INVENTORY_CHECK_INTERVAL != 0) return;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            assignIfNeeded(stack, player.getRandom());
            assignInstalled(stack, player.getRandom());
        }
    }

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;

        ItemStack weapon = weaponFrom(event.getSource());
        if (weapon == null || weapon.isEmpty()) return;
        // Covers weapons that skipped the inventory check, like ones held by mobs
        assignInstalled(weapon, victim.getRandom());
        if (affiliations(weapon).contains(victim.getType())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        Set<EntityType<?>> types = new LinkedHashSet<>(affiliations(stack));
        EntityType<?> own = carriesCurse(stack) ? affiliationOf(stack) : null;
        if (own != null) types.add(own);
        for (EntityType<?> type : types) {
            event.getToolTip().add(Component.translatable("item.moddedenchants.curse_of_affiliation.affiliated",
                    type.getDescription()).withStyle(ChatFormatting.RED));
        }
    }

    /**
     * A Curse of Affiliation mod's card description, finished with the mob it's bound to ("Renders one unable to
     * damage Zombie."). Any other mod, or one not yet bound, keeps {@code description} as it is.
     */
    public static List<String> describe(ItemStack mod, List<String> description) {
        EnchantMod enchantMod = mod.get(ModdedEnchants.ENCHANT_MOD.get());
        if (enchantMod == null || !enchantMod.enchantment().equals(CURSE_KEY) || description.isEmpty()) {
            return description;
        }
        EntityType<?> type = affiliationOf(mod);
        if (type == null) return description;
        List<String> lines = new java.util.ArrayList<>(description);
        int last = lines.size() - 1;
        lines.set(last, lines.get(last) + type.getDescription().getString() + ".");
        return lines;
    }

    /** True for a Curse of Affiliation mod, and for a tainted mod with it as a negative trait. */
    private static boolean carriesCurse(ItemStack mod) {
        EnchantMod enchantMod = mod.get(ModdedEnchants.ENCHANT_MOD.get());
        if (enchantMod != null && enchantMod.enchantment().equals(CURSE_KEY)) return true;
        TaintedMod tainted = mod.get(ModdedEnchants.TAINTED_MOD.get());
        return tainted != null && tainted.negativeTraits().stream().anyMatch(trait -> trait.enchantment().equals(CURSE_KEY));
    }

    @Nullable
    private static EntityType<?> affiliationOf(ItemStack mod) {
        CustomData data = mod.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(AFFILIATION_TAG)) return null;
        ResourceLocation id = ResourceLocation.tryParse(data.getUnsafe().getString(AFFILIATION_TAG));
        return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
    }

    /** The mobs this gear can't harm, one for each installed mod carrying the curse. */
    private static Set<EntityType<?>> affiliations(ItemStack gear) {
        Set<EntityType<?>> types = new LinkedHashSet<>();
        for (ItemStack mod : ModdedGear.installedMods(gear)) {
            EntityType<?> type = carriesCurse(mod) ? affiliationOf(mod) : null;
            if (type != null) types.add(type);
        }
        return types;
    }

    // Installed mods are stored as copies inside the gear, so they're written back if any needed a mob
    private static void assignInstalled(ItemStack gear, RandomSource random) {
        if (!gear.has(ModdedEnchants.INSTALLED_MODS.get())) return;
        List<ItemStack> mods = ModdedGear.installedMods(gear);
        boolean changed = false;
        for (ItemStack mod : mods) {
            if (carriesCurse(mod) && affiliationOf(mod) == null) {
                assignIfNeeded(mod, random);
                changed = true;
            }
        }
        if (changed) gear.set(ModdedEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(mods));
    }

    /** Every kind of living thing, players included, except armor stands. Each is equally likely. */
    private static List<EntityType<?>> candidates() {
        if (candidates == null) {
            candidates = BuiltInRegistries.ENTITY_TYPE.stream()
                    .filter(type -> DefaultAttributes.hasSupplier(type) && type != EntityType.ARMOR_STAND)
                    .toList();
        }
        return candidates;
    }

    /** @return the weapon behind a hit (melee, a fired arrow or thrown trident, or a Spectral Slash), or null */
    @Nullable
    private static ItemStack weaponFrom(DamageSource source) {
        if (source.getDirectEntity() instanceof AbstractArrow projectile) return projectile.getWeaponItem();
        if (source.getDirectEntity() instanceof SpectralSlash slash) return slash.weapon();
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        return melee && source.getEntity() instanceof LivingEntity attacker
                && source.getDirectEntity() == attacker ? ModdedGear.attackGear(attacker) : null;
    }
}
