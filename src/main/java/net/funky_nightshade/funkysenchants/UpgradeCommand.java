package net.funky_nightshade.funkysenchants;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /upgrade capacity add|remove}: gives the held gear the 20 to 40 mod point upgrade, or takes it away.
 * {@code /upgrade drain add|remove <slot>}: puts a drain reducer in that mod slot (counted from 1), halving the drain
 * of the mod in it, or takes it out; {@code all} in place of the slot does every slot at once.
 */
public final class UpgradeCommand {
    private static final DynamicCommandExceptionType FAILED = new DynamicCommandExceptionType(
            message -> Component.literal((String) message));

    private UpgradeCommand() {}

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("upgrade")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("capacity")
                        .then(Commands.literal("add").executes(context -> capacity(context, true)))
                        .then(Commands.literal("remove").executes(context -> capacity(context, false))))
                .then(Commands.literal("drain")
                        .then(Commands.literal("add")
                                .then(Commands.literal("all").executes(context -> drainAll(context, true)))
                                .then(Commands.argument("slot", IntegerArgumentType.integer(1, ModdingBenchMenu.MAX_MOD_SLOTS))
                                        .executes(context -> drain(context, true))))
                        .then(Commands.literal("remove")
                                .then(Commands.literal("all").executes(context -> drainAll(context, false)))
                                .then(Commands.argument("slot", IntegerArgumentType.integer(1, ModdingBenchMenu.MAX_MOD_SLOTS))
                                        .executes(context -> drain(context, false))))));
    }

    /** The moddable gear in the player's main hand. */
    private static ItemStack heldGear(ServerPlayer player) throws CommandSyntaxException {
        ItemStack gear = player.getMainHandItem();
        if (gear.isEmpty()) throw FAILED.create("Hold the gear to upgrade in your main hand");
        if (!ModdedGear.isModdable(gear)) throw FAILED.create(gear.getHoverName().getString() + " can't take mods");
        return gear;
    }

    private static int capacity(CommandContext<CommandSourceStack> context, boolean add) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ItemStack gear = heldGear(player);
        boolean upgraded = ModPointSystem.capacity(gear) >= ModPointSystem.UPGRADED_CAPACITY;
        if (add == upgraded) {
            throw FAILED.create(gear.getHoverName().getString() + (add ? " already has" : " doesn't have")
                    + " the capacity upgrade");
        }
        if (add) gear.set(FunkysEnchants.MOD_POINT_CAPACITY.get(), ModPointSystem.UPGRADED_CAPACITY);
        else gear.remove(FunkysEnchants.MOD_POINT_CAPACITY.get());
        Component name = gear.getHoverName();
        int capacity = ModPointSystem.capacity(gear);
        context.getSource().sendSuccess(() -> Component.literal((add ? "Upgraded " : "Took the upgrade off "))
                .append(name).append(": " + capacity + " mod points"), true);
        warnIfOver(context, gear);
        return 1;
    }

    private static int drain(CommandContext<CommandSourceStack> context, boolean add) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ItemStack gear = heldGear(player);
        int slot = IntegerArgumentType.getInteger(context, "slot");
        int slots = ModdingBenchMenu.modSlots();
        if (slot > slots) throw FAILED.create("Gear has " + slots + " mod slots");
        boolean reduced = ModPointSystem.slotReductions(gear, slot - 1) > 0;
        if (add == reduced) {
            throw FAILED.create("Slot " + slot + (add ? " already has" : " doesn't have") + " a drain reducer");
        }
        ModPointSystem.setSlotReductions(gear, slot - 1, add ? 1 : 0);
        Component name = gear.getHoverName();
        context.getSource().sendSuccess(() -> Component.literal((add ? "Put a drain reducer in slot " : "Took the drain reducer out of slot ")
                + slot + " of ").append(name), true);
        warnIfOver(context, gear);
        return 1;
    }

    /** Drain reducers into every mod slot that lacks one, or out of every slot that has one. */
    private static int drainAll(CommandContext<CommandSourceStack> context, boolean add) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ItemStack gear = heldGear(player);
        int changed = 0;
        for (int slot = 0; slot < ModdingBenchMenu.modSlots(); slot++) {
            boolean reduced = ModPointSystem.slotReductions(gear, slot) > 0;
            if (reduced == add) continue;
            ModPointSystem.setSlotReductions(gear, slot, add ? 1 : 0);
            changed++;
        }
        if (changed == 0) {
            throw FAILED.create("Every slot " + (add ? "already has" : "is without") + " a drain reducer");
        }
        Component name = gear.getHoverName();
        int count = changed;
        context.getSource().sendSuccess(() -> Component.literal((add ? "Put drain reducers in " : "Took drain reducers out of ")
                + count + (count == 1 ? " slot of " : " slots of ")).append(name), true);
        warnIfOver(context, gear);
        return count;
    }

    /** Taking an upgrade away can leave the gear's mods draining more than it now holds: says so. */
    private static void warnIfOver(CommandContext<CommandSourceStack> context, ItemStack gear) {
        int drain = ModPointSystem.installedDrain(gear);
        int capacity = ModPointSystem.capacity(gear);
        if (drain > capacity) {
            context.getSource().sendSystemMessage(Component.literal("Its mods now drain " + drain + " of its "
                    + capacity + " mod points").withStyle(net.minecraft.ChatFormatting.YELLOW));
        }
    }
}
