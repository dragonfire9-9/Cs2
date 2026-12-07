package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.DisasterType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.phys.Vec3;

/**
 * Blends the atmospheric influence of every nearby disaster into a single set of smoothed parameters:
 * fog distance and colour, sky darkening, colour grading, vignette, lightning flashes, camera shake and the
 * local wind vector used by ambient particles.
 */
public final class Atmosphere {
    private Atmosphere() {}

    public static float fogScale = 1, fogR, fogG, fogB, fogBlend;
    public static float skyDark;
    public static float gradeR = 1, gradeG = 1, gradeB = 1, gradeA;
    public static float vignette;
    public static float flash;
    public static float shake, shakePrev;
    /** One-off camera impulse (arrivals, merges, countdown launch) that decays on its own. */
    public static float kick;
    public static double windX, windZ;
    /** True while a blizzard's own snow should replace vanilla rain. */
    public static boolean suppressVanillaRain;
    /** Heat shimmer strength, the last lightning strike's position and a glowing light source (lava vent). */
    public static float heat, glowStrength;
    public static Vec3 flashPos, glowPos;
    private static float tFog = 1, tFogR, tFogG, tFogB, tFogBlend, tSky, tGR, tGG, tGB, tGA, tVig, tShake;
    private static long shakeSeed;

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Vec3 p = mc.player.position();
        tFog = 1; tFogR = tFogG = tFogB = 0; tFogBlend = 0; tSky = 0; tGR = tGG = tGB = 0; tGA = 0; tVig = 0; tShake = 0;
        double wx = Math.cos(ClientDisasterState.conditions.windDir()) * ClientDisasterState.conditions.windSpeed() * 0.01;
        double wz = Math.sin(ClientDisasterState.conditions.windDir()) * ClientDisasterState.conditions.windSpeed() * 0.01;
        float colourWeight = 0;
        float tHeat = 0, tGlow = 0; Vec3 tGlowPos = null;
        boolean snowOverride = false;
        for (var t : ClientDisasterState.DISASTERS.values()) {
            double d = t.horizontalDistance(p);
            float s = t.smoothStrength;
            int I = t.intensity();
            float r = t.radius();
            DisasterType type = t.type();
            float inside = (float) Mth.clamp(1 - (d - r) / Math.max(32, r * 0.6), 0, 1) * s; // 1 inside, fades outside
            if (inside <= 0.001f && type != DisasterType.TORNADO && type != DisasterType.VOLCANO) continue;
            float fog = 1; float[] col = null; float dark = 0; float[] grade = null; float gradeA = 0;
            switch (type) {
                case TORNADO -> {
                    float near = (float) Mth.clamp(1 - d / (r * 2.5f + 40), 0, 1) * s;
                    fog = 1 - 0.22f * near; col = new float[]{0.36f, 0.38f, 0.42f}; dark = 0.6f * near; grade = new float[]{0.7f, 0.78f, 0.85f}; gradeA = 0.22f * near;
                    float fr = t.e(0, 1);
                    if (d < fr * 3) tShake = Math.max(tShake, (float) (1 - d / (fr * 3)) * 0.25f * I * s);
                    inside = near;
                    wx += Math.signum(t.cur.z() - p.z) * 0.05 * near * I; wz -= Math.signum(t.cur.x() - p.x) * 0.05 * near * I;
                }
                case SUPERCELL, HAILSTORM -> { fog = 1 - 0.35f * inside; col = new float[]{0.3f, 0.33f, 0.4f}; dark = 0.55f + I * 0.05f; grade = new float[]{0.68f, 0.76f, 0.86f}; gradeA = 0.2f; }
                case HURRICANE -> {
                    double eye = t.e(0, 1);
                    float inEye = d < eye ? 1 : 0;
                    fog = 1 - (0.5f + I * 0.06f) * inside * (1 - inEye * 0.8f); col = new float[]{0.32f, 0.36f, 0.4f}; dark = (0.6f + I * 0.06f) * (1 - inEye * 0.6f);
                    grade = new float[]{0.62f, 0.72f, 0.8f}; gradeA = 0.3f * (1 - inEye * 0.5f);
                    double dx = p.x - t.cur.x(), dz = p.z - t.cur.z(), dl = Math.max(1, Math.sqrt(dx * dx + dz * dz));
                    wx += -dz / dl * 0.08 * I * inside * (1 - inEye); wz += dx / dl * 0.08 * I * inside * (1 - inEye);
                }
                case FLASH_FLOOD -> { fog = 1 - 0.3f * inside; col = new float[]{0.35f, 0.38f, 0.43f}; dark = 0.45f; grade = new float[]{0.7f, 0.78f, 0.85f}; gradeA = 0.15f; }
                case BLIZZARD -> {
                    if (inside > 0.25f) snowOverride = true;
                    fog = 1 - (0.55f + I * 0.085f) * inside; col = new float[]{0.86f, 0.89f, 0.93f}; dark = 0.2f; grade = new float[]{0.8f, 0.88f, 1.0f}; gradeA = 0.28f;
                    double a = t.e(0, 1); wx += Math.cos(a) * 0.05 * I * inside; wz += Math.sin(a) * 0.05 * I * inside;
                }
                case SANDSTORM -> {
                    fog = 1 - (0.6f + I * 0.075f) * inside; col = new float[]{0.74f, 0.56f, 0.32f}; dark = 0.25f; grade = new float[]{1.0f, 0.78f, 0.5f}; gradeA = 0.35f;
                    double a = t.e(0, 1); wx += Math.cos(a) * 0.06 * I * inside; wz += Math.sin(a) * 0.06 * I * inside;
                }
                case VOLCANO -> {
                    float phase = t.e(0, 1), erupt = t.e(3, 1);
                    float ash = (float) Mth.clamp(1 - d / (r * 1.8f + 60), 0, 1) * erupt * (I >= 3 ? 1 : 0.5f);
                    fog = 1 - 0.55f * ash; col = new float[]{0.26f, 0.21f, 0.19f}; dark = 0.65f * ash; grade = new float[]{1.0f, 0.62f, 0.45f}; gradeA = 0.3f * ash;
                    if (phase == 2) {
                        float near2 = (float) Mth.clamp(1 - d / (r * 2.5f + 80), 0, 1);
                        tHeat = Math.max(tHeat, near2 * 0.9f);
                        if (erupt * near2 > tGlow) { tGlow = erupt * (0.4f + near2 * 0.6f); tGlowPos = new Vec3(t.cur.x(), t.e(1, 1) + 4, t.cur.z()); }
                    }
                    if (phase >= 1 && phase <= 2) tShake = Math.max(tShake, (float) Mth.clamp(1 - d / (r * 1.5f), 0, 1) * (phase == 2 ? 0.35f + 0.25f * erupt : 0.15f) * I * 0.35f);
                    inside = ash;
                }
                case WILDFIRE -> {
                    float near = (float) Mth.clamp(1 - (d - t.e(0, 1)) / 60, 0, 1) * s;
                    tHeat = Math.max(tHeat, near * (0.5f + I * 0.1f));
                    fog = 1 - 0.4f * near; col = new float[]{0.55f, 0.36f, 0.22f}; dark = 0.25f * near; grade = new float[]{1.0f, 0.6f, 0.35f}; gradeA = 0.3f * near; inside = near;
                }
                case DROUGHT -> {
                    tHeat = Math.max(tHeat, inside * (0.25f + I * 0.1f)); fog = 1 - 0.18f * inside; col = new float[]{0.86f, 0.76f, 0.55f}; grade = new float[]{1.0f, 0.86f, 0.6f}; gradeA = 0.2f * I / 5f; }
                case EARTHQUAKE -> {
                    float sh = t.e(1, 1);
                    tShake = Math.max(tShake, sh * inside * (0.25f + I * 0.22f));
                    grade = new float[]{0.9f, 0.85f, 0.75f}; gradeA = 0.06f * sh;
                }
                case WINDSTORM -> {
                    fog = 1 - 0.15f * inside; grade = new float[]{0.85f, 0.9f, 0.88f}; gradeA = 0.1f; dark = 0.2f;
                    double a = t.e(0, 1); float g = t.e(1, 1); wx += Math.cos(a) * 0.05 * I * g * inside; wz += Math.sin(a) * 0.05 * I * g * inside;
                }
                case TSUNAMI -> { float near = (float) Mth.clamp(1 - d / 140, 0, 1); grade = new float[]{0.7f, 0.85f, 1}; gradeA = 0.12f * near; tShake = Math.max(tShake, near * 0.15f * I * t.e(1, 1) / 15f); inside = near; }
                case LANDSLIDE -> { tShake = Math.max(tShake, inside * 0.2f * I); fog = 1 - 0.2f * inside; col = new float[]{0.55f, 0.47f, 0.38f}; }
                case METEOR_SHOWER -> { grade = new float[]{0.9f, 0.7f, 1.0f}; gradeA = 0.08f * inside; }
            }
            tFog = Math.min(tFog, Mth.lerp(inside, 1, fog));
            if (col != null && inside > 0) {
                float w = inside;
                tFogR += col[0] * w; tFogG += col[1] * w; tFogB += col[2] * w; colourWeight += w;
            }
            tSky = Math.max(tSky, dark * inside);
            if (grade != null && gradeA * inside > tGA) { tGR = grade[0]; tGG = grade[1]; tGB = grade[2]; tGA = gradeA * inside; }
            tVig = Math.max(tVig, inside * (0.25f + I * 0.08f));
        }
        suppressVanillaRain = snowOverride;
        heat = tHeat; glowStrength += (tGlow - glowStrength) * 0.1f; if (tGlowPos != null) glowPos = tGlowPos; else if (glowStrength < 0.02f) glowPos = null;
        if (colourWeight > 0) { tFogR /= colourWeight; tFogG /= colourWeight; tFogB /= colourWeight; tFogBlend = Math.min(0.85f, colourWeight); }
        windX += (wx - windX) * 0.05; windZ += (wz - windZ) * 0.05;

