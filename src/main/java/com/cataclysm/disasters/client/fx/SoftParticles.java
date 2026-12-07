package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.registry.ModParticles;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;

/**
 * Film-style volumetric sprites for smoke, dust, flame, spray and funnel debris. The vanilla particle atlas is
 * nearest-filtered and depth-writing, which turns big billowing puffs into hard-edged pixel squares; these use a
 * dedicated linearly-filtered 512px sheet, are sorted back-to-front every frame, never write depth (so layered
 * puffs blend into one soft volume), fade out as they approach the lens, and burn additively for fire.
 */
public final class SoftParticles {
    public enum Kind { SMOKE, DUST, FLAME, SPRAY, FUNNEL }

    private static final ResourceLocation SHEET = NaturalDisasters.id("textures/environment/soft_particles.png");
    private static final int MAX = 4096;
    private static final RandomSource R = RandomSource.create();

    private static final double[] px = new double[MAX], py = new double[MAX], pz = new double[MAX];
    private static final double[] ox = new double[MAX], oy = new double[MAX], oz = new double[MAX];
    private static final double[] vx = new double[MAX], vy = new double[MAX], vz = new double[MAX];
    private static final float[] size = new float[MAX], base = new float[MAX], alpha = new float[MAX], startAlpha = new float[MAX];
    private static final float[] roll = new float[MAX], oRoll = new float[MAX], spin = new float[MAX];
    private static final float[] r = new float[MAX], g = new float[MAX], b = new float[MAX], gravity = new float[MAX], heat = new float[MAX], heat0 = new float[MAX];
    private static final int[] age = new int[MAX], life = new int[MAX], light = new int[MAX], cell = new int[MAX];
    private static final Kind[] kind = new Kind[MAX];
    private static int count;
    private static ClientLevel lastLevel;
    private static final long[] order = new long[MAX];

    private SoftParticles() {}

    /** The soft kind a registered particle type maps to, or null when it stays a vanilla-style particle. */
    public static Kind kindFor(ParticleOptions o) {
        if (!com.cataclysm.disasters.config.DisasterConfig.get().softParticles) return null;
        if (o == ModParticles.SMOKE) return Kind.SMOKE;
        if (o == ModParticles.DUST) return Kind.DUST;
        if (o == ModParticles.FIRE_TONGUE) return Kind.FLAME;
        if (o == ModParticles.SPRAY) return Kind.SPRAY;
        if (o == ModParticles.FUNNEL) return Kind.FUNNEL;
        return null;
    }

    public static void clear() { count = 0; }

    public static void spawn(Kind k, double x, double y, double z, double dx, double dy, double dz) { spawn(k, x, y, z, dx, dy, dz, 1); }

    public static void spawn(Kind k, double x, double y, double z, double dx, double dy, double dz, float scale) {
        spawnTinted(k, x, y, z, dx, dy, dz, scale, -1, 0, 0, 0);
    }

