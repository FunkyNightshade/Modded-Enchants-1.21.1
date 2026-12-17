package net.funky_nightshade.funkysenchants.compat.patchouli;

import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.MobEssence;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.SpecialModType;
import net.funky_nightshade.funkysenchants.gui.ModCard;
import net.funky_nightshade.funkysenchants.gui.ModCardRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import javax.annotation.Nullable;
import java.util.function.UnaryOperator;

/**
 * A mod's card in the guide, drawn just as right-clicking the mod shows it, fully upgraded and scaled down to fit a page.
 * Named by class in the mod_card template, so only Patchouli ever loads it.
 */
public class ModCardComponent implements ICustomComponent {
    // From the template, as variables the page fills in: the mod's enchantment id, and its special type if it has one
    private String enchantment = "";
    private String special = "";
    // A captured Mob Essence's creature (essence_card template): its card names it and lists its traits
    private String essence = "";
    // "random" (tainted_card template): a freshly rolled tainted mod, a new one each time the page opens
    private String tainted = "";
    private transient boolean randomTainted;
    private float scale = 0.85F;

    private transient int x, y;
    private transient ItemStack mod = ItemStack.EMPTY;
    @Nullable
    private transient ModCard card;
    @Nullable
    private transient HolderLookup.Provider cardRegistries;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
        // Rolled again for each viewing
        if (randomTainted) card = null;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        String id = lookup.apply(IVariable.wrap(enchantment, registries)).asString();
        String type = lookup.apply(IVariable.wrap(special, registries)).asString();
        String creature = lookup.apply(IVariable.wrap(essence, registries)).asString();
        randomTainted = lookup.apply(IVariable.wrap(tainted, registries)).asString().equals("random");
        if (randomTainted) return;
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return;
        // Built by hand rather than as a dropped mod would be, so a Curse of Affiliation shows unbound
        mod = new ItemStack(FunkysEnchants.ENCHANT_MOD_ITEM.get());
        mod.set(FunkysEnchants.ENCHANT_MOD.get(),
                new EnchantMod(ResourceKey.create(Registries.ENCHANTMENT, location), 1));
        if (!type.isEmpty()) {
            try {
                mod.set(FunkysEnchants.SPECIAL_MOD.get(), SpecialModType.valueOf(type));
            } catch (IllegalArgumentException ignored) {
                // Not a special type this version knows: shown as the plain mod
            }
        }
        if (!creature.isEmpty()) {
            for (MobEssence each : MobEssence.values()) {
                if (each.id().equals(creature)) mod.set(FunkysEnchants.MOB_ESSENCE.get(), each);
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        var level = Minecraft.getInstance().level;
        if ((mod.isEmpty() && !randomTainted) || level == null) return;
        // Built once the world is there to look the mod up in (and again for another world)
        if (card == null || cardRegistries != level.registryAccess()) {
            cardRegistries = level.registryAccess();
            if (randomTainted) {
                var rolled = FunkysEnchants.generateTaintedMod(level.registryAccess());
                if (rolled.isEmpty()) return;
                mod = new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get());
                mod.set(FunkysEnchants.TAINTED_MOD.get(), rolled.get());
            }
            card = ModCard.of(mod, cardRegistries);
            // Shown fully upgraded: every level filled, with its drain and title at that level
            if (card != null && card.maxLevel() > 1) {
                EnchantMod base = mod.get(FunkysEnchants.ENCHANT_MOD.get());
                ItemStack maxed = mod.copy();
                maxed.set(FunkysEnchants.ENCHANT_MOD.get(), new EnchantMod(base.enchantment(), card.maxLevel()));
                ModCard upgraded = ModCard.of(maxed, cardRegistries);
                if (upgraded != null) card = upgraded;
            }
        }
        if (card == null) return;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        ModCardRenderer.render(graphics, Minecraft.getInstance().font, card, 0, 0);
        graphics.pose().popPose();
    }
}
