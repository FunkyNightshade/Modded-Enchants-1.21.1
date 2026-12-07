package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

/**
 * Splash potions thrown down near a Tainted Transmuter reach its skull, which isn't an entity the potion would find on
 * its own. Lingering potions need nothing here: the skull soaks up the cloud they leave for itself.
 */
public class TransmuterPotionSplash {
    // Far enough to find every transmuter whose skull could be within a splash's 4 blocks
    private static final int SEARCH_RADIUS = 5;

    @SubscribeEvent
    public void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownPotion potion)) return;
        Level level = potion.level();
        if (level.isClientSide) return;
        ItemStack stack = potion.getItem();
        if (!stack.is(Items.SPLASH_POTION)) return;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null || !contents.hasEffects()) return;

        Vec3 at = potion.position();
        BlockPos center = potion.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                center.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS))) {
            if (level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) {
                transmuter.splashedBy(contents.getAllEffects(), at);
            }
        }
    }
}
