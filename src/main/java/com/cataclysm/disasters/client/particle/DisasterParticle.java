package com.cataclysm.disasters.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Data-driven particle covering every disaster effect (behaviour selected by {@link Kind}). */
public class DisasterParticle extends TextureSheetParticle {
    public enum Kind { DEBRIS, DUST, ASH, EMBER, SMOKE, SNOW, SAND, HAIL, RAIN, SPRAY, LEAF, FUNNEL, SHOCKWAVE, FLAME, ROCK }

    private final Kind kind;
    private final SpriteSet sprites;
    private final float baseSize;
    private final float spin;
    private final float startAlpha;

    protected DisasterParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, Kind kind, SpriteSet sprites) {
        super(level, x, y, z, 0, 0, 0);
        this.kind = kind;
        this.sprites = sprites;
        this.xd = vx; this.yd = vy; this.zd = vz;
        this.hasPhysics = false;
        this.friction = 0.98f;
        this.gravity = 0;
        float s;
        float a = 1f;
        switch (kind) {
            case DEBRIS -> { s = 0.12f + random.nextFloat() * 0.18f; lifetime = 50 + random.nextInt(40); gravity = 0.9f; hasPhysics = true; }
            case DUST -> { s = 1.2f + random.nextFloat() * 2.2f; lifetime = 60 + random.nextInt(60); a = 0.55f; setColor(0.75f + random.nextFloat() * 0.1f, 0.66f, 0.55f); }
            case ASH -> { s = 0.035f + random.nextFloat() * 0.05f; lifetime = 140 + random.nextInt(100); gravity = 0.015f; a = 0.85f; float gr = 0.22f + random.nextFloat() * 0.12f; setColor(gr, gr * 0.97f, gr * 0.95f); }
            case EMBER -> { s = 0.05f + random.nextFloat() * 0.06f; lifetime = 30 + random.nextInt(40); gravity = -0.01f; }
            case SMOKE -> { s = 1.0f + random.nextFloat() * 1.5f; lifetime = 90 + random.nextInt(80); a = 0.75f; float g = 0.18f + random.nextFloat() * 0.15f; setColor(g, g, g * 0.95f); }
            case SNOW -> { s = 0.07f + random.nextFloat() * 0.07f; lifetime = 50 + random.nextInt(30); gravity = 0.05f; hasPhysics = true; }
            case SAND -> { s = 0.04f + random.nextFloat() * 0.04f; lifetime = 30 + random.nextInt(25); gravity = 0.02f; }
            case HAIL -> { s = 0.05f + random.nextFloat() * 0.06f; lifetime = 18 + random.nextInt(12); gravity = 1f; hasPhysics = true; }
            case RAIN -> { s = 0.05f; lifetime = 24; gravity = 0; a = 0.38f; hasPhysics = true; setColor(0.85f, 0.9f, 1f); }
            case SPRAY -> { s = 0.8f + random.nextFloat() * 1.4f; lifetime = 30 + random.nextInt(30); gravity = 0.08f; a = 0.7f; }
            case LEAF -> { s = 0.12f + random.nextFloat() * 0.08f; lifetime = 80 + random.nextInt(60); gravity = 0.03f; }
            case FUNNEL -> { s = 2.5f + random.nextFloat() * 3.5f; lifetime = 30 + random.nextInt(25); a = 0.65f; }
            case SHOCKWAVE -> { s = 1f; lifetime = 22; a = 0.9f; }
            case FLAME -> { s = 0.5f + random.nextFloat() * 0.9f; lifetime = 14 + random.nextInt(12); gravity = -0.02f; a = 0.95f; }
            case ROCK -> { s = 0.1f + random.nextFloat() * 0.12f; lifetime = 60; gravity = 1.0f; hasPhysics = true; }
            default -> s = 0.2f;
        }
        if (kind == Kind.SHOCKWAVE) { baseSize = (float) Math.max(1, vx * 6 + vy * 6 + vz * 6 + 4); xd = yd = zd = 0; }
        else baseSize = s;
        this.quadSize = s;
        this.alpha = a;
        this.startAlpha = a;
        this.spin = (random.nextFloat() - 0.5f) * (kind == Kind.DEBRIS || kind == Kind.LEAF || kind == Kind.ROCK ? 0.6f : kind == Kind.SMOKE || kind == Kind.DUST || kind == Kind.FUNNEL ? 0.04f : 0);
        this.roll = random.nextFloat() * Mth.TWO_PI;
        this.oRoll = roll;
        pickSprite(sprites);
    }

    @Override
    public void tick() {
        oRoll = roll;
        roll += spin;
        super.tick();
        float life = age / (float) lifetime;
        switch (kind) {
            case DUST, SMOKE, FUNNEL, SPRAY -> {
                quadSize = baseSize * (1 + life * (kind == Kind.SMOKE ? 2.5f : 1.2f));
                alpha = startAlpha * (1 - life) * Math.min(1, life * 6);
                if (kind == Kind.SMOKE) yd += 0.002;
            }
            case SHOCKWAVE -> { quadSize = baseSize * (0.2f + life * 1.6f); alpha = startAlpha * (1 - life); }
            case FLAME -> {
                setSpriteFromAge(sprites);
                quadSize = baseSize * (float) Math.sin(Math.min(1, life * 1.2f) * Math.PI) * 1.3f + 0.05f;
                alpha = startAlpha * (1 - life * life);
                xd *= 0.9; zd *= 0.9;
            }
            case ROCK -> { if (onGround) { xd *= 0.6; zd *= 0.6; if (age < lifetime - 10) age = lifetime - 10; } }
            case EMBER -> { alpha = (1 - life) * (0.6f + 0.4f * random.nextFloat()); xd += (random.nextFloat() - 0.5f) * 0.01f; }
            case ASH, LEAF -> { xd += (random.nextFloat() - 0.5f) * 0.004; zd += (random.nextFloat() - 0.5f) * 0.004; alpha = Math.min(1, (1 - life) * 4); }
            case SNOW, SAND -> alpha = Math.min(1, (1 - life) * 5);
            case RAIN -> { if (onGround) remove(); }
            default -> {}
        }
        if (onGround && (kind == Kind.SNOW || kind == Kind.HAIL)) { xd *= 0.5; zd *= 0.5; if (age < lifetime - 4) age = lifetime - 4; }
    }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    @Override
    protected int getLightColor(float pt) {
        if (kind == Kind.EMBER || kind == Kind.FLAME) return 0xF000F0;
        int l = super.getLightColor(pt);
        if (kind == Kind.SHOCKWAVE) return 0xF000F0;
        return l;
    }

    @Override
    public void render(VertexConsumer vc, Camera camera, float pt) {
        if (kind == Kind.SHOCKWAVE) {
            // flat on the ground
            Quaternionf q = new Quaternionf().rotationX(-Mth.HALF_PI);
            renderRotatedQuad(vc, camera, q, pt);
            return;
        }
        if (kind == Kind.RAIN) {
            renderStreak(vc, camera, pt);
            return;
        }
        super.render(vc, camera, pt);
    }

    /** Velocity-aligned streak for torrential rain. */
    private void renderStreak(VertexConsumer vc, Camera camera, float pt) {
        var cam = camera.getPosition();
        float x = (float) (Mth.lerp(pt, xo, this.x) - cam.x), y = (float) (Mth.lerp(pt, yo, this.y) - cam.y), z = (float) (Mth.lerp(pt, zo, this.z) - cam.z);
        Vector3f dir = new Vector3f((float) xd, (float) yd, (float) zd);
        if (dir.lengthSquared() < 1e-6) dir.set(0, -1, 0);
        dir.normalize().mul(0.9f);
        Vector3f toCam = new Vector3f(x, y, z).normalize();
        Vector3f side = new Vector3f(dir).cross(toCam).normalize().mul(0.012f);
        int light = getLightColor(pt);
        float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
        vc.addVertex(x - side.x, y - side.y, z - side.z).setUv(u1, v1).setColor(rCol, gCol, bCol, alpha).setLight(light);
        vc.addVertex(x - side.x - dir.x, y - side.y - dir.y, z - side.z - dir.z).setUv(u1, v0).setColor(rCol, gCol, bCol, alpha).setLight(light);
        vc.addVertex(x + side.x - dir.x, y + side.y - dir.y, z + side.z - dir.z).setUv(u0, v0).setColor(rCol, gCol, bCol, alpha).setLight(light);
        vc.addVertex(x + side.x, y + side.y, z + side.z).setUv(u0, v1).setColor(rCol, gCol, bCol, alpha).setLight(light);
    }

    public record Provider(SpriteSet sprites, Kind kind) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            var soft = com.cataclysm.disasters.client.fx.SoftParticles.kindFor(type);
            if (soft != null) { com.cataclysm.disasters.client.fx.SoftParticles.spawn(soft, x, y, z, vx, vy, vz); return null; }
            return new DisasterParticle(level, x, y, z, vx, vy, vz, kind, sprites);
        }
    }
}
