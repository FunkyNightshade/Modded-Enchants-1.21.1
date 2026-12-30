package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Tracer on the client: the player's own traced tridents and dropped items glow (the Spectral arrow outline, so it
 * shows through walls; see the Minecraft mixin), and the path each trident flies is traced behind it, like a Residual Harm arrow's
 * trail. Each stretch of the trail glitters for {@link #TRAIL_TICKS} after the trident passed, then dissipates, so
 * the trail fades out behind it and is gone shortly after it lands (a fall after hitting a mob is traced too). A
 * Loyalty trident's flight home isn't traced.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class TracerClient {
    /** A trident or item not mentioned by the server for this long has been picked up, or isn't traced any more. */
    private static final int FORGET_TICKS = TracerEffect.REMIND_INTERVAL * 3 + 5;
    /** How long each stretch of the trail lasts after the trident passed it. */
    private static final int TRAIL_TICKS = 40;
    /** Distance between the trail's points, in blocks. */
    private static final double POINT_SPACING = 0.25;
    /** Each tick a particle goes on every this-many-th trail point, shifting along by one, so the trail glitters. */
    private static final int GLITTER_SPACING = 8;
    private static final DustParticleOptions DUST =
            new DustParticleOptions(Vec3.fromRGB24(0x5FE8D8).toVector3f(), 0.8F);

    private static final Map<Integer, Traced> TRACED = new HashMap<>();

    private static final class Traced {
        long lastHeard;
        /** Oldest first, so the ones that have dissipated are always at the front. */
        final List<Point> path = new ArrayList<>();
    }

    private record Point(Vec3 position, long tracedAt) {}

    private TracerClient() {}

    static void onTraced(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Traced traced = TRACED.computeIfAbsent(entityId, id -> new Traced());
        traced.lastHeard = level.getGameTime();
        // Heard of just after the throw: the trail starts where it left the hand
        if (traced.path.isEmpty() && level.getEntity(entityId) instanceof ThrownTrident trident) {
            traced.path.add(new Point(new Vec3(trident.xo, trident.yo, trident.zo), level.getGameTime()));
        }
    }

    /** Whether this is a traced trident or dropped item, which glows for this player. */
    public static boolean isTraced(Entity entity) {
        return (entity instanceof ThrownTrident || entity instanceof net.minecraft.world.entity.item.ItemEntity)
                && TRACED.containsKey(entity.getId());
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            TRACED.clear();
            return;
        }
        long now = level.getGameTime();
        Iterator<Map.Entry<Integer, Traced>> iterator = TRACED.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Traced> entry = iterator.next();
            Traced traced = entry.getValue();
            if (now - traced.lastHeard > FORGET_TICKS) {
                iterator.remove();
                continue;
            }
            if (!(level.getEntity(entry.getKey()) instanceof ThrownTrident trident)) continue;
            record(trident, traced, now);
            dissipate(traced, now);
            draw(level, traced, now);
        }
    }

    /** Adds where the trident has got to since last tick, filled in evenly so fast stretches aren't gappy. */
    private static void record(ThrownTrident trident, Traced traced, long now) {
        // Flying home on Loyalty: that's not where it went, so it's left off
        if (trident.isNoPhysics()) return;
        Vec3 position = trident.position();
        if (traced.path.isEmpty()) {
            traced.path.add(new Point(position, now));
            return;
        }
        Vec3 last = traced.path.get(traced.path.size() - 1).position();
        double distance = last.distanceTo(position);
        if (distance < POINT_SPACING) return;
        Vec3 step = position.subtract(last).scale(POINT_SPACING / distance);
        int steps = (int) (distance / POINT_SPACING);
        for (int i = 1; i <= steps; i++) {
            traced.path.add(new Point(last.add(step.scale(i)), now));
        }
    }

    /** Drops the stretches traced too long ago. The newest point is kept, so the next stretch carries on from it. */
    private static void dissipate(Traced traced, long now) {
        int expired = 0;
        while (expired < traced.path.size() - 1 && now - traced.path.get(expired).tracedAt() >= TRAIL_TICKS) expired++;
        if (expired > 0) traced.path.subList(0, expired).clear();
    }

    // Forced, so the far end of a long trail still shows
    private static void draw(ClientLevel level, Traced traced, long now) {
        for (int i = (int) (now % GLITTER_SPACING); i < traced.path.size(); i += GLITTER_SPACING) {
            Point point = traced.path.get(i);
            if (now - point.tracedAt() >= TRAIL_TICKS) continue; // the last point, kept only to carry on from
            Vec3 at = point.position();
            level.addParticle(DUST, true, at.x, at.y, at.z, 0.0, 0.0, 0.0);
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        TRACED.clear();
    }
}
