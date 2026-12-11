package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The creature a Mob Essence mod was rolled as. Each one gives its wearer a positive and a negative trait,
 * active while the chestplate holding the mod is worn.
 */
public enum MobEssence implements StringRepresentable {
    PIGLIN("piglin", 0),
    SKELETON("skeleton", 0),
    ZOMBIE("zombie", 0),
    CHICKEN("chicken", 8),
    IRON_GOLEM("iron_golem", 40),
    PILLAGER("pillager", 0),
    CAT("cat", 10),
    COW("cow", 0),
    DOLPHIN("dolphin", 10),
    WITHER_SKELETON("wither_skeleton", 0),
    SPIDER("spider", 16),
    ENDERMAN("enderman", 0),
    WOLF("wolf", 10),
    GHAST("ghast", 10),
    STRIDER("strider", 0),
    WITCH("witch", 0),
    GUARDIAN("guardian", 0),
    SNIFFER("sniffer", 0),
    MOOSHROOM("mooshroom", 0),
    SQUID("squid", 0),
    FOX("fox", 14),
    SHULKER("shulker", 10),
    SILVERFISH("silverfish", 6);

    public static final ResourceKey<Enchantment> ENCHANTMENT = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "mob_essence"));

    public static final Codec<MobEssence> CODEC = StringRepresentable.fromEnum(MobEssence::values);
    public static final StreamCodec<ByteBuf, MobEssence> STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> values()[i], Enum::ordinal);

    private final String id;
    private final int maxHealth;

    MobEssence(String id, int maxHealth) {
        this.id = id;
        this.maxHealth = maxHealth;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public String id() {
        return id;
    }

    /** The wearer's max health, or 0 to leave it alone. */
    public int maxHealth() {
        return maxHealth;
    }

    public String translationKey() {
        return "mob_essence.funkysenchants." + id;
    }

    public boolean hasAbility() {
        return this == ENDERMAN || this == GHAST || this == GUARDIAN || this == SQUID || this == SILVERFISH;
    }

    /** Undead essences: Instant Damage heals and Instant Health hurts. */
    public boolean invertsHealAndHarm() {
        return this == SKELETON || this == ZOMBIE || this == WITHER_SKELETON;
    }

    public boolean burnsInSunlight() {
        return this == SKELETON || this == ZOMBIE;
    }

    /** Can only breathe in water, like a fish. */
    public boolean breathesWater() {
        return this == GUARDIAN || this == SQUID;
    }

    /**
     * Heals only through the food bar's natural regeneration, which these essences can only fill with their own
     * food (plus Instant Damage, for the undead). Potions and other healing are blocked.
     */
    public boolean healsOnlyFromDiet() {
        return this == SKELETON || this == ZOMBIE || this == WITHER_SKELETON || this == IRON_GOLEM;
    }

    /** Essences limited to a few specific foods rather than a broad group like meat. */
    public boolean hasSpecialDiet() {
        return switch (this) {
            case SKELETON, WITHER_SKELETON, ZOMBIE, IRON_GOLEM, DOLPHIN, GUARDIAN, STRIDER, MOOSHROOM, WITCH, ENDERMAN,
                 SHULKER, SILVERFISH -> true;
            default -> false;
        };
    }

    public boolean canEat(ItemStack food) {
        return switch (this) {
            case SKELETON, WITHER_SKELETON -> food.is(Items.BONE);
            case ZOMBIE -> food.is(Items.ROTTEN_FLESH);
            case IRON_GOLEM -> isIron(food);
            case CAT, WOLF -> isMeat(food);
            case FOX -> isMeat(food) || food.is(Items.SWEET_BERRIES) || food.is(Items.GLOW_BERRIES);
            case COW -> !isMeat(food) && !isEssenceOnlyFood(food);
            case DOLPHIN, GUARDIAN -> isRawFish(food);
            case STRIDER -> food.is(Items.CRIMSON_FUNGUS) || food.is(Items.WARPED_FUNGUS);
            case MOOSHROOM -> food.is(Items.MUSHROOM_STEW);
            case ENDERMAN -> food.is(Items.CHORUS_FRUIT) || food.is(Items.ENDER_PEARL);
            case SHULKER -> food.is(Items.CHORUS_FRUIT);
            case SILVERFISH -> isStone(food);
            case WITCH -> food.is(Items.GOLDEN_CARROT) || isWitchIngredient(food);
            default -> !isEssenceOnlyFood(food);
        };
    }

    /** The essence's own specific food, which fills the food bar as much as steak. Cats, wolves and foxes get raw meat and fish. */
    public boolean isDietFood(ItemStack food) {
        if (this == CAT || this == WOLF || this == FOX) return isRawMeat(food) || isRawFish(food);
        return hasSpecialDiet() && canEat(food);
    }

    /** Meat for the essences' diets, fish included, raw or cooked. */
    private static boolean isMeat(ItemStack stack) {
        return stack.is(ItemTags.MEAT) || stack.is(ItemTags.FISHES);
    }

    private static boolean isRawMeat(ItemStack stack) {
        return stack.is(Items.BEEF) || stack.is(Items.PORKCHOP) || stack.is(Items.CHICKEN)
                || stack.is(Items.MUTTON) || stack.is(Items.RABBIT);
    }

    /** Items made edible only so that some essences can eat them. */
    public static boolean isEssenceOnlyFood(ItemStack stack) {
        return stack.is(Items.BONE) || isIron(stack) || stack.is(Items.ENDER_PEARL)
                || stack.is(Items.CRIMSON_FUNGUS) || stack.is(Items.WARPED_FUNGUS) || isWitchIngredient(stack)
                || isStone(stack);
    }

    /** What an Iron Golem essence eats: ingots, plus nuggets and raw iron for less. */
    private static boolean isIron(ItemStack stack) {
        return stack.is(Items.IRON_INGOT) || stack.is(Items.IRON_NUGGET) || stack.is(Items.RAW_IRON);
    }

    /** Brewing ingredients a Witch essence eats, besides golden carrots. */
    public static final List<Item> WITCH_INGREDIENTS = List.of(Items.GLISTERING_MELON_SLICE,
            Items.FERMENTED_SPIDER_EYE, Items.RABBIT_FOOT, Items.PHANTOM_MEMBRANE, Items.NETHER_WART);

    /** The common stones a Silverfish essence eats, 1 hunger point each. */
    public static final List<Item> STONES = List.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE,
            Items.DEEPSLATE, Items.DIORITE, Items.ANDESITE, Items.GRANITE, Items.TUFF);

    public static boolean isStone(ItemStack stack) {
        return STONES.contains(stack.getItem());
    }

    private static boolean isWitchIngredient(ItemStack stack) {
        return WITCH_INGREDIENTS.contains(stack.getItem());
    }

    private static boolean isRawFish(ItemStack stack) {
        return stack.is(Items.COD) || stack.is(Items.SALMON)
                || stack.is(Items.TROPICAL_FISH) || stack.is(Items.PUFFERFISH);
    }

    /**
     * The essence a creature gives when killed by a player holding a blank Mob Essence, or null if it gives none
     * (switched off in the config included).
     */
    @Nullable
    public static MobEssence fromEntity(EntityType<?> type) {
        MobEssence essence = essenceOf(type);
        return essence != null && FunkysConfig.isEssenceEnabled(essence) ? essence : null;
    }

    @Nullable
    private static MobEssence essenceOf(EntityType<?> type) {
        if (type == EntityType.PIGLIN) return PIGLIN;
        if (type == EntityType.SKELETON) return SKELETON;
        if (type == EntityType.ZOMBIE) return ZOMBIE;
        if (type == EntityType.CHICKEN) return CHICKEN;
        if (type == EntityType.IRON_GOLEM) return IRON_GOLEM;
        if (type == EntityType.PILLAGER) return PILLAGER;
        if (type == EntityType.CAT) return CAT;
        if (type == EntityType.COW) return COW;
        if (type == EntityType.DOLPHIN) return DOLPHIN;
        if (type == EntityType.WITHER_SKELETON) return WITHER_SKELETON;
        if (type == EntityType.SPIDER) return SPIDER;
        if (type == EntityType.ENDERMAN) return ENDERMAN;
        if (type == EntityType.WOLF) return WOLF;
        if (type == EntityType.GHAST) return GHAST;
        if (type == EntityType.STRIDER) return STRIDER;
        if (type == EntityType.WITCH) return WITCH;
        if (type == EntityType.GUARDIAN) return GUARDIAN;
        if (type == EntityType.SNIFFER) return SNIFFER;
        if (type == EntityType.MOOSHROOM) return MOOSHROOM;
        if (type == EntityType.SQUID) return SQUID;
        if (type == EntityType.FOX) return FOX;
        if (type == EntityType.SHULKER) return SHULKER;
        if (type == EntityType.SILVERFISH) return SILVERFISH;
        return null;
    }

    /** A Mob Essence that hasn't captured a creature yet. It can't be installed until it has. */
    public static ItemStack createBlank() {
        ItemStack stack = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        stack.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(ENCHANTMENT, 1));
        return stack;
    }

    /** A captured essence's card title, "Zombie Essence", or null for anything else (blank ones included). */
    @Nullable
    public static net.minecraft.network.chat.Component cardTitle(ItemStack stack) {
        MobEssence essence = stack.get(FunkysEnchants.MOB_ESSENCE.get());
        if (essence == null) return null;
        return net.minecraft.network.chat.Component.translatable("item.funkysenchants.mob_essence",
                net.minecraft.network.chat.Component.translatable(essence.translationKey()));
    }

    /**
     * A captured essence's card describes its own traits, the same ones as its tooltip, in place of the generic
     * description; anything else (blank ones included) keeps the description it's given.
     */
    public static List<String> describe(ItemStack stack, List<String> description) {
        MobEssence essence = stack.get(FunkysEnchants.MOB_ESSENCE.get());
        if (essence == null) return description;
        List<String> lines = new java.util.ArrayList<>();
        lines.add("+ " + net.minecraft.network.chat.Component.translatable(essence.translationKey() + ".positive").getString());
        // Not every essence has a downside (Piglin has none)
        String negative = essence.translationKey() + ".negative";
        if (net.minecraft.locale.Language.getInstance().has(negative)) {
            lines.add("- " + net.minecraft.network.chat.Component.translatable(negative).getString());
        }
        return lines;
    }

    public static boolean isBlank(ItemStack stack) {
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        return mod != null && mod.enchantment().equals(ENCHANTMENT) && !stack.has(FunkysEnchants.MOB_ESSENCE.get());
    }

    /**
     * The essence installed in the entity's chestplate, if any and switched on in the config. Works on both sides
     * (the server config is synced to clients).
     */
    @Nullable
    public static MobEssence of(LivingEntity entity) {
        if (!(entity instanceof Player)) return null;
        ItemStack chestplate = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (chestplate.isEmpty()) return null;
        for (ItemStack mod : ModdedGear.installedMods(chestplate)) {
            MobEssence essence = mod.get(FunkysEnchants.MOB_ESSENCE.get());
            if (essence != null) return FunkysConfig.isEssenceEnabled(essence) ? essence : null;
        }
        return null;
    }

    public static boolean is(LivingEntity entity, MobEssence essence) {
        return of(entity) == essence;
    }
}
