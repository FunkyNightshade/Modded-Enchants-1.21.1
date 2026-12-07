package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A weapon carrying this curse can't damage what it's affiliated with: one randomly chosen kind of mob (or players),
 * or a whole group of them, like Undead or Netherborn. Not in melee, not with arrows or tridents it fires, and not
 * with its Spectral Slash.
 * <p>
 * Like a tainted mod's traits, the affiliation belongs to the mod item that carries the curse (a Curse of Affiliation
 * mod, or a tainted mod with it as a negative trait), not to the weapon. Moving that mod to another weapon brings
 * the same affiliation along. Both the mod and any weapon it's installed in show it in their tooltips.
 * <p>
 * Groups are entity type tags ({@code #funkysenchants:affiliation/<group>}), so other mods' mobs can be added to
 * them; a few also recognize mobs by what they are (any animal, anything undead, anything that flies), which covers
 * other mods' mobs on its own.
 */
public final class CurseOfAffiliationEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_affiliation")
    );
    // Stored in the mod item's custom data: an entity type's id, or a group as "#funkysenchants:affiliation/<group>"
    private static final String AFFILIATION_TAG = FunkysEnchants.MODID + ":affiliation";
    private static final String GROUP_PREFIX = "#";
    private static final int INVENTORY_CHECK_INTERVAL = 20;
    /** How often a curse lands on a whole group rather than one kind of mob. */
    private static final float GROUP_CHANCE = 0.5F;

    /** A group of creatures a weapon can be affiliated with as a whole. */
    private enum Group {
        NETHERBORN("netherborn", entity -> false),
        ENDBORN("endborn", entity -> false),
        ANIMALS("animals", entity -> entity instanceof Animal || entity instanceof WaterAnimal),
        SEABORN("seaborn", entity -> entity instanceof WaterAnimal),
        SKYBORN("skyborn", entity -> entity instanceof FlyingMob || entity instanceof FlyingAnimal),
        UNDEAD("undead", LivingEntity::isInvertedHealAndHarm),
        INTELLIGENT("intelligent", entity -> entity instanceof Player || entity instanceof AbstractVillager
                || entity instanceof AbstractIllager || entity instanceof AbstractPiglin),
        QUADRUPEDS("quadrupeds", entity -> false),
        BIPEDS("bipeds", entity -> false),
        // Monsters, but not the ones only provoked into fighting, which are neutral
        HOSTILE("hostile", entity -> entity instanceof Enemy && !isNeutral(entity)),
        // Neutral mobs: ones that only fight back when provoked (wolves, bees, endermen, iron golems...)
        NEUTRAL("neutral", entity -> entity instanceof NeutralMob),
        // Mobs that never fight: not monsters, not neutral
        PASSIVE("passive", entity -> entity instanceof Mob && !(entity instanceof Enemy) && !isNeutral(entity));

        final String id;
        final TagKey<EntityType<?>> tag;
        /** Mobs that count whether or not they're in the tag. */
        final Predicate<LivingEntity> also;

        Group(String id, Predicate<LivingEntity> also) {
            this.id = id;
            this.tag = TagKey.create(Registries.ENTITY_TYPE,
                    ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "affiliation/" + id));
            this.also = also;
        }

        String stored() {
            return GROUP_PREFIX + tag.location();
        }

        private static boolean isNeutral(LivingEntity entity) {
            return entity instanceof NeutralMob || entity.getType().is(NEUTRAL.tag);
        }

        @Nullable
        static Group fromStored(String stored) {
            for (Group group : values()) {
                if (group.stored().equals(stored)) return group;
            }
            return null;
        }
    }

    /** What a cursed mod can't harm: one kind of mob, or a group. */
    private sealed interface Affiliation permits Single, OfGroup {
        boolean covers(LivingEntity entity);

        Component name();

        String stored();
    }

    private record Single(EntityType<?> type) implements Affiliation {
        @Override
        public boolean covers(LivingEntity entity) {
            return entity.getType() == type;
        }

        @Override
        public Component name() {
            return type.getDescription();
        }

        @Override
        public String stored() {
            return EntityType.getKey(type).toString();
        }
    }

    private record OfGroup(Group group) implements Affiliation {
        @Override
        public boolean covers(LivingEntity entity) {
            return entity.getType().is(group.tag) || group.also.test(entity);
        }

        @Override
        public Component name() {
            return Component.translatable("affiliation.funkysenchants." + group.id);
        }

        @Override
        public String stored() {
            return group.stored();
        }
    }

    @Nullable
    private static List<Affiliation> candidates;

    CurseOfAffiliationEffect() {}

    /**
     * Gives a mod item its affiliation if it carries this curse and doesn't have one yet. New curse mods get theirs
     * when they're made (ModdedGear.curseMod), and the inventory check below catches mods that came from anywhere else.
     */
    public static void assignIfNeeded(ItemStack mod, RandomSource random) {
        assignIfNeeded(mod, random, Set.of());
    }

    /** As above, never picking one of {@code taken} (what the gear it's going on already can't harm). */
    private static void assignIfNeeded(ItemStack mod, RandomSource random, Set<Affiliation> taken) {
        if (!carriesCurse(mod) || affiliationOf(mod) != null) return;
        List<Affiliation> open = candidates().stream().filter(candidate -> !taken.contains(candidate)).toList();
        List<Affiliation> groups = open.stream().filter(candidate -> candidate instanceof OfGroup).toList();
        List<Affiliation> singles = open.stream().filter(candidate -> candidate instanceof Single).toList();
        // Half the time a group, half the time one kind of mob (whichever has any left, if one has run out)
        boolean group = singles.isEmpty() || !groups.isEmpty() && random.nextFloat() < GROUP_CHANCE;
        List<Affiliation> pool = group ? groups : singles;
        if (pool.isEmpty()) return;
        Affiliation chosen = pool.get(random.nextInt(pool.size()));
        CustomData.update(DataComponents.CUSTOM_DATA, mod, tag -> tag.putString(AFFILIATION_TAG, chosen.stored()));
    }

    // ---- up to MAX_PER_GEAR on one piece of gear, each different ----

    /** How many Curses of Affiliation one piece of gear can carry. */
    public static final int MAX_PER_GEAR = 3;

    public static boolean isCurse(ResourceKey<Enchantment> enchantment) {
        return CURSE_KEY.equals(enchantment);
    }

    /** Whether this gear has room for another Curse of Affiliation. */
    public static boolean hasRoomFor(ItemStack gear) {
        return carriersAmong(ModdedGear.installedMods(gear)) < MAX_PER_GEAR;
    }

    /**
     * Whether this mod can go in alongside {@code others} (the gear's other mods): anything not carrying the curse can;
     * one that does needs a free place among the {@link #MAX_PER_GEAR}, and can't share what it can't harm with one
     * already there.
     */
    public static boolean fitsAlongside(ItemStack mod, List<ItemStack> others) {
        if (!carriesCurse(mod)) return true;
        if (carriersAmong(others) >= MAX_PER_GEAR) return false;
        Affiliation own = affiliationOf(mod);
        return own == null || !affiliationsAmong(others).contains(own);
    }

    /** A new Curse of Affiliation mod for this gear, never matching one it already carries. */
    public static ItemStack curseModFor(ItemStack gear, RandomSource random) {
        ItemStack mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(CURSE_KEY, 1));
        assignIfNeeded(mod, random, affiliations(gear));
        return mod;
    }

    private static int carriersAmong(List<ItemStack> mods) {
        return (int) mods.stream().filter(CurseOfAffiliationEffect::carriesCurse).count();
    }

    private static Set<Affiliation> affiliationsAmong(List<ItemStack> mods) {
        Set<Affiliation> found = new LinkedHashSet<>();
        for (ItemStack mod : mods) {
            Affiliation affiliation = carriesCurse(mod) ? affiliationOf(mod) : null;
            if (affiliation != null) found.add(affiliation);
        }
        return found;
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
        if (affiliations(weapon).stream().anyMatch(affiliation -> affiliation.covers(victim))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<Affiliation> shown = new ArrayList<>(affiliations(stack));
        Affiliation own = carriesCurse(stack) ? affiliationOf(stack) : null;
        if (own != null && !shown.contains(own)) shown.add(own);
        for (Affiliation affiliation : shown) {
            event.getToolTip().add(Component.translatable("item.funkysenchants.curse_of_affiliation.affiliated",
                    affiliation.name()).withStyle(ChatFormatting.RED));
        }
    }

    /**
     * A Curse of Affiliation mod's card description, finished with what it can't harm ("Renders one unable to damage
     * Zombie.", "... damage Undead."), or "a random creature." for a mod not yet bound. Any other mod keeps
     * {@code description} as it is.
     */
    public static List<String> describe(ItemStack mod, List<String> description) {
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        if (enchantMod == null || !enchantMod.enchantment().equals(CURSE_KEY) || description.isEmpty()) {
            return description;
        }
        Affiliation affiliation = affiliationOf(mod);
        String target = affiliation != null ? affiliation.name().getString()
                : Component.translatable("affiliation.funkysenchants.random").getString();
        List<String> lines = new ArrayList<>(description);
        int last = lines.size() - 1;
        lines.set(last, lines.get(last) + target + ".");
        return lines;
    }

    /** True for a Curse of Affiliation mod, and for a tainted mod with it as a negative trait. */
    private static boolean carriesCurse(ItemStack mod) {
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        if (enchantMod != null && enchantMod.enchantment().equals(CURSE_KEY)) return true;
        TaintedMod tainted = mod.get(FunkysEnchants.TAINTED_MOD.get());
        return tainted != null && tainted.negativeTraits().stream().anyMatch(trait -> trait.enchantment().equals(CURSE_KEY));
    }

    @Nullable
    private static Affiliation affiliationOf(ItemStack mod) {
        CustomData data = mod.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(AFFILIATION_TAG)) return null;
        String stored = data.getUnsafe().getString(AFFILIATION_TAG);
        if (stored.startsWith(GROUP_PREFIX)) {
            Group group = Group.fromStored(stored);
            return group == null ? null : new OfGroup(group);
        }
        ResourceLocation id = ResourceLocation.tryParse(stored);
        if (id == null) return null;
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).<Affiliation>map(Single::new).orElse(null);
    }

    /** What this gear can't harm, one for each installed mod carrying the curse. */
    private static Set<Affiliation> affiliations(ItemStack gear) {
        return affiliationsAmong(ModdedGear.installedMods(gear));
    }

    // Installed mods are stored as copies inside the gear, so they're written back if any needed an affiliation
    private static void assignInstalled(ItemStack gear, RandomSource random) {
        if (!gear.has(FunkysEnchants.INSTALLED_MODS.get())) return;
        List<ItemStack> mods = ModdedGear.installedMods(gear);
        boolean changed = false;
        for (ItemStack mod : mods) {
            if (carriesCurse(mod) && affiliationOf(mod) == null) {
                // Never the same as another of the gear's curses
                assignIfNeeded(mod, random, affiliationsAmong(mods));
                changed = true;
            }
        }
        if (changed) gear.set(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(mods));
    }

    /**
     * Every kind of living thing, players included, except armor stands, and every group. A curse is a group
     * {@link #GROUP_CHANCE} of the time, otherwise one of the mobs, each equally likely within its half.
     */
    private static List<Affiliation> candidates() {
        if (candidates == null) {
            List<Affiliation> pool = new ArrayList<>();
            BuiltInRegistries.ENTITY_TYPE.stream()
                    .filter(type -> DefaultAttributes.hasSupplier(type) && type != EntityType.ARMOR_STAND)
                    .forEach(type -> pool.add(new Single(type)));
            for (Group group : Group.values()) pool.add(new OfGroup(group));
            candidates = List.copyOf(pool);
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