    /**
     * Full-control spawn: {@code cr < 0} keeps the kind's own palette; {@code glow} (0..1) makes the puff
     * self-illuminated (fire-lit smoke, glowing steam) fading over its life.
     */
    public static void spawnTinted(Kind k, double x, double y, double z, double dx, double dy, double dz, float scale, float cr, float cg, float cb, float glow) {
        if (count >= MAX) return;
        int i = count++;
        px[i] = ox[i] = x; py[i] = oy[i] = y; pz[i] = oz[i] = z;
        vx[i] = dx; vy[i] = dy; vz[i] = dz;
        kind[i] = k; age[i] = 0; gravity[i] = 0;
        r[i] = g[i] = b[i] = 1;
        float s, a;
        switch (k) {
            case SMOKE -> {
                s = 1.1f + R.nextFloat() * 1.6f; life[i] = 110 + R.nextInt(90); a = 0.7f;
                float v = 0.2f + R.nextFloat() * 0.16f; r[i] = v; g[i] = v * 0.97f; b[i] = v * 0.94f;
                cell[i] = R.nextInt(4);
            }
            case DUST -> {
                s = 1.3f + R.nextFloat() * 2.4f; life[i] = 70 + R.nextInt(70); a = 0.5f;
                r[i] = 0.8f + R.nextFloat() * 0.08f; g[i] = 0.7f; b[i] = 0.57f; cell[i] = 4 + R.nextInt(2);
            }
            case FLAME -> { s = 0.55f + R.nextFloat() * 0.9f; life[i] = 16 + R.nextInt(12); a = 1f; gravity[i] = -0.02f; cell[i] = 6; }
            case SPRAY -> { s = 0.9f + R.nextFloat() * 1.5f; life[i] = 32 + R.nextInt(30); a = 0.62f; gravity[i] = 0.06f; cell[i] = 10 + R.nextInt(2); }
            default -> {
                s = 2.6f + R.nextFloat() * 3.6f; life[i] = 32 + R.nextInt(26); a = 0.6f;
                float v = 0.42f + R.nextFloat() * 0.1f; r[i] = v; g[i] = v * 0.98f; b[i] = v * 0.95f; cell[i] = 12 + R.nextInt(2);
            }
        }
        s *= scale;
        if (cr >= 0) { r[i] = cr; g[i] = cg; b[i] = cb; }
        heat0[i] = glow;
        heat[i] = glow;
        base[i] = size[i] = s; alpha[i] = 0; startAlpha[i] = a;
        roll[i] = oRoll[i] = k == Kind.FLAME ? 0 : R.nextFloat() * Mth.TWO_PI;
        spin[i] = k == Kind.FLAME ? 0 : (R.nextFloat() - 0.5f) * 0.03f;
        light[i] = 0xF000F0;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) { lastLevel = level; count = 0; }
        if (level == null || mc.isPaused()) return;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count; i++) {
            if (++age[i] >= life[i]) { remove(i); i--; continue; }
            ox[i] = px[i]; oy[i] = py[i]; oz[i] = pz[i]; oRoll[i] = roll[i];
            roll[i] += spin[i];
            vy[i] -= 0.04 * gravity[i];
            px[i] += vx[i]; py[i] += vy[i]; pz[i] += vz[i];
            double f = kind[i] == Kind.FLAME ? 0.9 : 0.97;
            vx[i] *= f; vy[i] *= 0.98; vz[i] *= f;
            float t = age[i] / (float) life[i];
            switch (kind[i]) {
                case FLAME -> {
                    size[i] = base[i] * (float) Math.sin(Math.min(1, t * 1.25f) * Math.PI) * 1.35f + 0.05f;
                    alpha[i] = startAlpha[i] * (1 - t * t);
                    cell[i] = 6 + Math.min(3, (int) (t * 4));
                }
                case SMOKE -> {
                    size[i] = base[i] * (1 + t * 2.8f);
                    alpha[i] = startAlpha[i] * (1 - t) * Math.min(1, t * 5);
                    vy[i] += 0.0022;
                }
                default -> {
                    size[i] = base[i] * (1 + t * 1.3f);
                    alpha[i] = startAlpha[i] * (1 - t) * Math.min(1, t * 6);
                }
            }
            if (kind[i] != Kind.FLAME && (age[i] & 3) == (i & 3)) {
                light[i] = LevelRenderer.getLightColor(level, mp.set(px[i], py[i], pz[i]));
                // Eruption columns are underlit by the vent: smoke close to the glow source burns orange.
                float h = 0;
                Vec3 gp = Atmosphere.glowPos;
                if (gp != null && kind[i] == Kind.SMOKE && Atmosphere.glowStrength > 0.02f) {
                    double ddx = px[i] - gp.x, ddz = pz[i] - gp.z, ddy = py[i] - gp.y;
                    double d = Math.sqrt(ddx * ddx + ddz * ddz + (ddy > 0 ? ddy * ddy * 0.25 : ddy * ddy * 4));
                    h = Mth.clamp(1 - (float) d / 75f, 0, 1);
                    h = h * h * Math.min(1, Atmosphere.glowStrength * 1.6f);
                }
                float own = heat0[i] * (1 - t) * (1 - t);
                heat[i] = Math.max(h, own);
            }
        }
    }

    private static void remove(int i) {
        int last = --count;
        if (i == last) return;
        px[i] = px[last]; py[i] = py[last]; pz[i] = pz[last];
        ox[i] = ox[last]; oy[i] = oy[last]; oz[i] = oz[last];
        vx[i] = vx[last]; vy[i] = vy[last]; vz[i] = vz[last];
        size[i] = size[last]; base[i] = base[last]; alpha[i] = alpha[last]; startAlpha[i] = startAlpha[last];
        roll[i] = roll[last]; oRoll[i] = oRoll[last]; spin[i] = spin[last];
        r[i] = r[last]; g[i] = g[last]; b[i] = b[last]; gravity[i] = gravity[last]; heat[i] = heat[last]; heat0[i] = heat0[last];
        age[i] = age[last]; life[i] = life[last]; light[i] = light[last]; cell[i] = cell[last]; kind[i] = kind[last];
    }

    public static void render(WorldRenderContext ctx) {
        if (count == 0) return;
        Minecraft mc = Minecraft.getInstance();
        Camera camera = ctx.camera();
        Vec3 cam = camera.getPosition();
        float pt = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
        Vector3f look = camera.getLookVector();

        int n = 0;
        for (int i = 0; i < count; i++) {
            double x = Mth.lerp(pt, ox[i], px[i]) - cam.x, y = Mth.lerp(pt, oy[i], py[i]) - cam.y, z = Mth.lerp(pt, oz[i], pz[i]) - cam.z;
            if (x * look.x + y * look.y + z * look.z < -size[i] * 1.5) continue; // behind the lens
            float d2 = (float) (x * x + y * y + z * z);
            order[n++] = ((long) Float.floatToIntBits(d2) << 32) | i;
        }
        if (n == 0) return;
        Arrays.sort(order, 0, n);

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        ctx.lightmapTextureManager().turnOnLightLayer();
        mc.gameRenderer.overlayTexture().setupOverlayColor();
        Quaternionf rot = camera.rotation();
        Vector3f left = camera.getLeftVector();
        Vector3f flameRight = new Vector3f(-left.x, 0, -left.z);
        if (flameRight.lengthSquared() < 1e-4) flameRight.set(1, 0, 0);
        flameRight.normalize();

        // Pass 1: scattering media (smoke, dust, spray, funnel) far-to-near with alpha blending.
        VertexConsumer vc = buffers.getBuffer(Types.SOFT);
        for (int k = n - 1; k >= 0; k--) {
            int i = (int) order[k];
            if (kind[i] != Kind.FLAME) quad(vc, i, pt, cam, rot, null);
        }
        buffers.endBatch(Types.SOFT);
        // Pass 2: fire is emissive — additive, upright, always full-bright.
        vc = buffers.getBuffer(Types.GLOW);
        for (int k = n - 1; k >= 0; k--) {
            int i = (int) order[k];
            if (kind[i] == Kind.FLAME) quad(vc, i, pt, cam, rot, flameRight);
        }
        buffers.endBatch(Types.GLOW);

        mc.gameRenderer.overlayTexture().teardownOverlayColor();
        ctx.lightmapTextureManager().turnOffLightLayer();
    }

    private static final Vector3f[] CORNERS = { new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f() };
    private static final float[][] OFF = { {-1, -1}, {-1, 1}, {1, 1}, {1, -1} };

    private static void quad(VertexConsumer vc, int i, float pt, Vec3 cam, Quaternionf rot, Vector3f upright) {
        float x = (float) (Mth.lerp(pt, ox[i], px[i]) - cam.x), y = (float) (Mth.lerp(pt, oy[i], py[i]) - cam.y), z = (float) (Mth.lerp(pt, oz[i], pz[i]) - cam.z);
        float s = size[i];
        float dist = Mth.sqrt(x * x + y * y + z * z);
        // Fade sprites that engulf the lens so they never fill the screen as flat blobs.
        float near = Mth.clamp((dist - 0.4f) / (s * 1.6f + 0.5f), 0, 1);
        float a = alpha[i] * near;
        if (a < 0.004f) return;
        float ang = Mth.lerp(pt, oRoll[i], roll[i]);
        float ca = Mth.cos(ang), sa = Mth.sin(ang);
        for (int c = 0; c < 4; c++) {
            float u = OFF[c][0], v = OFF[c][1];
            if (upright != null) {
                // Cylindrical billboard: flames stay vertical with their base at the particle.
                CORNERS[c].set(upright.x * u * s * 0.6f, (v + 1) * s, upright.z * u * s * 0.6f);
            } else {
                CORNERS[c].set((u * ca - v * sa) * s, (u * sa + v * ca) * s, 0).rotate(rot);
            }
        }
        int ce = cell[i];
        float inset = 0.6f / 512f;
        float u0 = (ce & 3) * 0.25f + inset, u1 = (ce & 3) * 0.25f + 0.25f - inset;
        float v0 = (ce >> 2) * 0.25f + inset, v1 = (ce >> 2) * 0.25f + 0.25f - inset;
        int l = light[i];
        float cr = r[i], cg = g[i], cb = b[i];
        float h = heat[i];
        if (h > 0.01f) {
            boolean pale = cb > 0.7f && cr > 0.7f;   // steam and ice glow white, smoke glows ember-orange
            if (!pale) { cr = Mth.lerp(h, cr, 1.0f); cg = Mth.lerp(h, cg, 0.42f); cb = Mth.lerp(h, cb, 0.14f); }
            int bl = Math.max(l >> 4 & 0xF, Math.round(h * 15)), sl = l >> 20 & 0xF;
            l = net.minecraft.client.renderer.LightTexture.pack(bl, sl);
        }
        if (upright != null) { cr *= a; cg *= a; cb *= a; } // additive: alpha folds into colour
        vert(vc, x, y, z, CORNERS[0], u1, v1, cr, cg, cb, a, l);
        vert(vc, x, y, z, CORNERS[1], u1, v0, cr, cg, cb, a, l);
        vert(vc, x, y, z, CORNERS[2], u0, v0, cr, cg, cb, a, l);
        vert(vc, x, y, z, CORNERS[3], u0, v1, cr, cg, cb, a, l);
    }

    private static void vert(VertexConsumer vc, float x, float y, float z, Vector3f o, float u, float v, float cr, float cg, float cb, float a, int light) {
        vc.addVertex(x + o.x, y + o.y, z + o.z).setColor(cr, cg, cb, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
    }

    /** Render types built from the protected vanilla state shards. */
    private abstract static class Types extends RenderType {
        private Types() { super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }

        static final RenderType SOFT = RenderType.create("natural_disasters_soft", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1 << 18,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(SHEET, true, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));

        static final RenderType GLOW = RenderType.create("natural_disasters_soft_glow", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1 << 16,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_EYES_SHADER)
                        .setTextureState(new TextureStateShard(SHEET, true, false))
                        .setTransparencyState(ADDITIVE_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));
    }
}
