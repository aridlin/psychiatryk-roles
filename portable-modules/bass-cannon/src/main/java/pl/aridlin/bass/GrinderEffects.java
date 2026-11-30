package pl.aridlin.bass;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

final class GrinderEffects {
    static final class Motor extends AbstractTickableSoundInstance {
        private final BoomboxEntity cabinet;
        private float intensity;

        Motor(BoomboxEntity cabinet) {
            super(BassMod.GRINDER_SOUND.get(), SoundSource.BLOCKS, RandomSource.create());
            this.cabinet = cabinet;
            var pos = cabinet.getBlockPos();
            x = pos.getX()+.5; y = pos.getY()+.69; z = pos.getZ()+.5;
            volume = .01f;
            pitch = .96f;
            looping = true;
            delay = 0;
        }

        @Override public boolean canStartSilent() { return true; }

        @Override public void tick() {
            if (cabinet.isRemoved() || cabinet.getLevel() != net.minecraft.client.Minecraft.getInstance().level) {
                stop();
                return;
            }
            float desired = cabinet.hasVisual(BoomboxEntity.ACTIVE) ? .16f
                : cabinet.hasVisual(BoomboxEntity.ECHO) ? .087f : 0;
            intensity += (desired - intensity) * .22f;
            volume = intensity * BassClient.motorMix();
            if (intensity < .003f && desired == 0) stop();
            pitch += ((desired > .1 ? 1.0f : .87f) - pitch) * .10f;
        }
    }

    static final class Droplet extends TextureSheetParticle {
        private boolean landed;

        Droplet(ClientLevel level,double x,double y,double z,double vx,double vy,double vz,SpriteSet sprites) {
            super(level,x,y,z);
            this.xd = vx * .68;
            this.yd = .09 + Math.abs(vy) * .7;
            this.zd = vz * .68;
            this.gravity = .58f;
            this.friction = .92f;
            this.lifetime = 17 + random.nextInt(12);
            this.quadSize = .045f + random.nextFloat()*.042f;
            this.setColor(.67f + random.nextFloat()*.16f,.10f,.125f);
            this.pickSprite(sprites);
        }

        @Override public void tick() {
            super.tick();
            if (onGround && !landed) {
                landed = true;
                quadSize *= 1.3f;
                gravity = 1.2f;
                xd = 0; zd = 0;
            }
            if (age > lifetime * .55f) setAlpha(Math.max(0, 1 - (age - lifetime*.55f)/(lifetime*.45f)));
        }

        @Override public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }

    record Factory(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override public Particle createParticle(SimpleParticleType type,ClientLevel level,double x,double y,double z,
                                                 double vx,double vy,double vz) {
            return new Droplet(level,x,y,z,vx,vy,vz,sprites);
        }
    }
}
