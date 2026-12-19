package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Turns enchantments outside the mod system (vanilla or any mod's) into bound mods, which an Unbinding Compound can unbind
 * at a modding bench. Only items that can't take mods and still carry enchantments (like enchanted books) are deleted. Creative
 * players keep what they hold, for testing. Mobs keep their enchanted gear, all of it turned into bound mods.
 */
public class UnmoddedEnchantmentRemover {
    private static final int INVENTORY_SWEEP_INTERVAL_TICKS = 20;

    // Catches anything the other routes miss: commands, old items, chests filled before this was added.
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.tickCount % INVENTORY_SWEEP_INTERVAL_TICKS != 0) return;

        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            // Books left from when mods were books are those mods again, creative or not
            ItemStack stack = inventory.getItem(slot);
            // A book of several enchantments becomes all its mods: the first in its slot, the rest wherever they fit
            // (dropped if the inventory's full)
            java.util.List<ItemStack> parts = ModBooks.split(stack, player.registryAccess());
            if (!parts.isEmpty()) {
                inventory.setItem(slot, parts.getFirst());
                parts.subList(1, parts.size()).forEach(inventory::placeItemBackInInventory);
                continue;
            }
            ItemStack mod = ModBooks.leftoverBookAsMod(stack);
            if (mod != stack) {
                inventory.setItem(slot, mod);
            } else if (!player.isCreative() && !keepsForeignEnchantments(stack, player.level())) {
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }
    }

    // Mob equipment is dropped without going through a loot table, so the loot modifier never sees it.
    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;

        if (event.getEntity() instanceof ItemEntity item) {
            if (!keepsForeignEnchantments(item.getItem(), event.getLevel())) event.setCanceled(true);
        } else if (event.getEntity() instanceof Mob mob) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (!keepsMobEnchantments(mob.getItemBySlot(slot), event.getLevel())) {
                    mob.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
        }
    }

    // Villagers save their offers, so ones generated before this was added have to be purged too.
    @SubscribeEvent
    public void onMerchantInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide && event.getTarget() instanceof AbstractVillager merchant) {
            // Enchanted book trades go, unless mods are books and librarians may sell them. Mod books from this mod's
            // own trades stay either way.
            boolean booksSold = ModBooks.enabled() && FunkysConfig.LIBRARIAN_BOOK_TRADES.get();
            merchant.getOffers().removeIf(offer -> {
                ItemStack result = offer.getResult();
                if (result.is(net.minecraft.world.item.Items.ENCHANTED_BOOK)) {
                    return !ModBooks.isModBook(result) || !(booksSold || isOwnModTrade(merchant, result));
                }
                return !keepsForeignEnchantments(result, event.getLevel());
            });
        }
    }

    /**
     * Whether a mod book on offer is one of this mod's own mod trades: a villager's configured mod for its profession,
     * or the wandering trader's Gambler.
     */
    private static boolean isOwnModTrade(AbstractVillager merchant, ItemStack book) {
        var key = ModBooks.asMod(book).get(FunkysEnchants.ENCHANT_MOD.get());
        if (key == null) return false;
        if (merchant instanceof net.minecraft.world.entity.npc.Villager villager) {
            var profession = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION
                    .getKey(villager.getVillagerData().getProfession());
            return FunkysConfig.VILLAGER_TRADES.get().stream().anyMatch(trade ->
                    trade.profession().equals(profession) && trade.mod().equals(key.enchantment()));
        }
        return key.enchantment().location().getPath().equals("gambler");
    }

    /**
     * An enchanted item that can't take mods, kept as it is while the config allows them. Not an enchanted book: one
     * that isn't a mod (blank, or a vanilla book while books are off) still goes, as books aren't items of this mod.
     */
    private static boolean allowedUnmoddable(ItemStack stack) {
        return FunkysConfig.ALLOW_UNMODDABLE_ENCHANTED_ITEMS.get() && !ModdedGear.isModdable(stack)
                && !stack.is(net.minecraft.world.item.Items.ENCHANTED_BOOK);
    }

    /**
     * A mob's equipment keeps all its enchantments, vanilla ones included, installed as bound mods, so enchanted armor
     * and weapons still spawn on mobs (and drop from them) playing by the mod rules. Only what can't take mods goes.
     */
    static boolean keepsMobEnchantments(ItemStack stack, Level level) {
        if (!ModdedGear.hasUnmoddedEnchantments(stack)) return true;
        if (allowedUnmoddable(stack)) return true;
        if (ModdedGear.isModdable(stack)) {
            ModdedGear.installUnmoddedEnchantments(stack, level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT),
                    FunkysConfig.BIND_FOUND_ENCHANTMENTS.get(), key -> true);
        }
        return !ModdedGear.hasUnmoddedEnchantments(stack);
    }

    /**
     * Installs the enchantments other mods put on this gear as bound mods, then says whether the stack may stay:
     * false if it still has enchantments outside the mod system (vanilla ones, or an enchanted book).
     */
    private static boolean keepsForeignEnchantments(ItemStack stack, Level level) {
        // With mods as books, a one-enchantment book is a mod
        if (ModBooks.isModBook(stack) || ModBooks.isVanillaBook(stack)) return true;
        if (!ModdedGear.hasUnmoddedEnchantments(stack)) return true;
        if (allowedUnmoddable(stack)) return true;
        if (ModdedGear.isModdable(stack)) {
            ModdedGear.installUnmoddedEnchantments(stack, level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT),
                    FunkysConfig.BIND_FOUND_ENCHANTMENTS.get(), key -> true);
        }
        return !ModdedGear.hasUnmoddedEnchantments(stack);
    }
}
