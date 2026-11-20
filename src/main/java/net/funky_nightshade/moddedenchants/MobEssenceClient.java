package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client side of Mob Essence: the ability key, the Guardian beam, Wolf and Sniffer senses, Dolphin vision and
 * Piglin shivers.
 */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class MobEssenceClient {
    private static final double SNIFF_RADIUS = 16.0;
    private static final float WOLF_SNIFF_CHANCE = 1.0F;
    private static final float SNIFFER_SNIFF_CHANCE = 1.0F;
    private static final int CHEST_SCAN_INTERVAL = 5;
    private static final float UNDERWATER_VIEW_DISTANCE = 96.0F;
    private static final int SHIVER_PERIOD = 100;
    private static final int SHIVER_LENGTH = 25;
    private static final float SHIVER_DEGREES = 0.8F;
    private static final RenderType BEAM_RENDER_TYPE = RenderType.entityCutoutNoCull(
            ResourceLocation.withDefaultNamespace("textures/entity/guardian_beam.png"));

    public static final KeyMapping ABILITY_KEY = new KeyMapping(
            "key.moddedenchants.ability", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.moddedenchants");

    private static final RandomSource RANDOM = RandomSource.create();
    // Each mob or chest rolls once as it comes into range, and stays revealed until it leaves
    private static final Set<Integer> enemiesInRange = new HashSet<>();
    private static final Set<Integer> sniffedEnemies = new HashSet<>();
    private static final Set<BlockPos> chestsInRange = new HashSet<>();
    private static final Map<BlockPos, ChestMarker> chestMarkers = new HashMap<>();
    /** Guardian beams by shooter entity id. */
    private static final Map<Integer, Beam> beams = new HashMap<>();
    private static int clientTicks;
    private static int nextMarkerId = -1_000_000;
    private static boolean beamKeyWasDown;
    private static ClientLevel lastLevel;

    private record Beam(int targetId, int startTick) {}

    // ---------------------------------------------------------------- essence capture tendrils

    private static final int TENDRIL_MIN_TICKS = 12;
    private static final int TENDRIL_EARLY_TICKS = 9;
    private static final int TENDRIL_STEPS_PER_TICK = 4;
    private static final List<Tendril> tendrils = new ArrayList<>();

    /** One wisp: rises from the mob along a curve whose control point sits high above it, then bends into the player. */
    private static final class Tendril {
        final Vec3 start;
        final Vec3 control;
        final int playerId;
        final int duration;
        final int[] landed; // shared by one capture's tendrils, to tell which lands last
        final int total;
        int age;

        Tendril(Vec3 start, Vec3 control, int playerId, int duration, int[] landed, int total) {
            this.start = start;
            this.control = control;
            this.playerId = playerId;
            this.duration = duration;
            this.landed = landed;
            this.total = total;
        }
    }

    static void spawnTendrils(EssenceCapturePayload payload) {
        Vec3 start = new Vec3(payload.x(), payload.y(), payload.z());
        int[] landed = {0};
        for (int i = 0; i < payload.tendrils(); i++) {
            // Spread the tendrils around the mob so they fan out before converging on the player
            double angle = Math.PI * 2.0 * i / payload.tendrils() + RANDOM.nextDouble() * 0.6;
            double spread = 1.0 + RANDOM.nextDouble() * 1.2;
            Vec3 control = start.add(Math.cos(angle) * spread, 2.5 + RANDOM.nextDouble() * 1.5, Math.sin(angle) * spread);
            // The last tendril lands exactly when the server captures the essence; the others arrive a bit earlier
            boolean last = i == payload.tendrils() - 1;
            int duration = last ? payload.duration()
                    : Math.max(TENDRIL_MIN_TICKS, payload.duration() - 2 - RANDOM.nextInt(TENDRIL_EARLY_TICKS));
            tendrils.add(new Tendril(start, control, payload.playerId(), duration, landed, payload.tendrils()));
        }
    }

    /** A chime per tendril that rises in pitch, and a beacon tone once the last one is absorbed. */
    private static void playLanding(ClientLevel level, Tendril tendril, Vec3 at) {
        int landed = ++tendril.landed[0];
        level.playLocalSound(at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                1.5F, 0.9F + 0.15F * landed, false);
        if (landed == tendril.total) {
            level.playLocalSound(at.x, at.y, at.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS,
                    0.6F, 1.4F, false);
        }
    }

    private static void tickTendrils(ClientLevel level) {
        Iterator<Tendril> iterator = tendrils.iterator();
        while (iterator.hasNext()) {
            Tendril tendril = iterator.next();
            Entity player = level.getEntity(tendril.playerId);
            if (player == null) {
                iterator.remove();
                continue;
            }
            // Tracks the player live, so the tendrils still land if they move
            Vec3 end = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
            if (tendril.age >= tendril.duration) {
                playLanding(level, tendril, end);
                iterator.remove();
                continue;
            }
            for (int step = 0; step < TENDRIL_STEPS_PER_TICK; step++) {
                double t = (tendril.age + (double) step / TENDRIL_STEPS_PER_TICK) / tendril.duration;
                Vec3 point = bezier(tendril.start, tendril.control, end, t);
                level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y, point.z, 0.0, 0.0, 0.0);
            }
            tendril.age++;
        }
    }

    private static Vec3 bezier(Vec3 start, Vec3 control, Vec3 end, double t) {
        double inverse = 1.0 - t;
        return start.scale(inverse * inverse).add(control.scale(2.0 * inverse * t)).add(end.scale(t * t));
    }

    private MobEssenceClient() {}

    @EventBusSubscriber(modid = ModdedEnchants.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(ABILITY_KEY);
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        clientTicks++;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != lastLevel) {
            // The old level's entities, markers included, went with it
            lastLevel = minecraft.level;
            chestMarkers.clear();
            chestsInRange.clear();
            beams.clear();
            tendrils.clear();
        }
        LocalPlayer player = minecraft.player;
        MobEssence essence = player == null ? null : MobEssence.of(player);

        tickAbilityKey(minecraft, essence);
        if (minecraft.level != null) {
            tickBeamBubbles(minecraft.level);
            tickTendrils(minecraft.level);
        }

        // Like the Sniffer, the Wolf only sniffs while crouched down. Standing up clears the highlights, and each
        // enemy rolls again on the next sniff.
        if (essence == MobEssence.WOLF && player.isCrouching()) {
            tickWolfNose(player);
        } else {
            enemiesInRange.clear();
            sniffedEnemies.clear();
        }

        if (essence == MobEssence.SNIFFER && player.isCrouching()) {
            if (player.tickCount % CHEST_SCAN_INTERVAL == 0) tickSnifferNose(player);
        } else {
            chestsInRange.clear();
            clearChestMarkers();
        }
    }

    private static void tickAbilityKey(Minecraft minecraft, MobEssence essence) {
        boolean guardian = essence == MobEssence.GUARDIAN;
        boolean down = guardian && ABILITY_KEY.isDown() && minecraft.screen == null;
        // The guardian beam is held, so it goes by key state instead of presses
        if (down != beamKeyWasDown) {
            beamKeyWasDown = down;
            PacketDistributor.sendToServer(new MobEssenceAbilities.BeamKeyPayload(down));
        }
        // Summoner shares the key. It can't be installed alongside Mob Essence, so only one of them ever applies.
        boolean summoner = essence == null && minecraft.player != null && SummonerEffect.isWearing(minecraft.player);
        while (ABILITY_KEY.consumeClick()) {
            if (minecraft.screen != null) continue;
            // Essences without an ability send it too, and the server plays the creature's sound instead
            if (essence != null && !guardian) {
                PacketDistributor.sendToServer(new MobEssenceAbilities.UsePayload());
            } else if (summoner) {
                PacketDistributor.sendToServer(new SummonerEffect.UsePayload());
            }
        }
    }

    // ---------------------------------------------------------------- wolf and sniffer

    private static void tickWolfNose(LocalPlayer player) {
        Set<Integer> current = new HashSet<>();
        for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(SNIFF_RADIUS),
                entity -> entity instanceof Enemy && entity.isAlive())) {
            if (entity.distanceTo(player) > SNIFF_RADIUS) continue;
            current.add(entity.getId());
            if (enemiesInRange.add(entity.getId()) && RANDOM.nextFloat() < WOLF_SNIFF_CHANCE) {
                sniffedEnemies.add(entity.getId());
            }
        }
        enemiesInRange.retainAll(current);
        sniffedEnemies.retainAll(current);
    }

    private static void tickSnifferNose(LocalPlayer player) {
        ClientLevel level = (ClientLevel) player.level();
        Set<BlockPos> current = new HashSet<>();
        int radius = (int) Math.ceil(SNIFF_RADIUS / 16.0);
        int centerX = player.chunkPosition().x;
        int centerZ = player.chunkPosition().z;
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                LevelChunk chunk = level.getChunkSource().getChunk(x, z, false);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof ChestBlockEntity)) continue;
                    BlockPos pos = blockEntity.getBlockPos().immutable();
                    if (pos.getCenter().distanceTo(player.position()) > SNIFF_RADIUS) continue;
                    current.add(pos);
                    if (chestsInRange.add(pos) && RANDOM.nextFloat() < SNIFFER_SNIFF_CHANCE) {
                        addChestMarker(level, pos);
                    }
                }
            }
        }
        chestsInRange.retainAll(current);
        Iterator<Map.Entry<BlockPos, ChestMarker>> markers = chestMarkers.entrySet().iterator();
        while (markers.hasNext()) {
            Map.Entry<BlockPos, ChestMarker> marker = markers.next();
            if (current.contains(marker.getKey())) continue;
            level.removeEntity(marker.getValue().getId(), Entity.RemovalReason.DISCARDED);
            markers.remove();
        }
    }

    private static void addChestMarker(ClientLevel level, BlockPos pos) {
        ChestMarker marker = new ChestMarker(level);
        marker.setId(nextMarkerId--);
        marker.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        level.addEntity(marker);
        chestMarkers.put(pos, marker);
    }

    private static void clearChestMarkers() {
        if (chestMarkers.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            for (ChestMarker marker : chestMarkers.values()) {
                level.removeEntity(marker.getId(), Entity.RemovalReason.DISCARDED);
            }
        }
        chestMarkers.clear();
    }

    /**
     * Wolf and Sniffer: sniffed-out enemies, and the markers on sniffed-out chests, glow for this player only.
     * The glow outline is the same one Spectral arrows give, so it shows through walls.
     */
    public static boolean isSniffed(Entity entity) {
        return entity instanceof ChestMarker || sniffedEnemies.contains(entity.getId());
    }

    /**
     * An invisible, client-only shulker sitting in a chest. Invisible glowing mobs render as just their outline,
     * which gives the chest a Spectral-style outline. It can't be hit, pushed or walked into.
     */
    private static final class ChestMarker extends Shulker {
        ChestMarker(Level level) {
            super(EntityType.SHULKER, level);
            setInvisible(true);
            setSilent(true);
            setNoAi(true);
            noPhysics = true;
        }

        @Override
        public void tick() {
            // Stays put: none of a shulker's peeking or teleporting
            xOld = getX();
            yOld = getY();
            zOld = getZ();
        }

        @Override
        public boolean isPickable() {
            return false;
        }

        @Override
        public boolean canBeCollidedWith() {
            return false;
        }

        @Override
        public boolean isPushable() {
            return false;
        }
    }

    // ---------------------------------------------------------------- guardian beam

    static void onBeam(int playerId, int targetId) {
        if (targetId < 0) beams.remove(playerId);
        else beams.put(playerId, new Beam(targetId, clientTicks));
    }

    private static float beamProgress(Beam beam, float partialTick) {
        float ticks = Math.min(clientTicks - beam.startTick() + partialTick, MobEssenceAbilities.BEAM_CHARGE_TICKS);
        return ticks / MobEssenceAbilities.BEAM_CHARGE_TICKS;
    }

    private static Vec3 beamStart(Entity shooter, float partialTick) {
        return shooter.getPosition(partialTick).add(0.0, shooter.getBbHeight() * 0.6, 0.0);
    }

    /** The guardian's bubble trail along its beam, which only shows underwater. */
    private static void tickBeamBubbles(ClientLevel level) {
        for (Map.Entry<Integer, Beam> entry : beams.entrySet()) {
            Entity shooter = level.getEntity(entry.getKey());
            Entity target = level.getEntity(entry.getValue().targetId());
            if (shooter == null || target == null) continue;
            Vec3 start = beamStart(shooter, 1.0F);
            Vec3 path = new Vec3(target.getX(), target.getY(0.5), target.getZ()).subtract(start);
            double length = path.length();
            Vec3 direction = path.normalize();
            double scale = beamProgress(entry.getValue(), 0.0F);
            double distance = RANDOM.nextDouble();
            while (distance < length) {
                distance += 1.8 - scale + RANDOM.nextDouble() * (1.7 - scale);
                Vec3 point = start.add(direction.scale(distance));
                level.addParticle(ParticleTypes.BUBBLE, point.x, point.y, point.z, 0.0, 0.0, 0.0);
            }
        }
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || beams.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (Map.Entry<Integer, Beam> entry : beams.entrySet()) {
            Entity shooter = minecraft.level.getEntity(entry.getKey());
            Entity target = minecraft.level.getEntity(entry.getValue().targetId());
            if (shooter == null || target == null) continue;
            Vec3 start = beamStart(shooter, partialTick);
            Vec3 end = target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.5, 0.0);
            PoseStack poseStack = event.getPoseStack();
            poseStack.pushPose();
            poseStack.translate(start.x - camera.x, start.y - camera.y, start.z - camera.z);
            renderBeam(poseStack, buffers.getBuffer(BEAM_RENDER_TYPE), end.subtract(start),
                    clientTicks - entry.getValue().startTick() + partialTick,
                    beamProgress(entry.getValue(), partialTick), shooter.tickCount);
            poseStack.popPose();
        }
        buffers.endBatch(BEAM_RENDER_TYPE);
    }

    /** Vanilla's guardian beam, from GuardianRenderer: brightens from purple to yellow as it charges. */
    private static void renderBeam(PoseStack poseStack, VertexConsumer consumer, Vec3 path, float time,
                                   float progress, int tickCount) {
        float length = (float) (path.length() + 1.0);
        Vec3 direction = path.normalize();
        float pitch = (float) Math.acos(direction.y);
        float yaw = (float) Math.atan2(direction.z, direction.x);
        poseStack.mulPose(Axis.YP.rotationDegrees(((float) (Math.PI / 2) - yaw) * Mth.RAD_TO_DEG));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch * Mth.RAD_TO_DEG));

        float scroll = time * 0.5F % 1.0F;
        float spin = time * 0.05F * -1.5F;
        float charge = progress * progress;
        int red = 64 + (int) (charge * 191.0F);
        int green = 32 + (int) (charge * 191.0F);
        int blue = 128 - (int) (charge * 64.0F);
        float c1x = Mth.cos(spin + (float) (Math.PI * 3.0 / 4.0)) * 0.282F;
        float c1z = Mth.sin(spin + (float) (Math.PI * 3.0 / 4.0)) * 0.282F;
        float c2x = Mth.cos(spin + (float) (Math.PI / 4)) * 0.282F;
        float c2z = Mth.sin(spin + (float) (Math.PI / 4)) * 0.282F;
        float c3x = Mth.cos(spin + ((float) Math.PI * 5.0F / 4.0F)) * 0.282F;
        float c3z = Mth.sin(spin + ((float) Math.PI * 5.0F / 4.0F)) * 0.282F;
        float c4x = Mth.cos(spin + ((float) Math.PI * 7.0F / 4.0F)) * 0.282F;
        float c4z = Mth.sin(spin + ((float) Math.PI * 7.0F / 4.0F)) * 0.282F;
        float s1x = Mth.cos(spin + (float) Math.PI) * 0.2F;
        float s1z = Mth.sin(spin + (float) Math.PI) * 0.2F;
        float s2x = Mth.cos(spin) * 0.2F;
        float s2z = Mth.sin(spin) * 0.2F;
        float s3x = Mth.cos(spin + (float) (Math.PI / 2)) * 0.2F;
        float s3z = Mth.sin(spin + (float) (Math.PI / 2)) * 0.2F;
        float s4x = Mth.cos(spin + (float) (Math.PI * 3.0 / 2.0)) * 0.2F;
        float s4z = Mth.sin(spin + (float) (Math.PI * 3.0 / 2.0)) * 0.2F;
        float vStart = -1.0F + scroll;
        float vEnd = length * 2.5F + vStart;

        PoseStack.Pose pose = poseStack.last();
        vertex(consumer, pose, s1x, length, s1z, red, green, blue, 0.4999F, vEnd);
        vertex(consumer, pose, s1x, 0.0F, s1z, red, green, blue, 0.4999F, vStart);
        vertex(consumer, pose, s2x, 0.0F, s2z, red, green, blue, 0.0F, vStart);
        vertex(consumer, pose, s2x, length, s2z, red, green, blue, 0.0F, vEnd);
        vertex(consumer, pose, s3x, length, s3z, red, green, blue, 0.4999F, vEnd);
        vertex(consumer, pose, s3x, 0.0F, s3z, red, green, blue, 0.4999F, vStart);
        vertex(consumer, pose, s4x, 0.0F, s4z, red, green, blue, 0.0F, vStart);
        vertex(consumer, pose, s4x, length, s4z, red, green, blue, 0.0F, vEnd);
        float capV = tickCount % 2 == 0 ? 0.5F : 0.0F;
        vertex(consumer, pose, c1x, length, c1z, red, green, blue, 0.5F, capV + 0.5F);
        vertex(consumer, pose, c2x, length, c2z, red, green, blue, 1.0F, capV + 0.5F);
        vertex(consumer, pose, c4x, length, c4z, red, green, blue, 1.0F, capV);
        vertex(consumer, pose, c3x, length, c3z, red, green, blue, 0.5F, capV);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z,
                               int red, int green, int blue, float u, float v) {
        consumer.addVertex(pose, x, y, z)
                .setColor(red, green, blue, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(15728880)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    // ---------------------------------------------------------------- dolphin and piglin

    /** Dolphin: clear sight underwater. */
    @SubscribeEvent
    static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.WATER || !(event.getCamera().getEntity() instanceof Player player)
                || !MobEssence.is(player, MobEssence.DOLPHIN)) return;
        event.setNearPlaneDistance(-8.0F);
        event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), UNDERWATER_VIEW_DISTANCE));
        event.setCanceled(true);
    }

    /** Piglin: shivers now and then in the cold Overworld and End. */
    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.options.getCameraType().isFirstPerson()
                || !isShivering(minecraft.player)) return;
        if (minecraft.player.tickCount % SHIVER_PERIOD >= SHIVER_LENGTH) return;
        event.setYaw(event.getYaw() + (RANDOM.nextFloat() - 0.5F) * SHIVER_DEGREES);
        event.setPitch(event.getPitch() + (RANDOM.nextFloat() - 0.5F) * SHIVER_DEGREES);
    }

    /** Piglin: cold outside the Nether. Also shakes the player model, through a renderer mixin. */
    public static boolean isShivering(LivingEntity entity) {
        if (!MobEssence.is(entity, MobEssence.PIGLIN)) return false;
        var dimension = entity.level().dimension();
        return dimension == Level.OVERWORLD || dimension == Level.END;
    }
}
