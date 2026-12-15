package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Attraction's sound (client only): a breeze's inhale as the box starts drawing items in, then a rush of wind (the
 * elytra's, pitched up to the breeze's airy register) looping from the box for as long as it pulls. The wind fades in
 * as the box starts and out once it stops (see {@link ShulkerBoxBehaviour#VACUUM_EVENT}), ending on a breeze's slide, or at once (and
 * silently) if the box goes.
 */
public final class AttractionSound extends AbstractTickableSoundInstance {
    private static final float VOLUME = 0.35F;
    /** The wind's pitch: up from the elytra's deep rush to about the breeze's. */
    private static final float WIND_PITCH = 1.5F;
    private static final float INHALE_VOLUME = 0.6F;
    /** The wind swells in under the inhale over about a second, and dies away faster once the box stops. */
    private static final float FADE_IN_PER_TICK = 0.0175F;
    private static final float FADE_OUT_PER_TICK = 0.07F;
    /** The one sound each box is playing, so a box never plays two at once. */
    private static final Map<ShulkerBoxBlockEntity, AttractionSound> PLAYING = new WeakHashMap<>();

    /**
     * How far the wind carries, as any block sound does. The elytra's wind is a stereo sound, which the sound engine
     * plays at full volume wherever the listener is (only mono sounds fade with distance), so it's faded here instead.
     */
    private static final double RANGE = 16.0;

    private final ShulkerBoxBlockEntity box;
    /** The wind's own swell and fade, before distance. */
    private float swell = 0.01F;

    private AttractionSound(ShulkerBoxBlockEntity box) {
        super(FunkysEnchants.ATTRACTION_WIND.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.box = box;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01F;
        this.pitch = WIND_PITCH;
        this.x = box.getBlockPos().getX() + 0.5;
        this.y = box.getBlockPos().getY() + 0.5;
        this.z = box.getBlockPos().getZ() + 0.5;
    }

    /**
     * Starts the box's sound: the inhale, then the wind. If its wind is still fading out from the last pull, it just
     * fades back up, with no second inhale.
     */
    public static void play(ShulkerBoxBlockEntity box) {
        AttractionSound playing = PLAYING.get(box);
        if (playing != null && !playing.isStopped()) return;
        if (box.getLevel() != null) {
            var pos = box.getBlockPos();
            box.getLevel().playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BREEZE_INHALE,
                    SoundSource.BLOCKS, INHALE_VOLUME, 0.9F + box.getLevel().random.nextFloat() * 0.2F, false);
        }
        AttractionSound sound = new AttractionSound(box);
        PLAYING.put(box, sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    @Override
    public void tick() {
        if (box.isRemoved() || box.getLevel() != Minecraft.getInstance().level) {
            stop();
            return;
        }
        if (((ShulkerBoxBehaviour.Lid) box).funkysenchants$vacuuming()) {
            swell = Math.min(VOLUME, swell + FADE_IN_PER_TICK);
        } else {
            swell -= FADE_OUT_PER_TICK;
            if (swell <= 0.0F) {
                swell = 0.0F;
                volume = 0.0F;
                stop();
                // And a breeze's slide as the wind dies away
                box.getLevel().playLocalSound(x, y, z, SoundEvents.BREEZE_SLIDE, SoundSource.BLOCKS, INHALE_VOLUME,
                        0.9F + box.getLevel().random.nextFloat() * 0.2F, false);
                return;
            }
        }
        // Quieter the further off the listener is, fading out entirely at the range, as a mono sound would
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(
                new net.minecraft.world.phys.Vec3(x, y, z));
        volume = swell * (float) Math.max(0.0, 1.0 - distance / RANGE);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