        float k = 0.04f;
        fogScale += (tFog - fogScale) * k;
        fogBlend += (tFogBlend - fogBlend) * k;
        if (tFogBlend > 0) { fogR += (tFogR - fogR) * k; fogG += (tFogG - fogG) * k; fogB += (tFogB - fogB) * k; }
        skyDark += (tSky - skyDark) * k;
        gradeA += (tGA - gradeA) * k;
        if (tGA > 0) { gradeR += (tGR - gradeR) * 0.08f; gradeG += (tGG - gradeG) * 0.08f; gradeB += (tGB - gradeB) * 0.08f; }
        vignette += (tVig - vignette) * k;
        shakePrev = shake;
        shake += ((tShake + kick) * (float) DisasterConfig.get().cameraShakeStrength - shake) * 0.2f;
        kick *= 0.88f;
        shakeSeed++;

        // lightning illumination
        flash *= 0.75f;
        if (DisasterConfig.get().lightningFlashes) {
            for (var e : mc.level.entitiesForRendering()) {
                if (e instanceof LightningBolt && e.tickCount < 3 && e.distanceToSqr(mc.player) < 200 * 200) {
                    float f = (float) (1 - Math.sqrt(e.distanceToSqr(mc.player)) / 220) * 0.75f;
                    if (f > flash) { flash = f; flashPos = e.position().add(0, 30, 0); }
                }
            }
        }
    }

    /** Applied at the start of the camera transform (GameRenderer#bobHurt). */
    public static void applyShake(PoseStack pose, float pt) {
        float s = Mth.lerp(pt, shakePrev, shake);
        if (s < 0.002f) return;
        double t = (shakeSeed + pt) * 0.9;
        float ax = (float) (Math.sin(t * 2.7) * 0.6 + Math.sin(t * 6.1 + 1.3) * 0.4) * s;
        float ay = (float) (Math.sin(t * 3.3 + 0.7) * 0.6 + Math.sin(t * 7.3) * 0.4) * s;
        float az = (float) (Math.sin(t * 2.1 + 2.1) * 0.5 + Math.sin(t * 5.7 + 0.4) * 0.5) * s;
        pose.mulPose(Axis.ZP.rotationDegrees(az * 2.2f));
        pose.mulPose(Axis.XP.rotationDegrees(ax * 1.6f));
        pose.mulPose(Axis.YP.rotationDegrees(ay * 1.6f));
        pose.translate(ay * 0.03f, ax * 0.03f, 0);
    }

    public static void reset() { fogScale = 1; fogBlend = 0; skyDark = 0; gradeA = 0; vignette = 0; shake = shakePrev = 0; flash = 0; }
}
