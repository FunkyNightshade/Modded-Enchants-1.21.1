package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.EnchantCommand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collection;

@Mixin(EnchantCommand.class)
public abstract class EnchantCommandMixin {
    // /enchant takes what the bench would install: the same rules, so wolf and horse armor take their own lists,
    // shields take Thorns, and another mod's take on a vanilla item (its bow, its elytra) takes the vanilla one's
    @Redirect(
            method = "enchant",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;supportsEnchantment(Lnet/minecraft/core/Holder;)Z")
    )
    private static boolean funkysenchants$supportsAsBench(ItemStack stack, Holder<Enchantment> enchantment) {
        return ModdedGear.supports(enchantment, stack);
    }

    // /enchant installs what it adds as a mod, so the item isn't treated as unmodded and deleted.
    // If the gear has no free slot, the enchantment comes straight back off.
    @Redirect(
            method = "enchant",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;enchant(Lnet/minecraft/core/Holder;I)V")
    )
    private static void funkysenchants$enchantAsMod(ItemStack stack, Holder<Enchantment> enchantment, int level,
                                                    CommandSourceStack source, Collection<? extends Entity> targets,
                                                    Holder<Enchantment> commandEnchantment, int commandLevel) {
        stack.enchant(enchantment, level);
        boolean installed = ModdedGear.installUnmoddedEnchantments(
                stack, source.registryAccess().lookupOrThrow(Registries.ENCHANTMENT));
        if (!installed) {
            source.sendFailure(Component.translatable("commands.funkysenchants.enchant.no_slot",
                    Enchantment.getFullname(enchantment, level), stack.getHoverName()));
        }
    }
}
