package com.wrights.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
//? if >=26.1 {
/*import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.util.RandomSource;
*///?} else {
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
//?}

/** A splinter of the fuel that burns in a Crystal Generator: it drifts up and out, turns a little, and fades. */
//? if >=26.1 {
/*final class SplinterParticle extends SingleQuadParticle {
    private SplinterParticle(SpriteSet sprites, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
        super(level, x, y, z, sprites.get(level.getRandom()));
        start(dx, dy, dz);
    }

    @Override
    protected int getLightCoords(float partialTick) { return PartModels.FULL_BRIGHT; }

    @Override
    protected Layer getLayer() { return Layer.TRANSLUCENT; }

    // A splinter of amethyst as it is found: the same, in a darker violet.
    record Amethyst(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz, RandomSource random) {
            return amethyst(new SplinterParticle(sprites, level, x, y, z, dx, dy, dz));
        }
    }

    record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz, RandomSource random) {
            return new SplinterParticle(sprites, level, x, y, z, dx, dy, dz);
        }
    }
*///?} else {
final class SplinterParticle extends TextureSheetParticle {
    private SplinterParticle(SpriteSet sprites, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
        super(level, x, y, z);
        start(dx, dy, dz);
        pickSprite(sprites);
    }

    @Override
    protected int getLightColor(float partialTick) { return PartModels.FULL_BRIGHT; }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    /** A splinter of amethyst as it is found: the same, in a darker violet. */
    record Amethyst(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
            return amethyst(new SplinterParticle(sprites, level, x, y, z, dx, dy, dz));
        }
    }

    record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
            return new SplinterParticle(sprites, level, x, y, z, dx, dy, dz);
        }
    }
//?}

    private float spin;

    private static SplinterParticle amethyst(SplinterParticle splinter) {
        splinter.setColor(0.62F, 0.42F, 0.86F);
        return splinter;
    }

    private void start(double dx, double dy, double dz) {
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
}
