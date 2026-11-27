package com.clonewars.streamend.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** A small, slow, gently swaying bubble that fades out. Client-only. */
public class BactaBubbleParticle extends TextureSheetParticle {
    private static final double RISE_SPEED = 0.015;
    private final double swayOffset;

    protected BactaBubbleParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z);
        this.pickSprite(sprites);
        this.lifetime = 18 + this.random.nextInt(13);
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.quadSize = 0.035F + this.random.nextFloat() * 0.03F;
        this.alpha = 0.8F;
        this.swayOffset = this.random.nextDouble() * Math.PI * 2.0;
        this.xd = 0.0;
        this.yd = RISE_SPEED;
        this.zd = 0.0;
    }

    @Override
    public void tick() {
        super.tick();
        // Re-apply velocity every tick so the default drag never slows the rise.
        this.xd = Math.sin(this.age * 0.35 + swayOffset) * 0.002;
        this.zd = Math.cos(this.age * 0.3 + swayOffset) * 0.002;
        this.yd = RISE_SPEED;
        this.alpha = 0.8F * (1.0F - 0.7F * ((float) this.age / (float) this.lifetime));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return new BactaBubbleParticle(level, x, y, z, sprites);
        }
    }
}
