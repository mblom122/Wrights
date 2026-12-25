package com.wrights.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.SimpleParticleType;

/** A splinter of the crystal that burns in a Crystal Generator: it drifts up and out, turns a little, and fades. */
final class SplinterParticle extends TextureSheetParticle {
    private final float spin;

    private SplinterParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
        super(level, x, y, z);
        xd = dx;
        yd = dy;
        zd = dz;
        lifetime = 22 + random.nextInt(18);
        quadSize = 0.022F + random.nextFloat() * 0.018F;
        roll = random.nextFloat() * 6.28F;
        oRoll = roll;
        spin = (random.nextFloat() - 0.5F) * 0.14F;
        hasPhysics = false;
    }

    @Override
    public void tick() {
        super.tick();
        oRoll = roll;
        roll += spin;
        float t = (float) age / lifetime;
        alpha = t < 0.5F ? 1.0F : Math.max(0.0F, 2.0F - 2.0F * t);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return PartModels.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
            var splinter = new SplinterParticle(level, x, y, z, dx, dy, dz);
            splinter.pickSprite(sprites);
            return splinter;
        }
    }
}
