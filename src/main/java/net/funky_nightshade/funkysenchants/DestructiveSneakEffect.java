package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class DestructiveSneakEffect {
    private static final ResourceKey<Enchantment> MOD_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "destructive_sneak")
    );
    private static final int MAX_LEVEL = 3;
    private static final int FUSE_TICKS = 30; // same as a creeper
    /** The explosion's power at each level: a quarter, a half and all of a creeper's (or the configured power). */
    private static float radiusByLevel(int level) {
        float full = FunkysConfig.TUNING_DESTRUCTIVE_SNEAK_EXPLOSION_RADIUS.get();
        return level <= 1 ? full * 0.25F : level == 2 ? full * 0.5F : full;
    }
    private static final double STOP_SOUND_RANGE = 32.0;
    // Fuse value once exploded: stays here until the player lets go of sneak
    private static final int EXPLODED = -1;


    private final Map<Player, Integer> fuses = new WeakHashMap<>();
    // Game time each player can explode again. By UUID, so leaving and rejoining doesn't skip the wait.
    private final Map<UUID, Long> readyAt = new HashMap<>();

    DestructiveSneakEffect() {}

    private int cooldownLeft(ServerLevel level, Player player) {
        Long ready = readyAt.get(player.getUUID());
        if (ready == null) return 0;
        long left = ready - level.getGameTime();
        if (left <= 0) {
            readyAt.remove(player.getUUID());
            return 0;
        }
        return (int) left;
    }

    // The client's bar is lost when it disconnects, so a rejoining player gets the rest of their cooldown again
    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        int left = cooldownLeft(player.serverLevel(), player);
        if (left > 0) PacketDistributor.sendToPlayer(player, new CooldownPayload(left, FunkysConfig.TUNING_DESTRUCTIVE_SNEAK_COOLDOWN.get()));
    }

    /** Starts the Destructive Sneak recharge bar on the client, in ticks left out of the full cooldown. */
    public record CooldownPayload(int remaining, int total) implements CustomPacketPayload {
        public static final Type<CooldownPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "destructive_sneak_cooldown"));
        public static final StreamCodec<ByteBuf, CooldownPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CooldownPayload::remaining,
                ByteBufCodecs.VAR_INT, CooldownPayload::total,
                CooldownPayload::new);

        @Override
        public Type<CooldownPayload> type() {
            return TYPE;
        }
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    static void handleCooldown(CooldownPayload payload, IPayloadContext context) {
        DestructiveSneakBarClient.start(payload.remaining(), payload.total());
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!(player.level() instanceof ServerLevel level)) return;

        int modLevel = player.isShiftKeyDown() && !player.isSpectator()
                ? getModLevel(player.getItemBySlot(EquipmentSlot.CHEST))
                : 0;

        if (modLevel == 0) {
            Integer fuse = fuses.remove(player);
            if (fuse != null && fuse != EXPLODED) {
                stopFuseSound(level, player);
            }
            return;
        }

        Integer fuse = fuses.get(player);
        if (fuse == null) {
            // Still recharging from the last explosion: sneaking doesn't light a new fuse
            if (cooldownLeft(level, player) > 0) return;
            level.playSound(null, player, SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 1.0F, 0.5F);
            fuses.put(player, 0);
        } else if (fuse != EXPLODED) {
            if (fuse + 1 >= FUSE_TICKS) {
                detonate(level, player, modLevel);
                fuses.put(player, EXPLODED);
                readyAt.put(player.getUUID(), level.getGameTime() + FunkysConfig.TUNING_DESTRUCTIVE_SNEAK_COOLDOWN.get());
                if (player instanceof ServerPlayer serverPlayer) {
                    PacketDistributor.sendToPlayer(serverPlayer, new CooldownPayload(FunkysConfig.TUNING_DESTRUCTIVE_SNEAK_COOLDOWN.get(), FunkysConfig.TUNING_DESTRUCTIVE_SNEAK_COOLDOWN.get()));
                }
            } else {
                fuses.put(player, fuse + 1);
            }
        }
    }

    private static void detonate(ServerLevel level, Player player, int modLevel) {
        ItemStack chestplate = player.getItemBySlot(EquipmentSlot.CHEST);
        int cost = modLevel * FunkysConfig.TUNING_DESTRUCTIVE_SNEAK_DURABILITY_PER_LEVEL.get();
        boolean takesDamage = chestplate.isDamageableItem() && !player.hasInfiniteMaterials()
                && !hasDeathProtection(player, chestplate);
        boolean destroyed = takesDamage && cost >= chestplate.getMaxDamage() - chestplate.getDamageValue();
        float bonusDamage = destroyed ? armorTierBonus(chestplate) : 0.0F;
        ItemStack beforeBreak = chestplate.copy();

        // Durability is charged first so the explosion's own armor wear can't break the chestplate
        // and drop its mods a second time. Set directly because hurtAndBreak would let Unbreaking
        // reduce the fixed cost.
        if (destroyed) {
            Item item = chestplate.getItem();
            chestplate.shrink(1);
            player.onEquippedItemBroken(item, EquipmentSlot.CHEST);
        } else if (takesDamage) {
            chestplate.setDamageValue(chestplate.getDamageValue() + cost);
        }

        // No source entity: explosions never hit their source, and the wearer has to be hit.
        // The damage source still credits the player for anything the explosion kills.
        level.explode(
                null,
                level.damageSources().explosion(player, player),
                new SneakExplosionCalculator(bonusDamage),
                player.getX(),
                player.getY(),
                player.getZ(),
                radiusByLevel(modLevel),
                false,
                Level.ExplosionInteraction.MOB
        );

        // Dropped after the explosion, which would otherwise destroy the mods
        if (destroyed) {
            ModdedGear.dropInstalledMods(beforeBreak, player);
        }
    }

    // A totem only protects from the hands, so that's the only place it counts
    private static boolean hasDeathProtection(Player player, ItemStack chestplate) {
        return player.getMainHandItem().is(Items.TOTEM_OF_UNDYING)
                || player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                || PhoenixEffect.hasPhoenix(chestplate);
    }

    // Armor + toughness: leather 3, gold and chain 5, iron 6, diamond 10, netherite 11
    private static float armorTierBonus(ItemStack chestplate) {
        return chestplate.getItem() instanceof ArmorItem armor ? armor.getDefense() + armor.getToughness() : 0.0F;
    }

    // Only stops PLAYERS-category sounds, so real creepers' fuses (HOSTILE) keep playing
    private static void stopFuseSound(ServerLevel level, Player player) {
        level.getServer().getPlayerList().broadcast(
                null,
                player.getX(),
                player.getY(),
                player.getZ(),
                STOP_SOUND_RANGE,
                level.dimension(),
                new ClientboundStopSoundPacket(SoundEvents.CREEPER_PRIMED.getLocation(), SoundSource.PLAYERS)
        );
    }

    static int getModLevel(ItemStack chestplate) {
        int level = 0;
        for (ItemStack modStack : ModdedGear.installedMods(chestplate)) {
            EnchantMod mod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (mod != null && mod.enchantment().equals(MOD_KEY)) {
                level += mod.level();
            }
        }
        return Math.min(level, MAX_LEVEL);
    }

    /** Adds the bonus damage, which falls off like the explosion itself. */
    private static final class SneakExplosionCalculator extends ExplosionDamageCalculator {
        private final float bonusDamage;

        private SneakExplosionCalculator(float bonusDamage) {
            this.bonusDamage = bonusDamage;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            float damage = super.getEntityDamageAmount(explosion, entity);
            if (bonusDamage <= 0.0F) return damage;

            Vec3 center = explosion.center();
            double distance = Math.sqrt(entity.distanceToSqr(center)) / (explosion.radius() * 2.0F);
            double exposure = (1.0 - distance) * Explosion.getSeenPercent(center, entity);
            return damage + (float) (bonusDamage * exposure);
        }
    }
}
