package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModInfuserEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The first stage of an allay infuser's infusion, while the allay draws the player's experience into itself down the
 * lightning: the guardian's laser whine, growing louder and higher as it charges as the guardian's does, with the
 * beacon's hum underneath it. Both follow the allay and die away together as the stage ends.
 */
public class AllayBeamSound extends AbstractTickableSoundInstance {
    /** Which of the two sounds an instance is. */
    private enum Layer { LASER, HUM }

    private static final Map<ModInfuserEntity, AllayBeamSound> lasers = new WeakHashMap<>();
    private static final Map<ModInfuserEntity, AllayBeamSound> hums = new WeakHashMap<>();
    /** How long it takes to die away once the first stage ends. */
    private static final int FADE_TICKS = 15;
    /** The beacon's hum: how loud it is under the laser, rising a little as it charges. */
    private static final float HUM_QUIET = 0.5F, HUM_LOUD = 0.8F;

    private final ModInfuserEntity infuser;
    private final Layer layer;
    private int fading;
    private float fadeFrom;

    private AllayBeamSound(ModInfuserEntity infuser, Layer layer, SoundEvent sound) {
        super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.infuser = infuser;
        this.layer = layer;
        this.looping = true;
        this.delay = 0;
        this.volume = layer == Layer.LASER ? 0.5F : HUM_QUIET;
        // Heard at full strength wherever the listener is, as the guardian's is (it's their experience being drawn)
        this.attenuation = SoundInstance.Attenuation.NONE;
        follow();
    }

    /** Starts the laser and the hum for this infuser if its first stage is under way and they aren't already playing. */
    public static void keepPlaying(ModInfuserEntity infuser) {
        if (progress(infuser) < 0.0F) return;
        start(infuser, lasers, Layer.LASER, SoundEvents.GUARDIAN_ATTACK);
        // (The beacon's hum underneath it: off for now)
        // start(infuser, hums, Layer.HUM, SoundEvents.BEACON_AMBIENT);
    }

    private static void start(ModInfuserEntity infuser, Map<ModInfuserEntity, AllayBeamSound> playing, Layer layer,
                              SoundEvent event) {
        AllayBeamSound sound = playing.get(infuser);
        if (sound != null && !sound.isStopped()) return;
        sound = new AllayBeamSound(infuser, layer, event);
        playing.put(infuser, sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    /** How far through the first stage the infuser is, 0 to 1, or -1 when it isn't in it. */
    private static float progress(ModInfuserEntity infuser) {
        Level level = infuser.getLevel();
        if (level == null || infuser.isRemoved() || !infuser.hasAllay() || infuser.getGatherStart() <= 0) return -1.0F;
        return Math.min(1.0F, (level.getGameTime() - infuser.getGatherStart()) / (float) ModInfuserEntity.GATHER_TICKS);
    }

    private void follow() {
        Vec3 at = Vec3.atLowerCornerOf(infuser.getBlockPos()).add(infuser.allayPos);
        x = at.x;
        y = at.y + 0.3;
        z = at.z;
    }

    @Override
    public void tick() {
        float progress = progress(infuser);
        if (progress < 0.0F) {
            // The stage is over: it dies away over FADE_TICKS rather than cutting off
            if (infuser.isRemoved() || fading >= FADE_TICKS) {
                stop();
                return;
            }
            if (fading == 0) fadeFrom = volume;
            fading++;
            volume = fadeFrom * (1.0F - fading / (float) FADE_TICKS);
            follow();
            return;
        }
        fading = 0;
        follow();
        if (layer == Layer.LASER) {
            // As the guardian's: louder (with the square of how charged it is) and higher as it goes, but heard from
            // the start
            volume = 0.5F + 0.5F * progress * progress;
            pitch = 0.7F + 0.5F * progress;
        } else {
            // The beacon's hum, steady underneath, swelling a little
            volume = HUM_QUIET + (HUM_LOUD - HUM_QUIET) * progress;
            pitch = 1.0F;
        }
    }
}
