package net.funky_nightshade.funkysenchants;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The mod's settings: a server config (config/serverconfig/funkysenchants-server.toml in each world, synced to players
 * as they join), which mods like Configured can edit in game. It covers turning each mod on or off, where mods drop
 * and how often, cursing, the Remnant's trades, the tainted mod pool and each mod's main numbers.
 * <p>
 * Every value is read through a small wrapper that falls back to the built-in default while no config is loaded (on
 * the title screen, say), so nothing reads a config that isn't there.
 */
public final class FunkysConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static ModConfigSpec spec;
    /** Counts config loads and reloads, so parsed lists know when to parse again. */
    private static int version;

    private FunkysConfig() {}

    static boolean loaded() {
        return spec != null && spec.isLoaded();
    }

    /** Which load of the config this is; changes whenever it's loaded or edited. */
    static int version() {
        return version;
    }

    static void onConfigChanged(ModConfigEvent event) {
        if (event.getConfig().getSpec() != spec) return;
        if (!(event instanceof ModConfigEvent.Unloading) && loaded()) addNewBuiltInDrops();
        version++;
        refreshCreativeTabs();
    }

    /**
     * The creative tabs are filled once and kept until something they depend on changes; a mod switched on or off is
     * one of those, so they're filled again the next time the inventory opens.
     */
    private static void refreshCreativeTabs() {
        try {
            java.lang.reflect.Field cached = net.minecraft.world.item.CreativeModeTabs.class.getDeclaredField("CACHED_PARAMETERS");
            cached.setAccessible(true);
            cached.set(null, null);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Left as they are: they still catch up the next time they're rebuilt
        }
    }

    /**
     * Gives a config the built-in drops added since it was written: a saved list always wins over its default, so
     * without this an older config would never drop (or rank the rarity of) mods added later. Each built-in drop is
     * added to its tier once, then remembered in {@link #KNOWN_DROPS}, so one taken out of a tier on purpose stays out.
     */
    private static void addNewBuiltInDrops() {
        java.util.Set<String> known = new java.util.HashSet<>(KNOWN_DROPS.value.get());
        java.util.Set<String> nowKnown = new java.util.LinkedHashSet<>(known);
        boolean changed = false;
        for (L<ModDropTier.Drop> tier : List.of(COMMON_SOURCES, EPIC_SOURCES, LEGENDARY_SOURCES)) {
            List<String> entries = new ArrayList<>(tier.value.get());
            boolean tierChanged = false;
            for (String builtIn : tier.def) {
                nowKnown.add(builtIn);
                if (known.contains(builtIn)) continue;
                ModDropTier.Drop drop = tier.parse(builtIn);
                // Already there (written out in any form that means the same)?
                if (entries.stream().anyMatch(entry -> entry.trim().equals(builtIn)
                        || drop != null && drop.equals(tier.parse(entry)))) continue;
                entries.add(builtIn);
                tierChanged = true;
                FunkysEnchants.LOGGER.info("Config: added the new built-in drop \"{}\"", builtIn);
            }
            if (tierChanged) {
                tier.value.set(entries);
                changed = true;
            }
        }
        if (!nowKnown.equals(known)) {
            KNOWN_DROPS.value.set(new ArrayList<>(nowKnown));
            changed = true;
        }
        if (changed) spec.save();
    }

    // ---------------------------------------------------------------- value wrappers

    /** A decimal read as a float. With a toggle, it reads {@code off} while switched off. */
    public static final class F {
        private final ModConfigSpec.DoubleValue value;
        private final ModConfigSpec.BooleanValue enabled;
        private final float def;

        private F(ModConfigSpec.DoubleValue value, ModConfigSpec.BooleanValue enabled, double def) {
            this.value = value;
            this.enabled = enabled;
            this.def = (float) def;
        }

        public float get() {
            if (!loaded()) return def;
            if (enabled != null && !enabled.get()) return 0.0F;
            return value.get().floatValue();
        }
    }

    public static final class D {
        private final ModConfigSpec.DoubleValue value;
        private final ModConfigSpec.BooleanValue enabled;
        private final double def;

        private D(ModConfigSpec.DoubleValue value, ModConfigSpec.BooleanValue enabled, double def) {
            this.value = value;
            this.enabled = enabled;
            this.def = def;
        }

        public double get() {
            if (!loaded()) return def;
            if (enabled != null && !enabled.get()) return 0.0;
            return value.get();
        }
    }

    /** A whole number, or a time set in seconds and read in ticks. */
    public static final class I {
        private final ModConfigSpec.IntValue value;
        private final ModConfigSpec.DoubleValue seconds;
        private final ModConfigSpec.BooleanValue enabled;
        private final int def, off;

        private I(ModConfigSpec.IntValue value, ModConfigSpec.DoubleValue seconds, ModConfigSpec.BooleanValue enabled,
                  int def, int off) {
            this.value = value;
            this.seconds = seconds;
            this.enabled = enabled;
            this.def = def;
            this.off = off;
        }

        public int get() {
            if (!loaded()) return def;
            if (enabled != null && !enabled.get()) return off;
            return seconds != null ? (int) Math.round(seconds.get() * 20.0) : value.get();
        }
    }

    public static final class B {
        private final ModConfigSpec.BooleanValue value;
        private final boolean def;

        private B(ModConfigSpec.BooleanValue value, boolean def) {
            this.value = value;
            this.def = def;
        }

        public boolean get() {
            return loaded() ? value.get() : def;
        }
    }

    /** A list of text entries, parsed once per config load into {@code T}s; entries that don't parse are skipped. */
    public static final class L<T> {
        private final ModConfigSpec.ConfigValue<List<? extends String>> value;
        private final List<String> def;
        private final Function<String, T> parser;
        private List<T> parsed;
        private int parsedVersion = -1;
        private boolean parsedLoaded;

        private L(ModConfigSpec.ConfigValue<List<? extends String>> value, List<String> def, Function<String, T> parser) {
            this.value = value;
            this.def = def;
            this.parser = parser;
        }

        public List<T> get() {
            boolean isLoaded = loaded();
            if (parsed == null || parsedVersion != version || parsedLoaded != isLoaded) {
                List<T> result = new ArrayList<>();
                for (String entry : isLoaded ? value.get() : def) {
                    T item = parse(entry);
                    if (item != null) result.add(item);
                }
                parsed = List.copyOf(result);
                parsedVersion = version;
                parsedLoaded = isLoaded;
            }
            return parsed;
        }

        private T parse(String entry) {
            try {
                return parser.apply(entry.trim());
            } catch (RuntimeException e) {
                FunkysEnchants.LOGGER.warn("Skipping config entry \"{}\": {}", entry, e.getMessage());
                return null;
            }
        }
    }

    // ---------------------------------------------------------------- builders

    /** The sections gathered under the "Mods" category, so the mods' own settings sit together. */
    private static final java.util.Set<String> MOD_SECTIONS =
            java.util.Set.of("mod_drain", "drops", "mob_essences", "card_descriptions", "rarity", "tuning", "tainted");

    /**
     * A setting's place in the config. The mods' sections go under "mods": the on/off switches as "mods.on_off", the
     * rest by their own names ("tuning.x" is "mods.tuning.x").
     */
    private static List<String> path(String dotted) {
        List<String> path = new java.util.ArrayList<>(Arrays.asList(dotted.split("\\.")));
        if (path.get(0).equals("mods")) path.add(1, "on_off");
        else if (MOD_SECTIONS.contains(path.get(0))) path.add(0, "mods");
        return path;
    }

    /** "drops.x.chance" with a toggle puts "drops.x.enabled" beside it. */
    private static ModConfigSpec.BooleanValue toggle(String dotted, boolean toggled) {
        if (!toggled) return null;
        String section = dotted.substring(0, dotted.lastIndexOf('.'));
        return BUILDER.comment("Whether this happens at all").define(path(section + ".enabled"), true);
    }

    static F f(String dotted, double def, double min, double max, String comment, boolean toggled) {
        ModConfigSpec.BooleanValue enabled = toggle(dotted, toggled);
        return new F(BUILDER.comment(comment).defineInRange(path(dotted), def, min, max), enabled, def);
    }

    static D d(String dotted, double def, double min, double max, String comment, boolean toggled) {
        ModConfigSpec.BooleanValue enabled = toggle(dotted, toggled);
        return new D(BUILDER.comment(comment).defineInRange(path(dotted), def, min, max), enabled, def);
    }

    static I i(String dotted, int def, int min, int max, String comment, boolean toggled, int off) {
        ModConfigSpec.BooleanValue enabled = toggle(dotted, toggled);
        return new I(BUILDER.comment(comment).defineInRange(path(dotted), def, min, max), null, enabled, def, off);
    }

    /** A time in ticks, set in seconds. */
    static I ticks(String dotted, int defTicks, String comment) {
        return new I(null, BUILDER.comment(comment + ", in seconds").defineInRange(path(dotted), defTicks / 20.0, 0.0, 86400.0),
                null, defTicks, 0);
    }

    static B b(String dotted, boolean def, String comment) {
        return new B(BUILDER.comment(comment).define(path(dotted), def), def);
    }

    static <T> L<T> list(String dotted, List<String> def, String comment, Function<String, T> parser) {
        return new L<>(BUILDER.comment(comment).defineListAllowEmpty(path(dotted), def, () -> "",
                entry -> entry instanceof String), def, parser);
    }

    /** A list with its own title key, for one whose name another setting shares. */
    static <T> L<T> list(String dotted, String titleKey, List<String> def, String comment, Function<String, T> parser) {
        return new L<>(BUILDER.comment(comment).translation(FunkysEnchants.MODID + ".configuration." + titleKey)
                .defineListAllowEmpty(path(dotted), def, () -> "", entry -> entry instanceof String), def, parser);
    }

    static ResourceLocation id(String text) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        if (id == null) throw new IllegalArgumentException("not an id: " + text);
        return id;
    }

    // ---------------------------------------------------------------- mods on and off

    private static final List<String> MOD_IDS = List.of(
            "minecraft:aqua_affinity", "minecraft:bane_of_arthropods", "minecraft:binding_curse",
            "minecraft:blast_protection", "minecraft:breach", "minecraft:channeling", "minecraft:density",
            "minecraft:depth_strider", "minecraft:efficiency", "minecraft:feather_falling", "minecraft:fire_aspect",
            "minecraft:fire_protection", "minecraft:flame", "minecraft:fortune", "minecraft:frost_walker",
            "minecraft:impaling", "minecraft:infinity", "minecraft:knockback", "minecraft:looting",
            "minecraft:loyalty", "minecraft:luck_of_the_sea", "minecraft:lure", "minecraft:mending",
            "minecraft:multishot", "minecraft:piercing", "minecraft:power", "minecraft:projectile_protection",
            "minecraft:protection", "minecraft:punch", "minecraft:quick_charge", "minecraft:respiration",
            "minecraft:riptide", "minecraft:sharpness", "minecraft:silk_touch", "minecraft:smite",
            "minecraft:soul_speed", "minecraft:sweeping_edge", "minecraft:swift_sneak", "minecraft:thorns",
            "minecraft:unbreaking", "minecraft:vanishing_curse", "minecraft:wind_burst",

            "funkysenchants:afterburner", "funkysenchants:animal_husbandry", "funkysenchants:augmenting_protection", "funkysenchants:avian_flight", "funkysenchants:backstabber", "funkysenchants:berserkers_edge", "funkysenchants:blaze_chamber", "funkysenchants:brew_blaster",
            "funkysenchants:bridging", "funkysenchants:capacity", "funkysenchants:cat_aura", "funkysenchants:coating", "funkysenchants:conscription", "funkysenchants:containment", "funkysenchants:padded_helm",
            "funkysenchants:curse_of_affiliation", "funkysenchants:curse_of_buoyancy",
            "funkysenchants:curse_of_clumsiness", "funkysenchants:curse_of_deconstruction",
            "funkysenchants:curse_of_disorder", "funkysenchants:curse_of_disorientation", "funkysenchants:curse_of_duplication",
            "funkysenchants:curse_of_encumberment", "funkysenchants:curse_of_eviction", "funkysenchants:curse_of_gluttony",
            "funkysenchants:curse_of_hostility", "funkysenchants:curse_of_magnetism", "funkysenchants:defuser",
            "funkysenchants:destructive_sneak", "funkysenchants:deteriorating_aspect", "funkysenchants:disarming",
            "funkysenchants:dismemberment", "funkysenchants:draconic_overguard", "funkysenchants:endbound", "funkysenchants:ender_eyes",
            "funkysenchants:equine_tether", "funkysenchants:experience_distillation",
            "funkysenchants:experienced_hunter", "funkysenchants:explosive_arrows", "funkysenchants:gambler",
            "funkysenchants:heating", "funkysenchants:homing", "funkysenchants:icarus", "funkysenchants:ignition", "funkysenchants:imbibition",
            "funkysenchants:imprisoning_aspect", "funkysenchants:infecting_aspect", "funkysenchants:updraft", "funkysenchants:laundry_day",
            "funkysenchants:light_footed", "funkysenchants:lightning_aspect", "funkysenchants:live_reel", "funkysenchants:loyal_retriever",
            "funkysenchants:lucky_lure", "funkysenchants:mob_essence", "funkysenchants:neat_freak", "funkysenchants:overguard",
            "funkysenchants:phase", "funkysenchants:phoenix", "funkysenchants:protective_steed",
            "funkysenchants:reaping", "funkysenchants:reconstruction",
            "funkysenchants:residual_harm", "funkysenchants:resurrection", "funkysenchants:sacrificial_pawn", "funkysenchants:scaling_efficiency",
            "funkysenchants:seeking_deflection", "funkysenchants:shield_bash", "funkysenchants:shrapnel",
            "funkysenchants:spectral_slash", "funkysenchants:spectral_stride", "funkysenchants:spider_legs",
            "funkysenchants:spotter", "funkysenchants:stowing", "funkysenchants:suction", "funkysenchants:summoner",
            "funkysenchants:swift_reload", "funkysenchants:tracer", "funkysenchants:translation",
            "funkysenchants:tree_feller", "funkysenchants:velocity"
    );

    /** Each mod's on/off switch, by enchantment. */
    private static final Map<ResourceLocation, B> MOD_ENABLED = new LinkedHashMap<>();

    static {
        for (String mod : MOD_IDS) {
            ResourceLocation id = ResourceLocation.parse(mod);
            MOD_ENABLED.put(id, b("mods." + id.getNamespace() + "." + id.getPath(), true,
                    "Whether this mod exists. Switched off, it never drops or appears in any pool, can't be installed, "
                            + "and gear that already has it acts as if it didn't (it comes back if switched on again)"));
        }
        // Other mods' enchantments, each in a section named after its mod
        OtherModEnchantments.all().forEach((namespace, ids) -> {
            for (ResourceLocation id : ids) {
                if (MOD_ENABLED.containsKey(id)) continue;
                MOD_ENABLED.put(id, b("mods." + namespace + "." + OtherModEnchantments.configKey(id), true,
                        "Whether this mod exists. Switched off, it never drops or appears in any pool, can't be "
                                + "installed, and gear that already has it acts as if it didn't (it comes back if switched on again)"));
            }
        });
    }

    /** Whether a mod is switched on. An enchantment with no switch (one added after the game started) always is. */
    public static boolean isModEnabled(ResourceLocation enchantment) {
        B enabled = MOD_ENABLED.get(enchantment);
        return enabled == null || enabled.get();
    }

    public static boolean isModEnabled(ResourceKey<Enchantment> enchantment) {
        return isModEnabled(enchantment.location());
    }

    /**
     * Gear with a switched-off mod acts as if it didn't have it: every enchantment lookup through vanilla or NeoForge
     * reads it as 0. The enchantment stays on the item, so switching the mod back on brings it back.
     */
    static void onGetEnchantmentLevel(GetEnchantmentLevelEvent event) {
        if (!loaded()) return;
        ItemEnchantments.Mutable enchantments = event.getEnchantments();
        for (Holder<Enchantment> holder : List.copyOf(enchantments.keySet())) {
            if (holder.unwrapKey().isPresent() && !isModEnabled(holder.unwrapKey().get())) enchantments.set(holder, 0);
        }
    }

    static ResourceKey<Enchantment> enchantment(String text) {
        return ResourceKey.create(Registries.ENCHANTMENT, id(text));
    }

    // ---------------------------------------------------------------- each mod's point drain

    /**
     * Each mod's drain as its enchant_mods data file sets it, "<base> <per level>", for the ones that aren't the
     * default 8 and 2. Keep in step with the files: these are the config's defaults.
     */
    private static final Map<String, String> DRAIN_DEFAULTS = Map.ofEntries(
            Map.entry("minecraft:binding_curse", "5 0"), Map.entry("minecraft:flame", "12 2"), Map.entry("minecraft:frost_walker", "10 2"), Map.entry("minecraft:aqua_affinity", "12 2"), Map.entry("minecraft:projectile_protection", "10 2"), Map.entry("minecraft:fire_protection", "10 2"), Map.entry("minecraft:blast_protection", "10 2"), Map.entry("minecraft:protection", "14 2"), Map.entry("minecraft:channeling", "16 0"), Map.entry("minecraft:riptide", "8 4"), Map.entry("minecraft:loyalty", "8 4"), Map.entry("minecraft:multishot", "12 2"), Map.entry("minecraft:looting", "12 2"), Map.entry("minecraft:silk_touch", "16 0"), Map.entry("minecraft:efficiency", "12 2"), Map.entry("minecraft:fortune", "12 2"), Map.entry("minecraft:infinity", "16 2"), Map.entry("minecraft:power", "12 2"), Map.entry("minecraft:sharpness", "12 2"), Map.entry("minecraft:fire_aspect", "8 8"), Map.entry("minecraft:mending", "20 0"), Map.entry("minecraft:vanishing_curse", "5 0"),
            Map.entry("funkysenchants:afterburner", "20 0"), Map.entry("funkysenchants:animal_husbandry", "12 0"), Map.entry("funkysenchants:augmenting_protection", "18 2"), Map.entry("funkysenchants:avian_flight", "20 0"),
            Map.entry("funkysenchants:backstabber", "10 2"), Map.entry("funkysenchants:blaze_chamber", "12 0"), Map.entry("funkysenchants:brew_blaster", "12 0"), Map.entry("funkysenchants:bridging", "12 0"),
            Map.entry("funkysenchants:capacity", "8 2"), Map.entry("funkysenchants:cat_aura", "8 2"), Map.entry("funkysenchants:coating", "10 0"), Map.entry("funkysenchants:conscription", "12 0"), Map.entry("funkysenchants:containment", "20 0"), Map.entry("funkysenchants:padded_helm", "8 2"),
            Map.entry("funkysenchants:curse_of_affiliation", "5 0"), Map.entry("funkysenchants:curse_of_buoyancy", "5 0"),
            Map.entry("funkysenchants:curse_of_clumsiness", "5 0"), Map.entry("funkysenchants:curse_of_deconstruction", "5 0"),
            Map.entry("funkysenchants:curse_of_disorder", "5 0"), Map.entry("funkysenchants:curse_of_disorientation", "5 0"), Map.entry("funkysenchants:curse_of_duplication", "5 0"),
            Map.entry("funkysenchants:curse_of_encumberment", "5 0"), Map.entry("funkysenchants:curse_of_eviction", "5 0"), Map.entry("funkysenchants:curse_of_gluttony", "5 0"),
            Map.entry("funkysenchants:curse_of_hostility", "5 0"), Map.entry("funkysenchants:curse_of_magnetism", "5 0"),
            Map.entry("funkysenchants:defuser", "6 2"), Map.entry("funkysenchants:destructive_sneak", "10 5"),
            Map.entry("funkysenchants:deteriorating_aspect", "16 0"), Map.entry("funkysenchants:disarming", "8 4"),
            Map.entry("funkysenchants:dismemberment", "10 2"), Map.entry("funkysenchants:draconic_overguard", "12 2"),
            Map.entry("funkysenchants:endbound", "12 0"), Map.entry("funkysenchants:ender_eyes", "12 2"), Map.entry("funkysenchants:equine_tether", "20 0"),
            Map.entry("funkysenchants:experience_distillation", "20 0"), Map.entry("funkysenchants:experienced_hunter", "10 0"),
            Map.entry("funkysenchants:explosive_arrows", "12 0"), Map.entry("funkysenchants:gambler", "10 0"),
            Map.entry("funkysenchants:heating", "8 0"), Map.entry("funkysenchants:homing", "20 0"),
            Map.entry("funkysenchants:icarus", "16 0"), Map.entry("funkysenchants:ignition", "10 2"),
            Map.entry("funkysenchants:imbibition", "16 0"),
            Map.entry("funkysenchants:imprisoning_aspect", "4 4"), Map.entry("funkysenchants:infecting_aspect", "16 0"),
            Map.entry("funkysenchants:updraft", "12 0"), Map.entry("funkysenchants:laundry_day", "12 0"), Map.entry("funkysenchants:light_footed", "12 0"),
            Map.entry("funkysenchants:lightning_aspect", "8 8"), Map.entry("funkysenchants:live_reel", "10 0"), Map.entry("funkysenchants:loyal_retriever", "8 0"),
            Map.entry("funkysenchants:mob_essence", "20 0"), Map.entry("funkysenchants:neat_freak", "12 0"),
            Map.entry("funkysenchants:overguard", "8 2"), Map.entry("funkysenchants:phase", "8 2"),
            Map.entry("funkysenchants:phoenix", "18 0"), Map.entry("funkysenchants:protective_steed", "20 0"),
            Map.entry("funkysenchants:reaping", "16 0"),
            Map.entry("funkysenchants:reconstruction", "10 0"), Map.entry("funkysenchants:residual_harm", "10 0"),
            Map.entry("funkysenchants:resurrection", "25 0"), Map.entry("funkysenchants:sacrificial_pawn", "16 0"),
            Map.entry("funkysenchants:seeking_deflection", "8 4"), Map.entry("funkysenchants:shield_bash", "8 2"), Map.entry("funkysenchants:shrapnel", "8 2"),
            Map.entry("funkysenchants:spectral_slash", "12 4"), Map.entry("funkysenchants:spectral_stride", "8 2"),
            Map.entry("funkysenchants:spider_legs", "12 0"), Map.entry("funkysenchants:spotter", "20 0"),
            Map.entry("funkysenchants:stowing", "12 0"), Map.entry("funkysenchants:suction", "12 2"),
            Map.entry("funkysenchants:summoner", "20 0"),
            Map.entry("funkysenchants:swift_reload", "12 0"), Map.entry("funkysenchants:tracer", "16 0"),
            Map.entry("funkysenchants:translation", "16 2"), Map.entry("funkysenchants:tree_feller", "12 0"),
            Map.entry("funkysenchants:velocity", "8 2"), Map.entry("funkysenchants:berserkers_edge", "14 2"),
            Map.entry("funkysenchants:lucky_lure", "8 2"), Map.entry("funkysenchants:scaling_efficiency", "16 2"));

    /** A mod's configured drain: what level I costs, and what each level after adds. */
    private record Drain(I base, I perLevel) {}

    private static final Map<ResourceLocation, Drain> MOD_DRAIN = new LinkedHashMap<>();

    static {
        for (String mod : MOD_IDS) {
            ResourceLocation id = ResourceLocation.parse(mod);
            String[] defaults = DRAIN_DEFAULTS.getOrDefault(mod, "8 2").split(" ");
            String section = "mod_drain." + id.getNamespace() + "." + id.getPath();
            MOD_DRAIN.put(id, new Drain(
                    i(section + ".base", Integer.parseInt(defaults[0]), 0, 1000,
                            "Mod points the mod drains at level I", false, 0),
                    i(section + ".per_level", Integer.parseInt(defaults[1]), 0, 1000,
                            "Mod points each level after the first adds", false, 0)));
        }
        // Other mods' enchantments, each in a section named after its mod: 12, and 2 a level, or a curse's 5
        OtherModEnchantments.all().forEach((namespace, ids) -> {
            for (ResourceLocation id : ids) {
                if (MOD_DRAIN.containsKey(id)) continue;
                boolean curse = OtherModEnchantments.isCurse(id);
                String section = "mod_drain." + namespace + "." + OtherModEnchantments.configKey(id);
                MOD_DRAIN.put(id, new Drain(
                        i(section + ".base", curse ? 5 : 12, 0, 1000, "Mod points the mod drains at level I", false, 0),
                        i(section + ".per_level", curse ? 0 : 2, 0, 1000,
                                "Mod points each level after the first adds", false, 0)));
            }
        });
    }

    /** The drain of another mod's enchantment with no enchant_mods file of its own (a data pack's file wins). */
    private static final Drain OTHER_MODS_DRAIN = new Drain(
            i("mod_drain.other_mods.base", 12, 0, 1000,
                    "Mod points drained at level I by an enchantment with no entry of its own above (one a data pack adds), unless the data pack gives it a drain (its curses drain 5, like the built-in ones)", false, 0),
            i("mod_drain.other_mods.per_level", 2, 0, 1000,
                    "Mod points each level after the first adds, for an enchantment with no entry of its own above", false, 0));

    /** Settings for an enchantment with no enchant_mods file: the other-mods drain, or a curse's 5 like the built-in ones. */
    static ModSettings otherModDefaults(ResourceKey<Enchantment> key) {
        if (net.funky_nightshade.funkysenchants.block.entity.ModdedGear.isCurse(key)) {
            return new ModSettings(key, 0, 5, 0, List.of(), List.of(), List.of());
        }
        int base = loaded() ? OTHER_MODS_DRAIN.base().get() : 12;
        int perLevel = loaded() ? OTHER_MODS_DRAIN.perLevel().get() : 2;
        return new ModSettings(key, 0, base, perLevel, List.of(), List.of(), List.of());
    }

    /** A mod's settings with its configured drain; an enchantment with no entry (one a data pack adds) keeps its data file's. */
    static ModSettings withConfiguredDrain(ModSettings settings) {
        Drain drain = MOD_DRAIN.get(settings.enchantment().location());
        if (drain == null) return settings;
        int base = drain.base().get(), perLevel = drain.perLevel().get();
        if (base == settings.drain() && perLevel == settings.drainPerLevel()) return settings;
        return new ModSettings(settings.enchantment(), settings.maxLevel(), base, perLevel, settings.incompatible(),
                settings.description(), settings.overlays(), settings.bookDescription());
    }

    // ---------------------------------------------------------------- mob essences on and off

    /** Each Mob Essence's on/off switch. */
    private static final Map<MobEssence, B> ESSENCE_ENABLED = new java.util.EnumMap<>(MobEssence.class);

    static {
        for (MobEssence essence : MobEssence.values()) {
            ESSENCE_ENABLED.put(essence, b("mob_essences." + essence.id(), true,
                    "Whether a blank Mob Essence can capture this creature. Switched off, it can't, and essences that "
                            + "already hold it give none of its traits (they come back if switched on again)"));
        }
    }

    /** Whether a Mob Essence is switched on. */
    public static boolean isEssenceEnabled(MobEssence essence) {
        return ESSENCE_ENABLED.get(essence).get();
    }

    // ---------------------------------------------------------------- mod drops

    private static final String SOURCES_HELP = "Where this tier's mods come from, one source per entry: "
            + "\"<mob|loot> <where> <mod> [chance] [looting|no_looting]\". For mob, <where> is an "
            + "entity (\"husk\", or \"othermod:beast\" for another mod's); for loot it's part of a loot table path "
            + "(\"chests/simple_dungeon\" matches every table with that in its path). The chance is 0 to 1, and "
            + "without one it's the tier's chance, which Looting raises for mobs.";

    public static final F COMMON_CHANCE = f("drops.common.chance", 0.025, 0, 1,
            "Chance each common source outside chests and fishing (mobs, bartering) drops its mod, unless the source gives its own", false);
    public static final F COMMON_CHEST_CHANCE = f("drops.common.chest_chance", 0.15, 0, 1,
            "Chance each common source in a chest (any loot table under chests/) drops its mod, unless the source gives its own", false);
    public static final L<ModDropTier.Drop> COMMON_SOURCES = list("drops.common.sources",
            ModDropTier.configDefaults(new CommonMod()), SOURCES_HELP, ModDropTier::parseDrop);
    public static final F EPIC_CHANCE = f("drops.epic.chance", 0.015, 0, 1,
            "Chance each epic source outside chests and fishing (mobs, bartering) drops its mod, unless the source gives its own", false);
    public static final F EPIC_CHEST_CHANCE = f("drops.epic.chest_chance", 0.10, 0, 1,
            "Chance each epic source in a chest (any loot table under chests/) drops its mod, unless the source gives its own", false);
    public static final L<ModDropTier.Drop> EPIC_SOURCES = list("drops.epic.sources",
            ModDropTier.configDefaults(new EpicMod()), SOURCES_HELP, ModDropTier::parseDrop);
    public static final F LEGENDARY_CHANCE = f("drops.legendary.chance", 0.005, 0, 1,
            "Chance each legendary source outside chests and fishing (mobs, bartering) drops its mod, unless the source gives its own", false);
    public static final F LEGENDARY_CHEST_CHANCE = f("drops.legendary.chest_chance", 0.075, 0, 1,
            "Chance each legendary source in a chest (any loot table under chests/) drops its mod, unless the source gives its own", false);
    public static final L<ModDropTier.Drop> LEGENDARY_SOURCES = list("drops.legendary.sources",
            ModDropTier.configDefaults(new LegendaryMod()), SOURCES_HELP, ModDropTier::parseDrop);
    public static final F FISHING_COMMON_CHANCE = f("drops.fishing.common_chance", 0.008, 0, 1,
            "Chance each common source in fishing drops its mod with no luck, unless the source gives its own", false);
    public static final F FISHING_EPIC_CHANCE = f("drops.fishing.epic_chance", 0.006, 0, 1,
            "Chance each epic source in fishing drops its mod with no luck, unless the source gives its own", false);
    public static final F FISHING_LEGENDARY_CHANCE = f("drops.fishing.legendary_chance", 0.004, 0, 1,
            "Chance each legendary source in fishing drops its mod with no luck, unless the source gives its own", false);
    public static final B FISHING_LUCK_RAISES_CHANCE = b("drops.fishing.luck_raises_chance", true,
            "Whether luck (Luck of the Sea, the Luck effect) raises the fishing chances as it does vanilla treasure: "
                    + "x1.41 at luck 1, x1.84 at luck 2, x2.27 at luck 3. Bad luck lowers them the same way");
    /** Built-in drops this config has been given already (see {@link #addNewBuiltInDrops}). */
    private static final L<String> KNOWN_DROPS = list("drops.known_built_in", List.of(),
            "Built-in drops this config has already been given. When an update adds new ones they're added to their "
                    + "tier's sources once, then listed here, so any you remove stay removed. Best left alone.",
            text -> text);

    public static final L<ModDropTier.Drop> EXTRA_SOURCES = list("drops.extra.sources", List.of(),
            "More places mods drop, for any enchantment: vanilla ones, other mods' or this mod's own, in the same "
                    + "form as the tiers' drop sources. Any loot table works, so besides chests and mobs: "
                    + "\"loot gameplay/fishing othermod:frenzy 0.02\" (fishing), \"loot gameplay/piglin_bartering ...\", "
                    + "\"loot archaeology/ ...\", \"loot gameplay/cat_morning_gift ...\", \"mob zombie minecraft:smite\". "
                    + "Without a chance, a source uses the chance of the mod's rarity tier (see Mod Rarities; vanilla and "
                    + "this mod's mods that aren't listed there count as the other mods' default). Another mod's "
                    + "enchantment listed here no longer turns up in the fallback chests",
            ModDropTier::parseDrop);

    public static final L<String> FALLBACK_CHESTS = list("drops.fallback.chests",
            List.of("chests/end_city_treasure", "chests/nether_bridge", "chests/bastion_treasure",
                    "chests/ancient_city", "chests/stronghold_library", "chests/woodland_mansion"),
            "Loot tables (exact paths) that can hold a mod for another mod's enchantment, when they aren't all allowed", s -> s);

    public static final L<String> REMNANT_POOL_CHESTS = list("drops.remnant_pool.chests",
            List.of("chests/buried_treasure"),
            "Loot tables (exact paths) that draw from the Remnant's pool of mods: one roll per rarity, each at that "
                    + "rarity's chest chance (drops.<rarity>.chest_chance), for one mod of it. No tainted mods or relics",
            text -> text);
    public static final L<String> MOB_ESSENCE_CHESTS = list("drops.special.mob_essence.chests",
            List.of("chests/buried_treasure", "chests/end_city_treasure", "chests/bastion_", "chests/nether_bridge",
                    "chests/stronghold_"),
            "Loot tables that can hold blank Mob Essence (the start of a path: \"chests/bastion_\" is every bastion chest)",
            s -> s);
    public static final L<String> SPECTRAL_SLASH_CHESTS = list("drops.special.spectral_slash.chests",
            List.of("chests/end_city_treasure", "chests/nether_bridge"),
            "Loot tables (exact paths) that can hold Spectral Slash", s -> s);
    public static final L<String> CAPACITY_UPGRADE_BOSSES = list("drops.special.mod_capacity_upgrade.bosses",
            List.of("ender_dragon", "wither", "elder_guardian", "warden"),
            "Bosses (vanilla mob names) that can drop a Mod Capacity Upgrade", s -> s);

    /** A villager profession and a mod it can sell. */
    public record VillagerTrade(ResourceLocation profession, ResourceKey<Enchantment> mod) {}

    public static final L<VillagerTrade> VILLAGER_TRADES = list("drops.trades.villagers.mods", "villager_mods",
            List.of("leatherworker funkysenchants:light_footed", "shepherd funkysenchants:equine_tether",
                    "shepherd funkysenchants:protective_steed", "shepherd funkysenchants:loyal_retriever",
                    "librarian funkysenchants:sacrificial_pawn", "librarian funkysenchants:stowing",
                    "cleric funkysenchants:neat_freak", "cleric funkysenchants:experience_distillation",
                    "cleric funkysenchants:brew_blaster", "fisherman minecraft:lure",
                    "farmer funkysenchants:reaping", "mason funkysenchants:bridging",
                    "fletcher funkysenchants:residual_harm", "armorer minecraft:thorns",
                    "armorer minecraft:projectile_protection", "armorer funkysenchants:heating", "armorer funkysenchants:shrapnel",
                    "toolsmith minecraft:unbreaking", "toolsmith funkysenchants:tree_feller",
                    "weaponsmith funkysenchants:laundry_day", "weaponsmith funkysenchants:backstabber", "butcher funkysenchants:dismemberment"),
            "Mods villagers can sell: \"<profession> <mod>\"", s -> {
                String[] parts = s.split("\\s+");
                return new VillagerTrade(id(parts[0]), enchantment(parts[1]));
            });

    public static final B VILLAGERS_REMOVE_ENCHANTMENTS = b("drops.trades.villagers.remove_enchantments", true,
            "Whether villagers sell their enchanted gear plain. Off, they sell it enchanted, and the enchantments become "
                    + "bound mods like any other enchanted gear. Enchanted book trades are always removed, since this mod "
                    + "has no enchanted books");
    public static final F DROPS_TRADES_VILLAGERS_GEAR_MOD_CHANCE = f("drops.trades.villagers.gear_mod.chance", 0.1, 0, 1,
            "Chance gear a villager sells plain comes with one of its profession's mods (from the list above) that fits "
                    + "it, at level I and bound", true);

    public static final B DRAGON_GUARANTEED_TAINTED = b("drops.tainted.ender_dragon.guaranteed", true,
            "Whether each player at the fight is guaranteed one tainted mod from the Ender Dragon");

    public static final B BIND_FOUND_ENCHANTMENTS = b("gear.bind_found_enchantments", true,
            "Whether the enchantments on gear found already enchanted (loot, mobs, trades, commands) are installed as "
                    + "bound mods, which take an Unbinding Compound to take off. Curses are set apart below");
    public static final I MOD_SLOTS = i("gear.mod_slots", 6, 1, 10,
            "How many mod slots gear has. Lowering it hides the slots past the new count at the modding bench, but the "
                    + "mods in them stay installed and keep working (and show again if it's raised)", false, 0);
    public static final B BIND_FOUND_CURSES = b("gear.bind_found_curses", true,
            "Whether curses on found gear are bound: the ones it was found with, and the ones loot gear is cursed "
                    + "with. Off, they can be taken off at a modding bench like any mod. Potions of Cursing and cursed "
                    + "dragon fireballs always bind theirs");
    public static final B ALLOW_UNMODDABLE_ENCHANTED_ITEMS = b("gear.allow_unmoddable_enchanted_items", true,
            "Whether enchanted items that can't take mods (no durability, like an enchanted stick from a command or "
                    + "another mod's charm) are kept as they are. Off, they're deleted wherever they turn up: in "
                    + "inventories (outside creative), on the ground, on mobs and in villager trades");
    public static final B BOUND_MODS_BREAK_WITH_GEAR = b("gear.bound_mods_break_with_gear", true,
            "Whether the mods in bound slots are destroyed when their gear breaks. Off, they drop with the rest");
    public static final B LOOT_ENCHANTMENTS_WITHIN_MOD_POINTS = b("gear.loot_enchantments_within_mod_points", true,
            "Whether enchanted loot gear keeps within its mod points: an enchantment that won't fit drops a level at a "
                    + "time until it does, and comes off if even level 1 won't. Off, loot keeps every enchantment that "
                    + "finds a slot, at its level, even past its mod points");
    public static final B GRINDSTONE_KEEPS_BOUND_MODS = b("gear.grindstone_keeps_bound_mods", true,
            "Whether the grindstone leaves bound slots alone. Off, it grinds off bound mods too (except curses, as in "
                    + "vanilla) and unbinds their slots");
    public static final B TRANSMUTER_ENABLED = b("tainted_transmuter.enabled", true, "Whether the Tainted Transmuter exists. Switched off, it's left out of the creative menu and JEI, and one can't be placed or used");
    public static final I GRIND_XP_MIN_COMMON = i("tainted_transmuter.grind_experience.common.min", 10, 0, 100000, "Fewest experience points a tainted transmuter gives for grinding a common mod", false, 0);
    public static final I GRIND_XP_MAX_COMMON = i("tainted_transmuter.grind_experience.common.max", 15, 0, 100000, "Most experience points grinding a common mod gives", false, 0);
    public static final I GRIND_XP_MIN_EPIC = i("tainted_transmuter.grind_experience.epic.min", 20, 0, 100000, "Fewest experience points grinding an epic mod gives", false, 0);
    public static final I GRIND_XP_MAX_EPIC = i("tainted_transmuter.grind_experience.epic.max", 30, 0, 100000, "Most experience points grinding an epic mod gives", false, 0);
    public static final I GRIND_XP_MIN_LEGENDARY = i("tainted_transmuter.grind_experience.legendary.min", 40, 0, 100000, "Fewest experience points grinding a legendary mod gives", false, 0);
    public static final I GRIND_XP_MAX_LEGENDARY = i("tainted_transmuter.grind_experience.legendary.max", 50, 0, 100000, "Most experience points grinding a legendary mod gives", false, 0);
    public static final I GRIND_XP_MIN_CURSE = i("tainted_transmuter.grind_experience.curse.min", 10, 0, 100000, "Fewest experience points grinding a curse mod gives", false, 0);
    public static final I GRIND_XP_MAX_CURSE = i("tainted_transmuter.grind_experience.curse.max", 100, 0, 100000, "Most experience points grinding a curse mod gives", false, 0);
    public static final B BOUND_MODS_BLOCK_CRAFTING_REPAIR = b("gear.bound_mods_block_crafting_repair", true,
            "Whether gear with a bound mod can't be repaired by combining two in a crafting grid. Off, it can, and "
                    + "the result loses every mod, bound ones included, as it does unbound ones");

    // ---------------------------------------------------------------- vanilla enchanting

    public static final B ENCHANTING_TABLE_ENABLED = b("vanilla_enchanting.enchanting_table.enabled", false,
            "Whether enchanting tables can be placed and used. What they put on gear is installed as mods (in empty "
                    + "slots; anything that doesn't fit is lost). Books can't be enchanted, since this mod has no "
                    + "enchanted books");
    public static final B ENCHANTING_TABLE_BINDS = b("vanilla_enchanting.enchanting_table.bind_enchantments", true,
            "Whether the mods an enchanting table installs are bound, taking an Unbinding Compound to take off");
    public static final B MODS_AS_ENCHANTED_BOOKS = b("vanilla_enchanting.mods_as_enchanted_books", false,
            "Whether mods are vanilla enchanted books instead: every mod a player finds, is given, crafts or takes off "
                    + "gear is a book holding its one enchantment at its level, and the mod item is never seen. Books "
                    + "follow the mod rules: they install at a modding bench, level up at a Mod Infuser (or in an "
                    + "anvil, if Anvil Mod Upgrading is on), barter with Remnants and work in the anvil's mod recipes. "
                    + "Special mods and Mob Essences are books too, keeping everything they hold. Tainted mods stay "
                    + "tainted mods");
    public static final B BOOKS_IN_LOOT = b("vanilla_enchanting.enchanted_books_in_loot", false,
            "Whether vanilla's enchanted books stay in loot (chests, fishing, mob drops). Each comes as its mod: a book "
                    + "with mods as enchanted books on, the mod item otherwise. One with several enchantments stays "
                    + "that book while mods are books, and otherwise comes as a mod for each");
    public static final B LIBRARIAN_BOOK_TRADES = b("vanilla_enchanting.librarian_book_trades", false,
            "With mods as enchanted books on: whether librarians sell enchanted books, as in vanilla");
    public static final B BOOKS_ONTO_GEAR_IN_ANVIL = b("vanilla_enchanting.enchanted_books_onto_gear_in_anvil", false,
            "With mods as enchanted books on: whether a book can be put on gear in an anvil, as in vanilla. It's "
                    + "installed as a mod in the first free unbound slot, by the modding bench's rules (mod points, "
                    + "incompatibilities), for what vanilla would charge");
    public static final B MULTI_ENCHANTMENT_BOOKS_ONTO_GEAR = b("vanilla_enchanting.multi_enchantment_books_onto_gear",
            false, "With mods as enchanted books and books onto gear in the anvil on: whether a book holding several "
                    + "enchantments can be put on gear too. Each enchantment is installed as its own mod in a free "
                    + "unbound slot; if any of them won't fit, the book can't be used. Costs what each would on its own");
    public static final B ANVIL_MOD_UPGRADING = b("vanilla_enchanting.anvil_mod_upgrading", false,
            "Whether two identical mods combine in an anvil into one a level higher (up to the mod's max level), for "
                    + "the levels a Mod Infuser would charge. Tainted and curse mods can't be");

    // ---------------------------------------------------------------- mod infuser

    public static final B INFUSER_ENABLED = b("mod_infuser.enabled", true, "Whether the Mod Infuser exists. Switched off, it's left out of the creative menu and JEI, and one can't be placed or used");
    public static final B INFUSER_COST_IN_POINTS = b("mod_infuser.cost_in_experience_points", false,
            "Whether raising a mod a level at a Mod Infuser costs experience points instead of levels. Points cost the "
                    + "same whatever level the player is at; levels cost more points the higher the player is");
    public static final I INFUSER_MAX_UPGRADE_LEVELS = i("mod_infuser.max_upgrade_levels", 32, 1, 2147483647,
            "Levels the last upgrade (up to the mod's max level) costs, when paying in levels. Each upgrade before it "
                    + "costs half the one after (32, 16, 8...), never less than 1. Anvil mod upgrading charges these "
                    + "too, since anvils only take levels", false, 0);
    public static final I INFUSER_MAX_UPGRADE_POINTS = i("mod_infuser.max_upgrade_experience_points", 1000, 1, 2147483647,
            "Experience points the last upgrade (up to the mod's max level) costs, when paying in points. Each upgrade "
                    + "before it costs half the one after, never less than 1", false, 0);

    // ---------------------------------------------------------------- card descriptions

    public static final B PREFER_WRITTEN_DESCRIPTIONS = b("card_descriptions.prefer_this_mods_descriptions", false,
            "Mod cards show the enchantment's own book description by default (from Enchantment Descriptions, or one the "
                    + "enchantment's mod ships). Turn this on to show the descriptions this mod writes instead. Either way, "
                    + "a card with only one of the two shows that one");

    // ---------------------------------------------------------------- rarities

    /** A mod and the rarity the config gives it. */
    public record RarityOverride(ResourceKey<Enchantment> mod, ModRarity rarity) {}

    public static final L<RarityOverride> RARITIES = list("rarity.overrides",
            List.of("funkysenchants:mob_essence legendary", "funkysenchants:phoenix legendary",
                    "funkysenchants:resurrection legendary", "funkysenchants:icarus legendary",
                    "funkysenchants:sacrificial_pawn epic", "funkysenchants:reaping common",
                    "funkysenchants:light_footed common", "funkysenchants:tree_feller epic", "funkysenchants:stowing epic",
                    "funkysenchants:cat_aura epic", "funkysenchants:spectral_stride epic", "funkysenchants:ender_eyes epic",
                    "funkysenchants:laundry_day epic", "funkysenchants:dismemberment epic",
                    "funkysenchants:experience_distillation epic", "funkysenchants:brew_blaster epic"),
            "Rarities for single mods: \"<mod> <common|epic|legendary>\". This is how other mods' enchantments are "
                    + "ranked (\"othermod:frenzy legendary\"), and it overrides the rarity this mod's own mods get from "
                    + "their drops. Rarity sets a mod's look, how likely the Remnant is to hand it out, and for other "
                    + "mods' enchantments, how often structure chests hold it",
            text -> {
                String[] parts = text.split("\\s+");
                return new RarityOverride(enchantment(parts[0]), rarity(parts[1]));
            });
    private static final ModConfigSpec.ConfigValue<String> OTHER_MODS_RARITY_VALUE = BUILDER
            .comment("The rarity of other mods' enchantments not listed above: common, epic or legendary")
            .define(path("rarity.other_mods"), "epic", value -> {
                try {
                    rarity(String.valueOf(value));
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            });

    /** The configured rarity of other mods' enchantments that aren't listed. */
    public static ModRarity otherModsRarity() {
        return loaded() ? rarity(OTHER_MODS_RARITY_VALUE.get()) : ModRarity.EPIC;
    }

    /** The rarity the config lists this mod under, if it does. */
    @javax.annotation.Nullable
    public static ModRarity rarityOverride(ResourceKey<Enchantment> enchantment) {
        for (RarityOverride override : RARITIES.get()) {
            if (override.mod().equals(enchantment)) return override.rarity();
        }
        return null;
    }

    private static ModRarity rarity(String text) {
        return switch (text.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "common" -> ModRarity.COMMON;
            case "epic" -> ModRarity.EPIC;
            case "legendary" -> ModRarity.LEGENDARY;
            default -> throw new IllegalArgumentException("not common, epic or legendary: " + text);
        };
    }

    // ---------------------------------------------------------------- cursing

    public static final B CURSING_ITEMS_ENABLED = b("cursing.potions_and_arrows", true, "Whether Potions of Cursing, Splash Potions of Cursing and Cursing Arrows exist. Switched off, they're left out of the creative menu and JEI, witches and Remnants don't throw or drop them, none turn up in loot or can be brewed, a potion can't be drunk or thrown, and an arrow hits like a plain one");

    public static final F WITCH_CURSING_THROW_CHANCE = f("cursing.witch_potion_throws.chance", 0.10, 0, 1,
            "Chance a witch attacking a player throws a Potion of Cursing instead", true);
    public static final B REMNANT_HIT_CURSING_POTION = b("cursing.remnant.hit_throws_potion", true,
            "Whether a Remnant you hit throws down a Potion of Cursing");
    public static final B REMNANT_FAILED_CAPTURE_CURSES = b("cursing.remnant.failed_capture_curses", true,
            "Whether a Remnant that gets away from a capture splashes its captor with a Potion of Cursing");
    public static final B OTHER_MODS_CURSES = b("cursing.curses.include_other_mods", true,
            "Whether other mods' curses (anything in the #minecraft:curse tag) count as curses: curse cards, binding as "
                    + "curses do, and turning up from Potions of Cursing, cursing arrows, cursed fireballs and cursed loot");
    public static final L<ResourceLocation> EXCLUDED_CURSES = list("cursing.curses.excluded", List.of(),
            "Curses that Potions of Cursing, cursing arrows, cursed fireballs and cursed loot never pick, by id "
                    + "(\"minecraft:vanishing_curse\", \"othermod:some_curse\"). They still count as curses everywhere else",
            ResourceLocation::tryParse);

    // ---------------------------------------------------------------- the Remnant's trades

    public static final F REMNANT_COMMON_WEIGHT = f("remnant.weights.common", 0.025, 0, 1000,
            "How likely the Remnant is to hand out each common mod (weights are relative to each other)", false);
    public static final F REMNANT_EPIC_WEIGHT = f("remnant.weights.epic", 0.015, 0, 1000,
            "How likely the Remnant is to hand out each epic mod", false);
    public static final F REMNANT_LEGENDARY_WEIGHT = f("remnant.weights.legendary", 0.005, 0, 1000,
            "How likely the Remnant is to hand out each legendary mod", false);
    public static final F REMNANT_TAINTED_WEIGHT = f("remnant.weights.tainted", 0.005, 0, 1000,
            "How likely the Remnant is to hand out a tainted mod for any other mod", false);

    /** A mod and its own weight in the Remnant's pool. */
    public record ModWeight(ResourceKey<Enchantment> mod, float weight) {}

    public static final L<ModWeight> REMNANT_MOD_WEIGHTS = list("remnant.mod_weights", List.of(),
            "Weights for single mods, over their tier's: \"<mod> <weight>\" (0 keeps it out of the pool)", s -> {
                String[] parts = s.split("\\s+");
                return new ModWeight(enchantment(parts[0]), Float.parseFloat(parts[1]));
            });
    public static final L<ResourceKey<Enchantment>> REMNANT_EXCLUDED = list("remnant.excluded_mods",
            List.of("funkysenchants:icarus", "funkysenchants:phoenix", "funkysenchants:resurrection"),
            "Mods the Remnant never hands out", FunkysConfig::enchantment);

    public static final F REMNANT_DAY_SPAWN_CHANCE = f("remnant.spawning.daytime.chance", 0.05, 0, 1,
            "During the day, chance per player at each check that a Remnant spawns nearby (on the surface, in the Overworld)", true);
    public static final I REMNANT_DAY_SPAWN_INTERVAL = ticks("remnant.spawning.daytime.check_interval", 1200,
            "How often the daytime spawn chance is rolled");
    public static final F REMNANT_NIGHT_SPAWN_CHANCE = f("remnant.spawning.nighttime.chance", 1.0, 0, 1,
            "At night (and in the dark), the share of the normal monster spawner's Remnant spawns that are let through", true);

    // ---------------------------------------------------------------- the tainted mod pool

    public static final B TAINTED_ENABLED = b("tainted.enabled", true, "Whether tainted mods exist. Switched off, none drop or turn up anywhere (the dragon, loot, Remnants, wandering traders), they're left out of the creative menu and JEI, and none can be installed; ones already installed keep working");

    public static final L<TaintedModSettings.Target> TAINTED_TARGETS = list("tainted.targets",
            TaintedPoolDefaults.TARGETS,
            "What tainted mods can be for: \"<id> <item to check traits against> <item tag the mod fits>\"", s -> {
                String[] parts = s.split("\\s+");
                return new TaintedModSettings.Target(parts[0], id(parts[1]), id(parts[2]));
            });
    private static final String TRAITS_HELP = ": \"<enchantment> <min level>-<max level> <chance %>\", the chance "
            + "(0 to 100) being how often it's in the running for each tainted mod";
    public static final L<TaintedModSettings.TraitPoolEntry> TAINTED_POSITIVE = list("tainted.positive_traits",
            TaintedPoolDefaults.POSITIVE_TRAITS, "Traits a tainted mod can give" + TRAITS_HELP,
            FunkysConfig::parseTrait);
    public static final L<TaintedModSettings.TraitPoolEntry> TAINTED_NEGATIVE = list("tainted.negative_traits",
            TaintedPoolDefaults.NEGATIVE_TRAITS, "Traits a tainted mod can take away, curses included" + TRAITS_HELP,
            FunkysConfig::parseTrait);
    public static final I TAINTED_MAX_POSITIVE = i("tainted.max_positive_traits", 3, 1, 5,
            "Most positive traits a tainted mod rolls", false, 0);
    public static final I TAINTED_MAX_NEGATIVE = i("tainted.max_negative_traits", 2, 1, 5,
            "Most negative traits a tainted mod rolls", false, 0);

    private static TaintedModSettings.TraitPoolEntry parseTrait(String text) {
        String[] parts = text.split("\\s+");
        String[] levels = parts.length > 1 ? parts[1].split("-") : new String[] {"1"};
        int min = Integer.parseInt(levels[0]);
        int max = levels.length > 1 ? Integer.parseInt(levels[1]) : min;
        int chance = parts.length > 2 ? Integer.parseInt(parts[2]) : 100;
        return new TaintedModSettings.TraitPoolEntry(enchantment(parts[0]), min, max, chance);
    }

    // ---------------------------------------------------------------- each mod's numbers, drops and cursing

    public static final F DROPS_CONDITIONAL_VELOCITY_CHANCE = f("drops.conditional.velocity.chance", 0.1, 0, 1, "Chance a skeleton shot from far enough away drops Velocity", true);
    public static final D DROPS_CONDITIONAL_VELOCITY_MIN_DISTANCE = d("drops.conditional.velocity.min_distance", 50, 0, 4096, "How far the shot must be, in blocks", false);
    public static final F DROPS_CONDITIONAL_ENDER_EYES_CHANCE = f("drops.conditional.ender_eyes.chance", 0.3, 0, 1, "Chance an enderman killed by water drops Ender Eyes", true);
    public static final F DROPS_CONDITIONAL_DESTRUCTIVE_SNEAK_CHANCE = f("drops.conditional.destructive_sneak.chance", 0.05, 0, 1, "Chance a creeper killed by another creeper's explosion drops Destructive Sneak", true);
    public static final F DROPS_CONDITIONAL_CAT_AURA_CHANCE = f("drops.conditional.cat_aura.chance", 0.1, 0, 1, "Chance a cat or ocelot killed without noticing you drops Cat Aura", true);
    public static final F DROPS_CONDITIONAL_SPECTRAL_STRIDE_CHANCE = f("drops.conditional.spectral_stride.chance", 0.075, 0, 1, "Chance a phantom that burns to death at night drops Spectral Stride", true);
    public static final F DROPS_CONDITIONAL_EXPLOSIVE_ARROWS_CHANCE = f("drops.conditional.explosive_arrows.chance", 0.1, 0, 1, "Chance a mob killed by TNT a flaming arrow lit drops Explosive Arrows", true);
    public static final F DROPS_CONDITIONAL_IMBIBITION_CHANCE = f("drops.conditional.imbibition.chance", 0.1, 0, 1, "Chance a witch hurt by your thrown potion drops Imbibition", true);
    public static final F DROPS_CONDITIONAL_IMPRISONING_ASPECT_CHANCE = f("drops.conditional.imprisoning_aspect.chance", 0.05, 0, 1, "Chance a mob killed in a cobweb drops Imprisoning Aspect", true);
    public static final F DROPS_CONDITIONAL_LIGHTNING_ASPECT_CHANCE = f("drops.conditional.lightning_aspect.chance", 0.05, 0, 1, "Chance a mob struck by lightning drops Lightning Aspect", true);
    public static final F DROPS_CONDITIONAL_PHASE_CHANCE = f("drops.conditional.phase.chance", 0.1, 0, 1, "Chance a mob killed through a block drops Phase", true);
    public static final F DROPS_CONDITIONAL_FEATHER_FALLING_CHANCE = f("drops.conditional.feather_falling.chance", 0.1, 0, 1, "Chance a chicken a wolf kills while it's in the air drops Feather Falling", true);
    public static final F DROPS_CONDITIONAL_DEFUSER_CHANCE = f("drops.conditional.defuser.chance", 0.075, 0, 1, "Chance a creeper killed with little of its fuse left drops Defuser", true);
    public static final D DROPS_CONDITIONAL_DEFUSER_FUSE_LEFT = d("drops.conditional.defuser.fuse_left", 0.25, 0, 1, "Share of the fuse that may be left at most when it dies (0.25 = the last quarter)", false);
    public static final F DROPS_CONDITIONAL_PADDED_HELM_CHANCE = f("drops.conditional.padded_helm.chance", 0.15, 0, 1, "Chance a goat whose ram at a player missed drops Padded Helm when it dies", true);
    public static final F DROPS_CONDITIONAL_SHARPNESS_CHANCE = f("drops.conditional.sharpness.chance", 0.25, 0, 1, "Chance a zombified piglin that picked up a melee weapon a player dropped drops Sharpness when it dies", true);
    public static final F DROPS_CONDITIONAL_SHIELD_BASH_CHANCE = f("drops.conditional.shield_bash.chance", 0.15, 0, 1, "Chance a goat that has had a ram blocked by a player's shield drops Shield Bash when it dies", true);
    public static final F DROPS_CONDITIONAL_SOUL_SPEED_CHANCE = f("drops.conditional.soul_speed.chance", 0.075, 0, 1, "Chance a skeleton killed in the Nether drops Soul Speed (Looting raises it, as it does the tier drops)", true);
    public static final F DROPS_CONDITIONAL_TRACER_CHANCE = f("drops.conditional.tracer.chance", 0.1, 0, 1, "Chance any mob killed by a spectral arrow drops Tracer", true);
    public static final F DROPS_CONDITIONAL_RECONSTRUCTION_CHANCE = f("drops.conditional.reconstruction.chance", 0.1, 0, 1, "Chance an iron golem you repaired drops Reconstruction when you kill it", true);
    public static final F DROPS_CONDITIONAL_ANIMAL_HUSBANDRY_CHANCE = f("drops.conditional.animal_husbandry.chance", 0.01, 0, 1, "Chance breeding animals drops Animal Husbandry", true);
    public static final I DROPS_CONDITIONAL_EXPERIENCED_HUNTER_FIRST_KILL = i("drops.conditional.experienced_hunter.first_kill", 100, 0, 2147483647, "The kill count of a mob type that first drops Experienced Hunter (then every tenfold after)", true, 2147483647);
    public static final I DROPS_TRADES_WANDERING_TRADER_GAMBLER_PRICE = i("drops.trades.wandering_trader.gambler_price", 32, 0, 2147483647, "Emeralds the wandering trader asks for Gambler", true, -1);
    public static final I DROPS_TRADES_WANDERING_TRADER_SWEEPING_EDGE_PRICE = i("drops.trades.wandering_trader.sweeping_edge_price", 24, 0, 2147483647, "Emeralds the wandering trader asks for Sweeping Edge", true, -1);
    public static final F DROPS_TRADES_VILLAGERS_CHANCE = f("drops.trades.villagers.chance", 0.2, 0, 1, "Chance a villager reaching each level after novice offers one of its profession's mods", true);
    public static final I DROPS_TRADES_VILLAGERS_PRICE = i("drops.trades.villagers.price", 20, 0, 2147483647, "Emeralds a villager asks for a mod", false, 0);
    public static final I DROPS_TRADES_VILLAGERS_USES = i("drops.trades.villagers.uses", 1, 0, 2147483647, "How many times a mod trade can be used", false, 0);
    public static final I DROPS_TRADES_VILLAGERS_XP = i("drops.trades.villagers.xp", 10, 0, 2147483647, "Villager experience a mod trade gives", false, 0);
    public static final F DROPS_SPECIAL_MOB_ESSENCE_CHANCE = f("drops.special.mob_essence.chance", 0.075, 0, 1, "Chance a listed chest holds a blank Mob Essence", true);
    public static final F DROPS_SPECIAL_SPECTRAL_SLASH_CHANCE = f("drops.special.spectral_slash.chance", 0.05, 0, 1, "Chance a listed chest holds Spectral Slash", true);
    public static final F DROPS_SPECIAL_MOD_CAPACITY_UPGRADE_CHANCE = f("drops.special.mod_capacity_upgrade.chance", 0.333, 0, 1, "Chance a listed boss drops a Mod Capacity Upgrade", true);
    public static final F DROPS_SPECIAL_LUCKY_LURE_CHANCE = f("drops.special.lucky_lure.chance", 0.01, 0, 1, "Chance a catch with a Luck of the Sea III or higher rod is a Lucky Lure mod", true);
    public static final L<ResourceKey<Enchantment>> DROPS_SPECIAL_LUCK_ROD_MODS = list("drops.special.luck_of_the_sea_rod_mods",
            "luck_of_the_sea_rod_mods", List.of("minecraft:aqua_affinity", "minecraft:depth_strider", "minecraft:impaling", "minecraft:loyalty",
                    "minecraft:riptide", "minecraft:respiration"),
            "Mods a catch with a Luck of the Sea III or higher rod can also be, each at its rarity's chance (drops.common.chance, "
                    + "drops.epic.chance or drops.legendary.chance)", FunkysConfig::enchantment);
    public static final F DROPS_FALLBACK_CHANCE = f("drops.fallback.chance", 0.10, 0, 1, "Chance a chest holds a mod for another mod's enchantment that has no drop source of its own (each such mod equally likely)", true);
    public static final B DROPS_FALLBACK_EVERY_CHEST = b("drops.fallback.every_chest", true, "Whether every container's loot (any loot table under chests/, other mods' included) can hold one. Off, only the listed chests can");
    public static final F DROPS_LOOTING_BONUS_PER_LEVEL = f("drops.looting_bonus_per_level", 0.4, 0, 100000, "Share of a tier's chance each Looting level adds (0.4 = +40% of it per level)", false);
    public static final F DROPS_TAINTED_TRIAL_CHAMBERS_CHANCE = f("drops.tainted.trial_chambers.chance", 0.05, 0, 1, "Chance trial chamber loot (chests, vaults, pots) holds a tainted mod", true);
    public static final F DROPS_TAINTED_OMINOUS_VAULTS_CHANCE = f("drops.tainted.ominous_vaults.chance", 0.15, 0, 1, "Chance an ominous vault gives a tainted mod", true);
    public static final F DROPS_TAINTED_END_CITIES_CHANCE = f("drops.tainted.end_cities.chance", 0.1, 0, 1, "Chance an end city treasure chest holds a tainted mod", true);
    public static final F DROPS_TAINTED_NETHER_FORTRESSES_CHANCE = f("drops.tainted.nether_fortresses.chance", 0.05, 0, 1, "Chance a nether fortress chest holds a tainted mod", true);
    public static final F DROPS_TAINTED_WANDERING_TRADER_CHANCE = f("drops.tainted.wandering_trader.chance", 0.02, 0, 1, "Chance a wandering trader turns up selling a tainted mod (on top of its usual trades)", true);
    public static final I DROPS_TAINTED_WANDERING_TRADER_PRICE = i("drops.tainted.wandering_trader.price", 64, 1, 64, "Emeralds a wandering trader asks for a tainted mod", false, 0);
    public static final F DROPS_TAINTED_BASTIONS_CHANCE = f("drops.tainted.bastions.chance", 0.05, 0, 1, "Chance a bastion chest (any of them) holds a tainted mod", true);
    public static final F DROPS_TAINTED_ENDER_DRAGON_SECOND_CHANCE = f("drops.tainted.ender_dragon.second_chance", 0.5, 0, 1, "For each player at the fight, chance of a second tainted mod", false);
    public static final F DROPS_TAINTED_ENDER_DRAGON_THIRD_CHANCE = f("drops.tainted.ender_dragon.third_chance", 0.05, 0, 1, "For each player at the fight, chance of a third tainted mod", false);
    public static final D DROPS_TAINTED_ENDER_DRAGON_FIGHT_RANGE = d("drops.tainted.ender_dragon.fight_range", 192, 0, 4096, "How near the dragon a player must be when it dies to get rolls", false);
    public static final F CURSING_LOOT_GEAR_CHANCE = f("cursing.loot_gear.chance", 0.25, 0, 1, "Chance unenchanted gear found in loot arrives with a curse mod bound into it", true);
    public static final F CURSING_ENCHANTED_LOOT_GEAR_CHANCE = f("cursing.loot_gear.enchanted_chance", 0.25, 0, 1, "Chance enchanted gear found in loot arrives with a curse mod bound into it", true);
    public static final F CURSING_LOOT_GEAR_SECOND_CURSE_CHANCE = f("cursing.loot_gear.second_curse_chance", 0.05, 0, 1, "Of cursed loot gear, the chance of a second curse", false);
    public static final F CURSING_DRAGON_FIREBALLS_CHANCE = f("cursing.dragon_fireballs.chance", 0.3, 0, 1, "Chance an Ender Dragon fireball is a cursed one, which curses what it splashes", true);
    public static final F CURSING_WITCH_POTION_DROPS_CHANCE = f("cursing.witch_potion_drops.chance", 0.1, 0, 1, "Chance a witch drops a Potion of Cursing", true);
    public static final F TUNING_ANIMAL_HUSBANDRY_TWINS_CHANCE = f("tuning.animal_husbandry.twins_chance", 0.05, 0, 1, "Chance breeding gives twins", false);
    public static final I TUNING_ANIMAL_HUSBANDRY_TAMING_ROLLS = i("tuning.animal_husbandry.taming_rolls", 3, 0, 2147483647, "Tries each taming attempt gets", false, 0);
    public static final D TUNING_ANIMAL_HUSBANDRY_RADIUS = d("tuning.animal_husbandry.radius", 16, 0, 4096, "Radius around you animals are affected in", false);
    public static final F TUNING_AUGMENTING_PROTECTION_MAX_TOTAL_REDUCTION = f("tuning.augmenting_protection.max_total_reduction", 0.9, 0, 1, "Most damage it can take off, with everything else counted (0.9 = 90%)", false);
    public static final I TUNING_AUGMENTING_PROTECTION_STACK_DURATION = ticks("tuning.augmenting_protection.stack_duration", 300, "Time until a stack is lost: each new stack restarts it, and each time it runs out one stack goes and it starts again");
    public static final I TUNING_AUGMENTING_PROTECTION_STACK_DELAY = ticks("tuning.augmenting_protection.stack_delay", 60, "Least time between gaining stacks");
    public static final I TUNING_AVIAN_FLIGHT_COOLDOWN = ticks("tuning.avian_flight.cooldown", 60, "Least time between flaps");
    public static final F TUNING_AVIAN_FLIGHT_UPWARD_STRENGTH = f("tuning.avian_flight.upward_strength", 0.25, 0, 1, "How strong a flap is while looking straight up, next to a level one (0.25 = a quarter); it eases from full strength at level to this", false);
    public static final I TUNING_AVIAN_FLIGHT_FLAP_DURABILITY = i("tuning.avian_flight.flap_durability", 10, 0, 100000, "Durability each flap takes from the elytra (never past its last point)", false, 0);
    public static final F TUNING_BACKSTABBER_BONUS_PER_LEVEL = f("tuning.backstabber.bonus_per_level", 0.05, 0, 100000, "Damage bonus per level from behind (0.05 = +5%)", false);
    public static final I TUNING_BERSERKERS_EDGE_STACK_DURATION = ticks("tuning.berserkers_edge.stack_duration", 300, "Time until a stack is lost: each new stack restarts it, and each time it runs out one stack goes and it starts again");
    public static final I TUNING_LUCKY_LURE_STACK_DURATION = ticks("tuning.lucky_lure.stack_duration", 600, "Time until a stack is lost: each new stack restarts it, and each time it runs out one stack goes and it starts again");
    public static final I TUNING_SCALING_EFFICIENCY_STACK_DURATION = ticks("tuning.scaling_efficiency.stack_duration", 300, "Time until a stack is lost: each new stack restarts it, and each time it runs out one stack goes (streak stacks first) and it starts again");
    public static final D TUNING_CONSCRIPTION_GUARD_RADIUS = d("tuning.conscription.guard_radius", 16, 0, 4096, "Radius conscripts guard you in", false);
    public static final I TUNING_CONSCRIPTION_REEQUIP_DELAY = ticks("tuning.conscription.reequip_delay", 200, "How long a conscript won't pick back up gear it just swapped out");
    public static final D TUNING_CONSCRIPTION_FOLLOW_DISTANCE = d("tuning.conscription.follow_distance", 5, 0, 64, "How far away you get before a following conscript sets off after you", false);
    public static final D TUNING_CONSCRIPTION_STOP_DISTANCE = d("tuning.conscription.stop_distance", 2.5, 0, 64, "How close a following conscript comes before it stops", false);
    public static final D TUNING_CONSCRIPTION_CREEPER_DISTANCE = d("tuning.conscription.creeper_distance", 6, 0, 64, "How far conscripts keep from creepers", false);
    public static final B TUNING_CONSCRIPTION_RANGED_WEAPONS = b("tuning.conscription.ranged_weapons", true, "Whether conscripts can use bows and crossbows (if not, they drop the ones they hold)");
    public static final B TUNING_CONSCRIPTION_SHIELDS = b("tuning.conscription.shields", true, "Whether conscripts can use shields (if not, they drop the ones they hold)");
    public static final D TUNING_CONSCRIPTION_SHIELD_ARROW_RANGE = d("tuning.conscription.shield_arrow_range", 16, 0, 128, "How far away an arrow coming at a conscript makes it raise its shield", false);
    public static final D TUNING_CONSCRIPTION_SHIELD_AIM_RANGE = d("tuning.conscription.shield_aim_range", 24, 0, 128, "How far away someone aiming a bow or crossbow at a conscript makes it raise its shield", false);
    public static final D TUNING_CONSCRIPTION_SHIELD_MELEE_RANGE = d("tuning.conscription.shield_melee_range", 3.5, 0, 16, "How close something after a conscript comes before it raises its shield", false);
    public static final D TUNING_CONSCRIPTION_COMMAND_RANGE = d("tuning.conscription.command_range", 32, 0, 4096, "How far away you can command conscripts", false);
    public static final F TUNING_CURSE_OF_AFFILIATION_GROUP_CHANCE = f("tuning.curse_of_affiliation.group_chance", 0.5, 0, 1, "Chance it pulls in a group", false);
    public static final F TUNING_CURSE_OF_CLUMSINESS_DROP_CHANCE = f("tuning.curse_of_clumsiness.drop_chance", 0.2, 0, 1, "Chance you drop what you're holding", false);
    public static final I TUNING_CURSE_OF_DECONSTRUCTION_FUSE = ticks("tuning.curse_of_deconstruction.fuse", 39, "Fuse before the dropped gear blows apart (keep it under 2 seconds, or it can be picked back up first)");
    public static final I TUNING_CURSE_OF_DECONSTRUCTION_DURABILITY_COST = i("tuning.curse_of_deconstruction.durability_cost", 50, 0, 2147483647, "Durability it costs", false, 0);
    public static final I TUNING_CURSE_OF_DISORDER_MIN = ticks("tuning.curse_of_disorder.min_interval", 100, "Shortest time between a Curse of Disorder shulker box shuffling its items");
    public static final I TUNING_CURSE_OF_DISORDER_MAX = ticks("tuning.curse_of_disorder.max_interval", 300, "Longest time between a Curse of Disorder shulker box shuffling its items");
    public static final I TUNING_CURSE_OF_DISORIENTATION_COOLDOWN = ticks("tuning.curse_of_disorientation.cooldown", 60, "Least time between teleports from damage");
    public static final F TUNING_CURSE_OF_DUPLICATION_BASE_CHANCE = f("tuning.curse_of_duplication.base_chance", 0, 0, 1, "Chance a hit mob duplicates, before any for its missing health", false);
    public static final F TUNING_CURSE_OF_DUPLICATION_CHANCE_PER_STEP = f("tuning.curse_of_duplication.chance_per_step", 0.05, 0, 1, "Extra chance for every 10% of its health it's missing", false);
    public static final F TUNING_CURSE_OF_DUPLICATION_MAX_CHANCE = f("tuning.curse_of_duplication.max_chance", 0.5, 0, 1, "Highest chance", false);
    public static final I TUNING_CURSE_OF_DUPLICATION_LIFETIME = ticks("tuning.curse_of_duplication.lifetime", 600, "How long a duplicate lasts");
    public static final I TUNING_CURSE_OF_HOSTILITY_GOAT_RAM_COOLDOWN = ticks("tuning.curse_of_hostility.goat_ram_cooldown", 60, "Longest a goat waits between rams while a cursed player, wolf or horse is in sight (vanilla waits 30 seconds to 5 minutes)");
    public static final I TUNING_CURSE_OF_ENCUMBERMENT_SLOTS_PER_LEVEL = i("tuning.curse_of_encumberment.slots_per_level", 9, 0, 2147483647, "Inventory slots each level locks", false, 0);
    public static final F TUNING_CURSE_OF_GLUTTONY_EXHAUSTION_MULTIPLIER = f("tuning.curse_of_gluttony.exhaustion_multiplier", 2, 0, 100000, "How much faster you get hungry", false);
    public static final D TUNING_CURSE_OF_MAGNETISM_RANGE = d("tuning.curse_of_magnetism.range", 16, 0, 4096, "Range items are pulled from", false);
    public static final D TUNING_CURSE_OF_MAGNETISM_STRENGTH = d("tuning.curse_of_magnetism.strength", 12, 0, 100000, "Pull strength", false);
    public static final I TUNING_CURSE_OF_MAGNETISM_MAX_ITEMS = i("tuning.curse_of_magnetism.max_items", 128, 0, 2147483647, "Most items pulled at once", false, 0);
    public static final D TUNING_DEFUSER_CHANCE_PER_LEVEL = d("tuning.defuser.chance_per_level", 0.25, 0, 1, "Chance per level to defuse", false);
    public static final F TUNING_DESTRUCTIVE_SNEAK_EXPLOSION_RADIUS = f("tuning.destructive_sneak.explosion_radius", 3, 0, 100000, "Explosion power (a creeper's is 3)", false);
    public static final I TUNING_DESTRUCTIVE_SNEAK_DURABILITY_PER_LEVEL = i("tuning.destructive_sneak.durability_per_level", 100, 0, 2147483647, "Durability each explosion costs per level", false, 0);
    public static final I TUNING_DESTRUCTIVE_SNEAK_COOLDOWN = ticks("tuning.destructive_sneak.cooldown", 300, "Cooldown between explosions");
    public static final F TUNING_DETERIORATING_ASPECT_CHANCE = f("tuning.deteriorating_aspect.chance", 0.1, 0, 1, "Chance a hit with Deteriorating Aspect applies deterioration", false);
    public static final B TUNING_DETERIORATING_ASPECT_FROM_WITHER = b("tuning.deteriorating_aspect.from_wither", true, "Whether the Wither's skulls can give deterioration");
    public static final F TUNING_DETERIORATING_ASPECT_WITHER_SKULL_CHANCE = f("tuning.deteriorating_aspect.wither_skull_chance", 0.05, 0, 1, "Chance a Wither's skull applies deterioration", false);
    public static final F TUNING_DISMEMBERMENT_CHANCE_PER_LEVEL = f("tuning.dismemberment.chance_per_level", 0.05, 0, 1, "Chance per level to take a limb", false);
    public static final F TUNING_DRACONIC_OVERGUARD_HEALTH_PER_LEVEL = f("tuning.draconic_overguard.health_per_level", 4, 0, 100000, "Health the dragon hearts hold per level (2 = 1 heart)", false);
    public static final I TUNING_DRACONIC_OVERGUARD_DRAIN_INTERVAL = ticks("tuning.draconic_overguard.drain_interval", 25, "Time between drains while filling");
    public static final F TUNING_DRACONIC_OVERGUARD_DRAIN_AMOUNT = f("tuning.draconic_overguard.drain_amount", 1, 0, 100000, "Health each drain moves into the hearts", false);
    public static final I TUNING_DRACONIC_OVERGUARD_REFILL_DELAY = ticks("tuning.draconic_overguard.refill_delay", 300, "Time at full health, with the hearts used up, before they refill by themselves");
    public static final F TUNING_DRACONIC_OVERGUARD_DRAGON_BREATH_HEALTH = f("tuning.draconic_overguard.dragon_breath_health", 6, 0, 100000, "Health a bottle of Dragon's Breath puts straight into the hearts (2 = 1 heart)", false);
    public static final I TUNING_ENDBOUND_RETURN_TIME = ticks("tuning.endbound.return_time", 100, "Time before thrown or dropped Endbound gear teleports back to its owner, for an ender pearl");
    public static final I TUNING_EXPERIENCE_DISTILLATION_COMMON_XP = i("tuning.experience_distillation.common_xp", 1, 0, 2147483647, "Experience from common blocks", false, 0);
    public static final I TUNING_EXPERIENCE_DISTILLATION_RARE_XP = i("tuning.experience_distillation.rare_xp", 2, 0, 2147483647, "Experience from rare blocks", false, 0);
    public static final I TUNING_EXPERIENCED_HUNTER_FIRST_BONUS_PERCENT = i("tuning.experienced_hunter.first_bonus_percent", 25, 0, 2147483647, "Bonus XP percent at 10 kills, doubling every tenfold after", false, 0);
    public static final I TUNING_EXPERIENCED_HUNTER_DAMAGE_PERCENT_PER_TENFOLD = i("tuning.experienced_hunter.damage_percent_per_tenfold", 5, 0, 2147483647, "Bonus damage percent against a mob type for each tenfold of its kills (10, 100, 1000...)", false, 0);
    public static final F TUNING_EXPLOSIVE_ARROWS_EXPLOSION_POWER = f("tuning.explosive_arrows.explosion_power", 1, 0, 100000, "Explosion power", false);
    public static final F TUNING_EXPLOSIVE_ARROWS_KNOCKBACK_MULTIPLIER = f("tuning.explosive_arrows.knockback_multiplier", 0.3, 0, 100000, "Knockback multiplier", false);
    public static final F TUNING_GAMBLER_MULTIPLIER_STEP = f("tuning.gambler.multiplier_step", 0.25, 0, 100000, "Size of each damage multiplier step", false);
    public static final F TUNING_GAMBLER_MIN_MULTIPLIER = f("tuning.gambler.min_multiplier", -2.0, -100000, 100000, "Lowest damage multiplier a hit can roll (below 0, the hit heals for that much instead)", false);
    public static final F TUNING_GAMBLER_MAX_MULTIPLIER = f("tuning.gambler.max_multiplier", 3.0, -100000, 100000, "Highest damage multiplier a hit can roll", false);
    public static final D TUNING_SEEKING_DEFLECTION_CHANCE = d("tuning.seeking_deflection.chance_per_level", 0.25, 0, 1, "Chance per level that a blocked arrow is sent back at its shooter", false);
    public static final D TUNING_SEEKING_DEFLECTION_SPEED = d("tuning.seeking_deflection.speed", 1.5, 0.1, 3.8,
            "Average speed, in blocks per tick, an arrow flies back to its shooter at (a fully drawn bow shoots at about 3)",
            false);
    public static final I TUNING_SHIELD_BASH_DOUBLE_CLICK_WINDOW = i("tuning.shield_bash.double_click_window", 6, 1, 40, "Ticks the second raise of the shield has to come within to dash", false, 0);
    public static final D TUNING_SHIELD_BASH_DASH_LENGTH = d("tuning.shield_bash.dash_length_per_level", 2, 0, 64, "Blocks dashed per level", false);
    public static final D TUNING_SHIELD_BASH_DASH_SPEED = d("tuning.shield_bash.dash_speed", 1, 0.1, 3.8, "Average dash speed, in blocks per tick (faster is a flatter arc)", false);
    public static final I TUNING_SHIELD_BASH_SHIELD_COOLDOWN = i("tuning.shield_bash.shield_cooldown", 50, 0, 1200, "Ticks the shield can't be raised after a dash (an axe knocking it down is 100)", false, 0);
    public static final D TUNING_SHIELD_BASH_KNOCKBACK = d("tuning.shield_bash.knockback", 1, 0, 10, "Knockback given to the creature the dash runs into", false);
    public static final D TUNING_SHIELD_BASH_RECOIL = d("tuning.shield_bash.recoil", 0.4, 0, 4, "How hard the player bounces back off the creature they bash, in blocks per tick", false);
    public static final I TUNING_IGNITION_SECONDS = i("tuning.ignition.seconds_per_level", 4, 0, 600, "Seconds a shield with Ignition sets an attacker alight for, per level", false, 0);
    public static final D TUNING_SHIELD_THORNS_CHANCE = d("tuning.shield_thorns.chance_per_level", 0.15, 0, 1, "Chance per level that Thorns on a shield strikes back at a melee attacker or a bashed creature", false);
    public static final D TUNING_SHRAPNEL_CHANCE = d("tuning.shrapnel.chance_per_level", 0.25, 0, 1, "Chance per level that a blocked arrow bursts into shrapnel", false);
    public static final I TUNING_SHRAPNEL_PIECES = i("tuning.shrapnel.pieces", 8, 1, 64, "Pieces of debris each burst sprays", false, 0);
    public static final F TUNING_SHRAPNEL_DAMAGE_MULTIPLIER = f("tuning.shrapnel.damage_multiplier", 1, 0, 100, "All of a burst's debris together does the blocked arrow's damage times this, split evenly between the pieces", false);
    public static final D TUNING_SHRAPNEL_RANGE = d("tuning.shrapnel.range", 8, 1, 64, "How far the debris flies, in blocks", false);
    public static final D TUNING_SHRAPNEL_SPREAD = d("tuning.shrapnel.spread_degrees", 20, 0, 90, "How widely the debris scatters, in degrees", false);
    public static final D TUNING_VELOCITY_GRAVITY_REDUCTION = d("tuning.velocity.gravity_reduction", 0.15, 0, 0.2, "How much of gravity's pull Velocity takes off arrows and tridents, per level (0.15 = 15%, 75% at level V)", false);
    public static final D TUNING_HOMING_SEARCH_RADIUS = d("tuning.homing.search_radius", 32, 0, 4096, "Radius arrows look for targets in", false);
    public static final F TUNING_HORSE_COMPANIONS_KICK_DAMAGE = f("tuning.horse_companions.kick_damage", 6, 0, 100000, "Damage a horse's kick does", false);
    public static final I TUNING_HORSE_COMPANIONS_KICK_COOLDOWN = ticks("tuning.horse_companions.kick_cooldown", 20, "Time between kicks");
    public static final D TUNING_HORSE_COMPANIONS_TELEPORT_DISTANCE = d("tuning.horse_companions.teleport_distance", 12, 0, 4096, "Distance a horse teleports to you from", false);
    public static final D TUNING_HORSE_COMPANIONS_MAX_CHASE_DISTANCE = d("tuning.horse_companions.max_chase_distance", 24, 0, 4096, "How far a horse chases", false);
    public static final F TUNING_IMPRISONING_ASPECT_CHANCE = f("tuning.imprisoning_aspect.chance", 0.25, 0, 1, "Chance a hit imprisons", false);
    public static final I TUNING_IMPRISONING_ASPECT_BASE_DURATION = ticks("tuning.imprisoning_aspect.base_duration", 20, "Base imprisonment time");
    public static final F TUNING_LAUNDRY_DAY_CHANCE = f("tuning.laundry_day.chance", 0.1, 0, 1, "Chance a hit knocks a piece of armor off", false);
    public static final F TUNING_LIGHTNING_ASPECT_CHAIN_DAMAGE = f("tuning.lightning_aspect.chain_damage", 2, 0, 100000, "Damage each chained target takes", false);
    public static final D TUNING_LIGHTNING_ASPECT_CHAIN_RANGE = d("tuning.lightning_aspect.chain_range", 4, 0, 4096, "How far lightning chains", false);
    public static final I TUNING_LIGHTNING_ASPECT_JUMPS_PER_LEVEL = i("tuning.lightning_aspect.jumps_per_level", 1, 0, 100, "How many jumps the chain makes from the struck mob, per level", false, 0);
    public static final I TUNING_LIGHTNING_ASPECT_CHAIN_BRANCHES = i("tuning.lightning_aspect.chain_branches", 2, 0, 100, "How many new targets each struck mob branches out to", false, 0);
    public static final I TUNING_LIGHTNING_ASPECT_MAX_CHAINED = i("tuning.lightning_aspect.max_mobs_chained", 0, 0, 1000, "Most mobs one strike can chain to, not counting the one hit (0 for no limit beyond the jumps and branches)", false, 0);
    public static final D TUNING_LIVE_REEL_SQUID_CHANCE = d("tuning.live_reel.squid_chance", 0.05, 0, 1, "Chance a reeled-in fish is a squid instead (a glow squid at Y 30 and below)", false);
    public static final D TUNING_LIVE_REEL_DROWNED_CHANCE = d("tuning.live_reel.drowned_chance", 0.05, 0, 1, "Chance a junk catch is a drowned flung at you instead", false);
    public static final D TUNING_LIVE_REEL_PUFFED_CHANCE = d("tuning.live_reel.puffed_chance", 0.25, 0, 1, "Chance a reeled-in pufferfish comes up puffed", false);
    public static final D TUNING_LOYAL_RETRIEVER_SEARCH_RANGE = d("tuning.loyal_retriever.search_range", 16, 0, 4096, "Range a wolf fetches items from", false);
    public static final F TUNING_MOB_ESSENCE_DAMAGE_BONUS = f("tuning.mob_essence.damage_bonus", 1.1, 0, 100000, "Damage multiplier against the essence's mob", false);
    public static final F TUNING_MOB_ESSENCE_WITHER_CHANCE = f("tuning.mob_essence.wither_chance", 0.1, 0, 1, "Chance a hit withers (wither skeleton essence)", false);
    public static final F TUNING_MOB_ESSENCE_FIGHT_OR_FLIGHT_CHANCE = f("tuning.mob_essence.fight_or_flight_chance", 0.5, 0, 1, "Chance of fight or flight", false);
    public static final F TUNING_OVERGUARD_HEALTH_PER_LEVEL = f("tuning.overguard.health_per_level", 2, 0, 100000, "Health the overguard hearts hold per level (2 = 1 heart)", false);
    public static final D TUNING_PHASE_SPEED = d("tuning.phase.speed", 0.35, 0, 100000, "Speed arrows pass through blocks at", false);
    public static final I TUNING_PHOENIX_ANVIL_COST = i("tuning.phoenix.anvil_cost", 10, 0, 2147483647, "Levels it costs to reignite at an anvil", false, 0);
    public static final I TUNING_RECONSTRUCTION_CHECK_INTERVAL = ticks("tuning.reconstruction.check_interval", 200,
            "How often each damaged Reconstruction item can use one repair material");
    public static final F TUNING_RECONSTRUCTION_OWN_MATERIAL_REPAIR = f("tuning.reconstruction.own_material_repair", 0.25, 0, 1,
            "Share of max durability one of the gear's own repair material restores (diamonds for diamond gear, and modded gear's own material too). 0 turns this off", false);
    public static final L<ReconstructionEffect.Material> TUNING_RECONSTRUCTION_MATERIALS = list("tuning.reconstruction.materials",
            List.of("minecraft:bow minecraft:string 0.25",
                    "minecraft:crossbow minecraft:string 0.25",
                    "minecraft:fishing_rod minecraft:string 0.25",
                    "minecraft:trident minecraft:prismarine_shard 0.25",
                    "@minecraft:netherite_ingot minecraft:netherite_scrap 0.0625",
                    "@minecraft:iron_ingot minecraft:iron_nugget 0.0278", "@minecraft:gold_ingot minecraft:gold_nugget 0.0278"),
            "Extra repair materials, as \"gear material share\". Gear is an item id, #tag, or @item for anything that item "
                    + "repairs (\"@minecraft:netherite_ingot\" is all netherite gear, modded included). Material is an item id "
                    + "or #tag. Share is the part of max durability one restores (0.25 = a quarter). Works for modded items",
            ReconstructionEffect.Material::parse);
    public static final I TUNING_RESIDUAL_HARM_TRAIL_DURATION =ticks("tuning.residual_harm.trail_duration", 60, "How long the trail lasts");
    public static final F TUNING_RESIDUAL_HARM_DAMAGE = f("tuning.residual_harm.damage", 1, 0, 100000, "Damage touching the trail does", false);
    public static final I TUNING_SACRIFICIAL_PAWN_COOLDOWN = ticks("tuning.sacrificial_pawn.cooldown", 100, "Cooldown between sacrifices");
    public static final F TUNING_INFECTING_ASPECT_CHANCE = f("tuning.infecting_aspect.chance", 0.1, 0, 1, "Chance a hit with Infecting Aspect gives sepsis", false);
    public static final B TUNING_IMBIBITION_OMINOUS_BOTTLES = b("tuning.imbibition.drinks_ominous_bottles", true, "Whether Negative Imbibition drinks ominous bottles, giving Bad Omen (only when the player has no Bad, Raid or Trial Omen as strong already)");
    public static final B TUNING_INFECTING_ASPECT_FROM_ZOMBIES = b("tuning.infecting_aspect.from_zombies", true, "Whether zombie hits can give sepsis");
    public static final F TUNING_INFECTING_ASPECT_ZOMBIE_CHANCE = f("tuning.infecting_aspect.zombie_chance", 0.01, 0, 1, "Chance a zombie's hit gives sepsis", false);
    public static final F TUNING_INFECTING_ASPECT_POISONOUS_POTATO_CHANCE = f("tuning.infecting_aspect.poisonous_potato_chance", 0.1, 0, 1, "Chance eating a poisonous potato gives sepsis", false);
    public static final D TUNING_SPECTRAL_SLASH_RANGE_PER_LEVEL = d("tuning.spectral_slash.range_per_level", 5, 0, 4096, "Slash range per level", false);
    public static final I TUNING_SPECTRAL_STRIDE_STAMINA = ticks("tuning.spectral_stride.stamina", 200, "How long a full stamina bar lets you stand on the supports");
    public static final I TUNING_SPOTTER_LOCK_ON_TIME = ticks("tuning.spotter.lock_on_time", 78, "Time looking through a spyglass to lock on");
    public static final I TUNING_SPOTTER_MARK_DURATION = ticks("tuning.spotter.mark_duration", 100, "How long a mark lasts");
    public static final I TUNING_SPOTTER_RELOCK_DELAY = ticks("tuning.spotter.relock_delay", 60, "Wait after a mark before locking on again");
    public static final D TUNING_SPOTTER_RANGE = d("tuning.spotter.range", 60, 0, 4096, "How far you can lock on", false);
    public static final I TUNING_COATING_USES = i("tuning.coating.uses", 8, 1, 10000, "Hits a potion coating lasts (a Potion of Cursing's always lasts one)", false, 0);
    public static final I TUNING_COATING_DURATION = ticks("tuning.coating.duration", 100, "How long each effect a coated hit puts on its target lasts");
    public static final D TUNING_CONTAINMENT_RANGE = d("tuning.containment.range", 5, 0, 32, "Blocks a placed Containment shulker box reaches out to chain a creature from", false);
    public static final D TUNING_SUCTION_RANGE = d("tuning.suction.range_per_level", 5, 0, 64, "Blocks a placed Suction shulker box draws items in from, per level", false);
    public static final I TUNING_CURSE_OF_EVICTION_MIN = ticks("tuning.curse_of_eviction.min_interval", 100, "Shortest time between a Curse of Eviction shulker box throwing an item out");
    public static final I TUNING_CURSE_OF_EVICTION_MAX = ticks("tuning.curse_of_eviction.max_interval", 300, "Longest time between a Curse of Eviction shulker box throwing an item out");
    public static final I TUNING_SUMMONER_CHARGE_TIME = ticks("tuning.summoner.charge_time", 1200, "Time to recharge a summon");
    public static final I TUNING_SUMMONER_SUMMON_LIFETIME = ticks("tuning.summoner.summon_lifetime", 1200, "How long a summon lasts");
    public static final I TUNING_SUMMONER_COOLDOWN = ticks("tuning.summoner.cooldown", 600, "Cooldown after a summon");
    public static final I TUNING_SWIFT_RELOAD_MAX_STREAK = i("tuning.swift_reload.max_streak", 6, 0, 2147483647, "Longest reload streak", false, 0);

    public static final F TUNING_DISARMING_CHANCE_PER_LEVEL = f("tuning.disarming.chance_per_level", 0.05, 0, 1, "Chance per level that blocking a melee hit with the shield knocks the attacker's weapon out of their hand", false);

    // Negative tainted traits: what each one does once it outweighs the enchantment's positive levels
    public static final D NEG_LOYALTY_RANGE = d("tuning.negative_loyalty.range_per_level", 40, 0, 4096, "How far away negative Loyalty can still fling you to your trident, in blocks per level (40: 40 at level I, 80 at level II)", false);
    public static final D NEG_LOYALTY_RANGE_UNMODDED_CLIENT = d("tuning.negative_loyalty.range_unmodded_client", 40, 0, 4096, "The most it reaches for a player whose client doesn't have this mod, at any level", false);
    public static final D NEG_LOYALTY_SPEED_PER_LEVEL = d("tuning.negative_loyalty.speed_per_level", 0.25, 0, 4, "Flight speed added per level, in blocks per tick (the base is 0.5)", false);
    public static final F NEG_PIERCING_CHANCE = f("tuning.negative_piercing.glance_chance_per_level", 0.25, 0, 1, "Chance per level an arrow glances off what it hits", false);
    public static final F NEG_FORTUNE_CHANCE = f("tuning.negative_fortune.no_drops_chance_per_level", 0.25, 0, 1, "Chance per level a mined block drops nothing", false);
    public static final F NEG_LOOTING_CHANCE = f("tuning.negative_looting.no_loot_chance_per_level", 0.25, 0, 1, "Chance per level a kill drops no loot", false);
    public static final F NEG_MULTISHOT_CHANCE = f("tuning.negative_multishot.misfire_chance_per_level", 0.25, 0, 1, "Chance per level each crossbow arrow misfires and is wasted", false);
    public static final I NEG_QUICK_CHARGE_TIME = ticks("tuning.negative_quick_charge.added_time_per_level", 5, "Time added to a crossbow's charge per level");
    public static final F NEG_SWIFT_RELOAD_SLOWDOWN = f("tuning.negative_swift_reload.slowdown_per_level", 0.25, 0, 10, "How much longer each crossbow draw takes per level (0.25 = a quarter longer)", false);
    public static final I NEG_UNBREAKING_EXTRA = i("tuning.negative_unbreaking.extra_damage_per_level", 1, 0, 100, "Extra durability damage per level, as multiples of the normal damage", false, 0);
    public static final F NEG_MENDING_DAMAGE = f("tuning.negative_mending.damage_per_xp_per_level", 2, 0, 100, "Durability lost per experience point picked up, per level", false);
    public static final I NEG_INFINITY_ARROWS = i("tuning.negative_infinity.extra_arrows_per_level", 1, 0, 64, "Extra arrows used per shot, per level", false, 0);
    public static final F NEG_EFFICIENCY_SLOWDOWN = f("tuning.negative_efficiency.slowdown_per_level", 0.25, 0, 10, "Mining slowdown per level (speed is divided by 1 + this x level)", false);
    public static final F NEG_AQUA_AFFINITY_SLOWDOWN = f("tuning.negative_aqua_affinity.slowdown_per_level", 1, 0, 10, "Extra underwater mining slowdown per level (speed is divided by 1 + this x level)", false);
    public static final D NEG_RIPTIDE_STRENGTH = d("tuning.negative_riptide.strength", 1.5, 0, 10, "How hard level I throws you backwards", false);
    public static final D NEG_RIPTIDE_STRENGTH_PER_LEVEL = d("tuning.negative_riptide.strength_per_level", 0.75, 0, 10, "How much harder each level after the first throws you", false);
    public static final I NEG_LURE_WAIT = ticks("tuning.negative_lure.added_wait_per_level", 100, "Time added to the wait for a bite per level");
    public static final I NEG_LUCK_OF_THE_SEA_LUCK = i("tuning.negative_luck_of_the_sea.luck_lost_per_level", 1, 0, 100, "Fishing luck lost per level", false, 0);
    public static final F NEG_THORNS_CHANCE = f("tuning.negative_thorns.chance_per_level", 0.15, 0, 1, "Chance per level that hitting something hurts you", false);
    public static final I NEG_THORNS_MAX_DAMAGE = i("tuning.negative_thorns.max_damage", 4, 1, 100, "Most damage that does (it's 1 to this, in half hearts)", false, 0);
    public static final F NEG_PROTECTION_DAMAGE = f("tuning.negative_protection.damage_taken_per_level", 0.04, 0, 10, "Extra damage taken per level of negative Protection, or Fire, Blast or Projectile Protection against their own damage (0.04 = 4%)", false);
    public static final F NEG_FEATHER_FALLING_DAMAGE = f("tuning.negative_feather_falling.damage_taken_per_level", 0.12, 0, 10, "Extra fall damage taken per level (0.12 = 12%)", false);
    public static final F NEG_RESPIRATION_DAMAGE = f("tuning.negative_respiration.drowning_damage_per_level", 1, 0, 100, "Extra drowning damage per level, in half hearts", false);
    public static final I NEG_RESPIRATION_AIR = i("tuning.negative_respiration.air_lost_per_level", 1, 0, 300, "Extra air lost each tick underwater per level", false, 0);
    public static final D NEG_FROST_WALKER_SINK = d("tuning.negative_frost_walker.sink_per_level", 0.03, 0, 1, "How hard it drags you down in water per level (level I is 0.01 less; swimming up beats about 0.03)", false);
    public static final D NEG_DEPTH_STRIDER_SLOWDOWN = d("tuning.negative_depth_strider.slowdown_per_level", 0.25, 0, 10, "Underwater slowdown per level (speed is divided by 1 + this x level)", false);
    public static final D NEG_SWIFT_SNEAK_SLOWDOWN = d("tuning.negative_swift_sneak.slowdown_per_level", 0.25, 0, 0.9, "Sneaking speed lost per level (0.25 = a quarter, at most 90% in all)", false);
    public static final D NEG_SOUL_SPEED_SLOWDOWN = d("tuning.negative_soul_speed.slowdown_per_level", 0.2, 0, 0.9, "Speed lost on soul sand and soul soil per level (at most 90% in all)", false);
    public static final F NEG_SHARPNESS_DAMAGE = f("tuning.negative_sharpness.damage_lost_per_level", 0.5, 0, 100, "Melee damage lost per level, in half hearts", false);
    public static final F NEG_POWER_DAMAGE = f("tuning.negative_power.damage_lost_per_level", 0.5, 0, 100, "Arrow damage lost per level, in half hearts", false);
    public static final F NEG_SMITE_DAMAGE = f("tuning.negative_smite.damage_lost_per_level", 2.5, 0, 100, "Damage to undead lost per level, in half hearts", false);
    public static final F NEG_BANE_DAMAGE = f("tuning.negative_bane_of_arthropods.damage_lost_per_level", 2.5, 0, 100, "Damage to arthropods lost per level, in half hearts", false);
    public static final F NEG_IMPALING_DAMAGE = f("tuning.negative_impaling.damage_lost_per_level", 2.5, 0, 100, "Damage to aquatic mobs lost per level, in half hearts", false);
    public static final I NEG_FIRE_ASPECT_RESISTANCE = ticks("tuning.negative_fire_aspect.fire_resistance_per_level", 200, "Fire Resistance given to what you hit, per level");
    public static final I NEG_FLAME_RESISTANCE = ticks("tuning.negative_flame.fire_resistance_per_level", 200, "Fire Resistance given to what your arrows hit, per level");
    public static final F NEG_KNOCKBACK_PULL = f("tuning.negative_knockback.pull_per_level", 0.5, 0, 10, "How hard a hit pulls its target toward you per level, for negative Knockback and negative Punch (Knockback pushes 0.5)", false);
    public static final F NEG_BREACH_ARMOR = f("tuning.negative_breach.armor_bonus_per_level", 0.15, 0, 10, "How much better the target's armor works against you per level (0.15 = 15%)", false);
    public static final F NEG_DENSITY_DAMAGE = f("tuning.negative_density.damage_lost_per_block_per_level", 0.5, 0, 10, "Smash damage lost per block fallen per level", false);
    public static final I TUNING_TREE_FELLER_MAX_LOGS = i("tuning.tree_feller.max_logs", 512, 0, 2147483647, "Most logs felled at once", false, 0);
    public static final D TUNING_WOLF_ARMOR_RANGE = d("tuning.wolf_armor.range", 32, 0, 4096, "Range wolf armor mods work in around the owner", false);
    public static final F TUNING_WOLF_ARMOR_PROTECTION_PER_LEVEL = f("tuning.wolf_armor.protection_per_level", 0.04, 0, 100000, "Protection per level", false);

    // Relics: the beam puzzles
    public static final B RELICS_ENABLED = b("relics.enabled", true, "Whether relics exist. Switched off, none turn up in chests, brushed blocks, vaults or the illager basement, Remnants and wandering traders don't offer them, and ones already found can't be opened");
    public static final I RELIC_TIMER_COMMON = ticks("relics.timer.common", 300, "Time to solve a common relic (3x3, one beam)");
    public static final I RELIC_TIMER_EPIC = ticks("relics.timer.epic", 600, "Time to solve an epic relic (4x4, two beams)");
    public static final I RELIC_TIMER_LEGENDARY = ticks("relics.timer.legendary", 1000, "Time to solve a legendary relic (5x5, three beams)");
    public static final I RELIC_FAILURE_LOCKOUT = ticks("relics.failure_lockout", 300, "How long a relic can't be used again after failing (timing out, or closing it unsolved)");
    public static final B RELIC_CURSES_ALLOWED = b("relics.curses.allowed", true, "Whether a solved relic can curse a piece of gear instead of giving its reward");
    public static final F RELIC_CURSE_CHANCE = f("relics.curses.chance", 0.075, 0, 1, "Chance a solved relic curses instead of rewarding", false);
    private static final String RELIC_LOOT_COMMENT = " can hold instead of experience, each checked in turn (the first that "
            + "comes up is the reward): \"<item id> <chance> [min] [max]\", like \"minecraft:cobweb 0.05\" or "
            + "\"funkysenchants:drain_reducer 0.05 1 2\"; \"mod <chance>\" for a random mod of the relic's own rarity, or "
            + "\"mod <rarity> <chance>\" (common, epic or legendary) for another's";
    public static final L<RelicLoot> RELIC_LOOT_COMMON = list("relics.loot.common",
            List.of("minecraft:cobweb 0.05", "mod 0.1"), "Items a common relic" + RELIC_LOOT_COMMENT, RelicLoot::parse);
    public static final L<RelicLoot> RELIC_LOOT_EPIC = list("relics.loot.epic",
            List.of("funkysenchants:drain_reducer 0.05 1 2", "funkysenchants:unbinding_compound 0.05", "mod 0.1"),
            "Items an epic relic" + RELIC_LOOT_COMMENT, RelicLoot::parse);
    public static final L<RelicLoot> RELIC_LOOT_LEGENDARY = list("relics.loot.legendary",
            List.of("funkysenchants:tainted_mod 0.05", "funkysenchants:capacity_augment 0.05", "mod 0.1"),
            "Items a legendary relic" + RELIC_LOOT_COMMENT, RelicLoot::parse);
    public static final F RELIC_RUSTY_CHANCE = f("relics.resistant_tiles.chance", 0.15, 0, 1,
            "Chance each tile (other than a source) is resistant: rusted in, stuck for 1 to 3 taps before it turns", true);
    public static final F RELIC_COBWEB_TILE_CHANCE = f("relics.webbed_tiles.chance", 0.1, 0, 1,
            "Chance each tile (other than a source, and one that isn't resistant) is webbed: it can't turn until a beam burns its cobwebs away", true);
    public static final L<RelicChance> RELIC_LOOT_TABLES = list("relics.chests.loot_table_chances",
            List.of("chests/end_city_treasure 0.3", "chests/stronghold_ 0.15", "chests/nether_bridge 0.3",
                    "chests/bastion_ 0.3", "chests/buried_treasure 0.3", "chests/shipwreck_treasure 0.3",
                    "chests/shipwreck_ 0.15", "chests/desert_pyramid 0.15", "chests/jungle_temple 0.15",
                    "chests/simple_dungeon 0.15", "chests/ruined_portal 0.15", "chests/underwater_ruin_ 0.15",
                    "chests/trial_chambers/reward 0.15", "chests/trial_chambers/reward_ominous 0.25",
                    "archaeology/desert_pyramid 0.1", "archaeology/desert_well 0.1", "archaeology/ocean_ruin_ 0.1",
                    "archaeology/trail_ruins_ 0.1", "archaeology/ 0.05"),
            "Each loot table's chance of a relic: \"<loot table> <chance>\", the loot table being the start of a path "
                    + "(\"chests/bastion_ 0.3\" is every bastion chest; \"archaeology/\" is all suspicious sand and "
                    + "gravel, where a relic replaces what it would have found). Where several match, the longest wins. "
                    + "Trial chamber vaults are chests/trial_chambers/reward and reward_ominous", RelicChance::parse);
    public static final F RELIC_SOURCE_LOOT_CHANCE = f("relics.source_loot.chance", 0.1, 0, 1,
            "Chance a cracked relic's reward is an item from the loot table it was found in (a chest, a vault, "
                    + "brushed sand or gravel; a random Overworld chest's for one found anywhere else), never another "
                    + "relic, in place of its usual reward", true);
    public static final B RELIC_EVERY_CHEST = b("relics.chests.every_chest", true,
            "Whether every other container (any loot table under chests/, other mods' included) can hold a relic too, "
                    + "at the chance below. Off, only the listed loot tables can");
    public static final F RELIC_CHEST_CHANCE = f("relics.chests.chance", 0.075, 0, 1,
            "Chance any other chest holds a relic, when every chest can", true);
    public static final F RELIC_CHEST_WEIGHT_COMMON = f("relics.chests.common.weight", 50, 0, 1000,
            "How likely a relic found in a chest is common (weights are relative to each other)", false);
    public static final F RELIC_CHEST_WEIGHT_EPIC = f("relics.chests.epic.weight", 30, 0, 1000, "How likely a relic found in a chest is epic", false);
    public static final F RELIC_CHEST_WEIGHT_LEGENDARY = f("relics.chests.legendary.weight", 20, 0, 1000, "How likely a relic found in a chest is legendary", false);
    public static final I RELIC_TRADER_PRICE_COMMON = i("relics.wandering_trader.common.price", 8, 1, 64, "Emeralds the wandering trader asks for a common relic", true, -1);
    public static final F RELIC_TRADER_WEIGHT_COMMON = f("relics.wandering_trader.common.weight", 6, 0, 1000, "How likely a wandering trader selling a relic sells a common one (weights are relative to each other)", false);
    public static final I RELIC_TRADER_PRICE_EPIC = i("relics.wandering_trader.epic.price", 20, 1, 64, "Emeralds the wandering trader asks for an epic relic", true, -1);
    public static final F RELIC_TRADER_WEIGHT_EPIC = f("relics.wandering_trader.epic.weight", 3, 0, 1000, "How likely a wandering trader selling a relic sells an epic one", false);
    public static final I RELIC_TRADER_PRICE_LEGENDARY = i("relics.wandering_trader.legendary.price", 40, 1, 64, "Emeralds the wandering trader asks for a legendary relic", true, -1);
    public static final F RELIC_TRADER_WEIGHT_LEGENDARY = f("relics.wandering_trader.legendary.weight", 1, 0, 1000, "How likely a wandering trader selling a relic sells a legendary one", false);
    public static final B DUPLICATION_ENABLED = b("remnant.duplication.enabled", true,
            "Whether mods can be duplicated: a blank mod given to a Remnant, then a mod of the same rarity, gets the mod back "
                    + "with a level 1 copy. Switched off, blank mods can't be crafted, Remnants won't take them, and they're "
                    + "left out of the creative menu and JEI");
    public static final B REMNANT_RELICS = b("remnant.relics", true,
            "Whether the Remnant can hand out relics, each as likely as a single mod of its rarity (see Weights)");
    public static final F RELIC_LEVELS_CHANCE = f("relics.reward.levels_chance", 0.5, 0, 1, "Chance a relic's reward is experience levels rather than experience points", false);
    public static final I RELIC_POINTS_MIN_COMMON = i("relics.reward.common.experience_points.min", 50, 0, 100000, "Fewest experience points a common relic gives", false, 0);
    public static final I RELIC_POINTS_MAX_COMMON = i("relics.reward.common.experience_points.max", 150, 0, 100000, "Most experience points a common relic gives", false, 0);
    public static final I RELIC_LEVELS_MIN_COMMON = i("relics.reward.common.experience_levels.min", 1, 0, 1000, "Fewest experience levels a common relic gives", false, 0);
    public static final I RELIC_LEVELS_MAX_COMMON = i("relics.reward.common.experience_levels.max", 2, 0, 1000, "Most experience levels a common relic gives", false, 0);
    public static final I RELIC_POINTS_MIN_EPIC = i("relics.reward.epic.experience_points.min", 150, 0, 100000, "Fewest experience points an epic relic gives", false, 0);
    public static final I RELIC_POINTS_MAX_EPIC = i("relics.reward.epic.experience_points.max", 300, 0, 100000, "Most experience points an epic relic gives", false, 0);
    public static final I RELIC_LEVELS_MIN_EPIC = i("relics.reward.epic.experience_levels.min", 2, 0, 1000, "Fewest experience levels an epic relic gives", false, 0);
    public static final I RELIC_LEVELS_MAX_EPIC = i("relics.reward.epic.experience_levels.max", 3, 0, 1000, "Most experience levels an epic relic gives", false, 0);
    public static final I RELIC_POINTS_MIN_LEGENDARY = i("relics.reward.legendary.experience_points.min", 300, 0, 100000, "Fewest experience points a legendary relic gives", false, 0);
    public static final I RELIC_POINTS_MAX_LEGENDARY = i("relics.reward.legendary.experience_points.max", 450, 0, 100000, "Most experience points a legendary relic gives", false, 0);
    public static final I RELIC_LEVELS_MIN_LEGENDARY = i("relics.reward.legendary.experience_levels.min", 3, 0, 1000, "Fewest experience levels a legendary relic gives", false, 0);
    public static final I RELIC_LEVELS_MAX_LEGENDARY = i("relics.reward.legendary.experience_levels.max", 5, 0, 1000, "Most experience levels a legendary relic gives", false, 0);

    public static final ModConfigSpec SPEC = build();

    private static ModConfigSpec build() {
        spec = BUILDER.build();
        return spec;
    }
}
