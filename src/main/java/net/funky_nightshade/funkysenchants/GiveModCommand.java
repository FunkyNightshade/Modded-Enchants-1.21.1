package net.funky_nightshade.funkysenchants;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * {@code /givemod <targets> <mod> [level]}: gives a mod for any enchantment, this mod's, vanilla's or another mod's,
 * e.g. {@code /givemod @s funkysenchants:spider_legs}. Special mods get their special type on their own, and the two
 * that share a vanilla enchantment go by their own names: {@code funkysenchants:berserkers_edge} and
 * {@code funkysenchants:lucky_lure}. The namespace can be left off ({@code /givemod @s spider_legs}) when only one
 * enchantment has that name. {@code /givemod <targets> tainted <gear> [traits]} gives a tainted mod (see
 * {@link #giveTainted}), and {@code /givemod <targets> tainted} on its own a veiled one, still to be revealed.
 */
public final class GiveModCommand {
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(
            id -> Component.literal("No enchantment or special mod called " + id));
    private static final DynamicCommandExceptionType TAINTED_ERROR = new DynamicCommandExceptionType(
            message -> Component.literal((String) message));
    private static final String TAINTED_PREFIX = "tainted/";

    private GiveModCommand() {}

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("givemod")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.literal("tainted")
                                // On its own, a veiled one: unrevealed, its gear and traits rolled when it's first used
                                .executes(context -> give(context,
                                        new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get())))
                                .then(Commands.argument("gear", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                taintedGear(context.getSource()), builder))
                                        .executes(context -> giveTainted(context, null))
                                        .then(Commands.argument("traits", StringArgumentType.greedyString())
                                                .suggests(GiveModCommand::suggestTraits)
                                                .executes(context -> giveTainted(context,
                                                        StringArgumentType.getString(context, "traits"))))))
                        .then(Commands.argument("mod", ResourceLocationArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                                        ids(context.getSource()), builder))
                                .executes(context -> give(context, 1))
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 255))
                                        .executes(context -> give(context,
                                                IntegerArgumentType.getInteger(context, "level")))))));
    }

    /** Every enchantment, and the special mods that go by their own names. */
    private static Stream<ResourceLocation> ids(CommandSourceStack source) {
        Stream<ResourceLocation> enchantments = source.registryAccess().registryOrThrow(Registries.ENCHANTMENT).keySet().stream();
        Stream<ResourceLocation> specials = Stream.of(SpecialModType.values())
                .filter(type -> !type.hasCustomEnchantment())
                .map(type -> ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, type.id()));
        return Stream.concat(enchantments, specials);
    }

    private static int give(CommandContext<CommandSourceStack> context, int level) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "mod");
        return give(context, modFor(context.getSource(), id, level));
    }

    /** The gear a tainted mod can be for, by the short names of its tags ({@code tridents} for tainted/tridents). */
    private static Stream<String> taintedGear(CommandSourceStack source) {
        return source.registryAccess().registryOrThrow(Registries.ITEM).getTagNames()
                .map(TagKey::location)
                .filter(tag -> tag.getNamespace().equals(FunkysEnchants.MODID) && tag.getPath().startsWith(TAINTED_PREFIX))
                .map(tag -> tag.getPath().substring(TAINTED_PREFIX.length()))
                .sorted();
    }

    /**
     * {@code /givemod <targets> tainted <gear> [traits]}: a tainted mod for that gear. With no traits it's rolled like
     * one from the Tainted Transmuter; otherwise the traits are listed by enchantment, a negative one with a {@code -}
     * in front and a level after a {@code :} (1 if left off), e.g. {@code impaling -loyalty:2}. It takes 1 to 3
     * positive traits and 1 or 2 negative ones.
     */
    private static int giveTainted(CommandContext<CommandSourceStack> context, String traits) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String gear = StringArgumentType.getString(context, "gear");
        ResourceLocation tag = ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, TAINTED_PREFIX + gear);
        if (taintedGear(source).noneMatch(gear::equals)) throw TAINTED_ERROR.create("No tainted gear called " + gear);

        TaintedMod tainted;
        if (traits == null) {
            tainted = TaintedModSettingsManager.generate(source.registryAccess(), tag)
                    .orElseThrow(() -> TAINTED_ERROR.create("The config has no tainted mods for " + gear));
        } else {
            List<TaintedMod.Trait> positive = new ArrayList<>();
            List<TaintedMod.Trait> negative = new ArrayList<>();
            for (String token : traits.trim().split("\\s+")) {
                boolean isNegative = token.startsWith("-");
                String name = isNegative ? token.substring(1) : token;
                int level = 1;
                // A level after the last colon, if what's after it is a number (minecraft:loyalty is just a name)
                int colon = name.lastIndexOf(':');
                if (colon >= 0 && name.substring(colon + 1).matches("\\d+")) {
                    level = Math.clamp(Integer.parseInt(name.substring(colon + 1)), 1, 255);
                    name = name.substring(0, colon);
                }
                ResourceLocation id = ResourceLocation.tryParse(name);
                if (id == null) throw TAINTED_ERROR.create("Not an enchantment: " + name);
                TaintedMod.Trait trait = new TaintedMod.Trait(
                        ResourceKey.create(Registries.ENCHANTMENT, resolveEnchantment(source, id)), level);
                (isNegative ? negative : positive).add(trait);
            }
            if (positive.isEmpty() || positive.size() > 3) {
                throw TAINTED_ERROR.create("A tainted mod takes 1 to 3 positive traits");
            }
            if (negative.isEmpty() || negative.size() > 2) {
                throw TAINTED_ERROR.create("A tainted mod takes 1 or 2 negative traits (written with a - in front)");
            }
            tainted = new TaintedMod(tag, positive, negative,
                    Optional.of(TaintedModNames.roll(tag, source.getLevel().getRandom())));
        }
        ItemStack mod = new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get());
        mod.set(FunkysEnchants.TAINTED_MOD.get(), tainted);
        return give(context, mod);
    }

    /** Suggests an enchantment for the trait being typed, keeping a {@code -} in front of it. */
    private static CompletableFuture<Suggestions> suggestTraits(CommandContext<CommandSourceStack> context,
                                                                SuggestionsBuilder builder) {
        String typed = builder.getRemaining();
        int start = typed.lastIndexOf(' ') + 1;
        String token = typed.substring(start);
        boolean isNegative = token.startsWith("-");
        SuggestionsBuilder offset = builder.createOffset(builder.getStart() + start + (isNegative ? 1 : 0));
        Stream<ResourceLocation> enchantments = context.getSource().registryAccess()
                .registryOrThrow(Registries.ENCHANTMENT).keySet().stream();
        return SharedSuggestionProvider.suggestResource(enchantments, offset);
    }

    private static int give(CommandContext<CommandSourceStack> context, ItemStack mod) throws CommandSyntaxException {
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(context, "targets");
        mod = ModBooks.asBook(mod, context.getSource().registryAccess());
        for (ServerPlayer player : targets) {
            ItemStack stack = mod.copy();
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        Component name = mod.getHoverName();
        if (targets.size() == 1) {
            String player = targets.iterator().next().getScoreboardName();
            context.getSource().sendSuccess(() -> Component.literal("Gave ").append(name)
                    .append(" to " + player), true);
        } else {
            context.getSource().sendSuccess(() -> Component.literal("Gave ").append(name)
                    .append(" to " + targets.size() + " players"), true);
        }
        return targets.size();
    }

    private static ItemStack modFor(CommandSourceStack source, ResourceLocation id, int level) throws CommandSyntaxException {
        // A special mod that shares a vanilla enchantment, by its own name
        // (written without a namespace, it comes in as minecraft:)
        if (id.getNamespace().equals(FunkysEnchants.MODID) || id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
            for (SpecialModType type : SpecialModType.values()) {
                if (!type.hasCustomEnchantment() && type.id().equals(id.getPath())) {
                    ItemStack mod = ModdedGear.modFor(type.enchantmentKey(), Math.min(level, type.maxLevel()));
                    mod.set(FunkysEnchants.SPECIAL_MOD.get(), type);
                    return mod;
                }
            }
        }
        return ModdedGear.modFor(ResourceKey.create(Registries.ENCHANTMENT, resolveEnchantment(source, id)), level);
    }

    /** The enchantment with this id, or, written without its namespace, whichever enchantment alone has that name. */
    private static ResourceLocation resolveEnchantment(CommandSourceStack source, ResourceLocation id) throws CommandSyntaxException {
        Registry<Enchantment> registry = source.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        if (registry.containsKey(id)) return id;
        List<ResourceLocation> matches = registry.keySet().stream()
                .filter(key -> key.getPath().equals(id.getPath()))
                .toList();
        if (matches.size() != 1) throw UNKNOWN.create(id);
        return matches.get(0);
    }
}
