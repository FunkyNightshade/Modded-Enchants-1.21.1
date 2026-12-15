package net.funky_nightshade.funkysenchants;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * Attraction's mote: a white speck of redstone dust (dust's own sprites, shrinking as it goes) that flies in a straight
 * line at the speed it's sent with, for {@link ShulkerBoxBehaviour#MOTE_TICKS} ticks: sent from its start toward the box's middle at
 * (middle - start) / MOTE_TICKS, it ends there. Vanilla dust can't do this, since it scatters and slows what it's sent.
 */
public class AttractionMoteParticle extends TextureSheetParticle {

    private final SpriteSet sprites;

    protected AttractionMoteParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
                                     SpriteSet sprites, boolean varied) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        this.friction = 1.0F;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.lifetime = ShulkerBoxBehaviour.MOTE_TICKS;
        this.rCol = 1.0F;
        this.gCol = 1.0F;
        this.bCol = 1.0F;
        this.quadSize *= 0.75F;
        // The air squeezed out as the lid seals: each a little bigger or smaller, so the burst looks natural
        if (varied) {
            this.quadSize *= 0.75F + this.random.nextFloat() * 0.5F;
            // Blown out fast, slowing each tick
            this.friction = ShulkerBoxBehaviour.SEAL_FRICTION;
        }
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        setSpriteFromAge(sprites);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final boolean varied;

        public Provider(SpriteSet sprites) {
            this(sprites, false);
        }

        private Provider(SpriteSet sprites, boolean varied) {
            this.sprites = sprites;
            this.varied = varied;
        }

        /** The sealing motes: the same, but each a random size. */
        public static Provider sealing(SpriteSet sprites) {
            return new Provider(sprites, true);
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xd, double yd, double zd) {
            return new AttractionMoteParticle(level, x, y, z, xd, yd, zd, sprites, varied);
        }
    }
}
