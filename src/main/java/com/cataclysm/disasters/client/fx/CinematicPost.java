package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.mixin.client.PostChainAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Drives the cinematic post-processing chain (bloom, volumetric light shafts, aerial perspective, heat shimmer,
 * lens effects and the film grade). Every parameter is derived each frame from the live atmosphere, so each
 * disaster gets its own look: storms are cold and desaturated with shafts breaking through, wildfires and
 * volcanoes shimmer and glow, lightning blooms and throws rays.
 */
public final class CinematicPost {
    private CinematicPost() {}

    private static PostChain chain;
    private static String loadedMode = "";
    private static int w, h;
    private static boolean failed;
    // smoothed parameters
    private static float heat, rayStrength, rayX = 0.5f, rayY = 0.3f, rayR = 1, rayG = 0.9f, rayB = 0.75f, letterbox;

    public static boolean active() {
        String m = DisasterConfig.get().cinematicPostFx;
        return !failed && m != null && !m.equalsIgnoreCase("OFF");
    }

    /** Drops the chain so it reloads with the new resources (resource reload / config change). */
    public static void invalidate() {
        if (chain != null) chain.close();
        chain = null;
        loadedMode = "";
        failed = false;
    }

    private static boolean ensure(Minecraft mc) {
        String mode = DisasterConfig.get().cinematicPostFx.equalsIgnoreCase("LITE") ? "lite" : "full";
        int ww = mc.getWindow().getWidth(), hh = mc.getWindow().getHeight();
        if (chain == null || !mode.equals(loadedMode)) {
            if (chain != null) chain.close();
            try {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), NaturalDisasters.id("shaders/post/cinematic_" + mode + ".json"));
                chain.resize(ww, hh);
                w = ww; h = hh;
                loadedMode = mode;
            } catch (Exception e) {
                NaturalDisasters.LOG.error("Cinematic post-processing unavailable on this system; falling back to the overlay grade", e);
                failed = true;
                chain = null;
                return false;
            }
        }
        if (ww != w || hh != h) { chain.resize(ww, hh); w = ww; h = hh; }
        return true;
    }

    public static void process(float pt) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.level == null || mc.player == null) return;
        if (!ensure(mc)) return;
        DisasterConfig.Data cfg = DisasterConfig.get();
        Camera cam = mc.gameRenderer.getMainCamera();
        float time = (mc.level.getGameTime() % 72000 + pt) / 20f;
        float skyDark = Atmosphere.skyDark, flash = Atmosphere.flash;

        // ---- light shafts: lightning when it strikes, else a glowing vent, else the sun
        float day = Mth.clamp(mc.level.getSkyDarken(pt) * 1.25f - 0.25f, 0, 1);
        float targetRays = 0; float[] src = null; float cr = 1, cg = 0.88f, cb = 0.7f;
        if (Atmosphere.flash > 0.08f && Atmosphere.flashPos != null) {
            src = project(cam, Atmosphere.flashPos.subtract(cam.getPosition()), mc);
            targetRays = Atmosphere.flash * 2.4f; cr = 0.8f; cg = 0.85f; cb = 1f;
        }
        if (src == null && Atmosphere.glowPos != null && Atmosphere.glowStrength > 0.05f) {
            src = project(cam, Atmosphere.glowPos.subtract(cam.getPosition()), mc);
            targetRays = Atmosphere.glowStrength * 1.3f; cr = 1f; cg = 0.45f; cb = 0.15f;
        }
        if (src == null && cfg.godRays && day > 0.05f) {
            float ang = mc.level.getSunAngle(pt);
            Vec3 sun = new Vec3(-Mth.sin(ang), Mth.cos(ang), 0);
            if (sun.y > -0.05) {
                src = project(cam, sun.scale(1000), mc);
                float lowSun = 1 - Mth.clamp((float) sun.y, 0, 1);
                // crepuscular rays are strongest when the sun breaks through broken cloud, haze and smoke
                targetRays = day * (0.32f + skyDark * 0.55f + Atmosphere.gradeA * 0.6f) * (0.7f + lowSun * 0.5f) * (1 - mc.level.getRainLevel(pt) * 0.35f);
                cr = 1f; cg = 0.86f - lowSun * 0.18f; cb = 0.68f - lowSun * 0.3f;
            }
        }
        if (src == null) targetRays = 0;
        else {
            rayX += (src[0] - rayX) * 0.35f; rayY += (src[1] - rayY) * 0.35f;
            // fade out as the light source leaves the frame
            float off = Math.max(Math.abs(src[0] - 0.5f), Math.abs(src[1] - 0.5f));
            targetRays *= Mth.clamp(1.6f - off * 1.6f, 0, 1);
        }
        rayStrength += (targetRays - rayStrength) * 0.12f;
        rayR += (cr - rayR) * 0.1f; rayG += (cg - rayG) * 0.1f; rayB += (cb - rayB) * 0.1f;
        heat += (Atmosphere.heat - heat) * 0.05f;
        float wantBars = cfg.letterbox ? Mth.clamp(Atmosphere.vignette * 1.6f, 0, 1) : 0;
        letterbox += (wantBars - letterbox) * 0.03f;

        float[] fog = RenderSystem.getShaderFogColor();
        float renderDist = mc.gameRenderer.getRenderDistance();
        float haze = 1f / Math.max(64, renderDist * 2.4f) + (1 - Atmosphere.fogScale) * 0.012f + mc.level.getRainLevel(pt) * 0.003f;

        set("Time", time);
        set("Near", 0.05f);
        set("Far", mc.gameRenderer.getDepthFar());
        set("HazeDensity", haze);
        set3("HazeColor", Math.min(1, fog[0] * 1.04f + 0.02f), Math.min(1, fog[1] * 1.04f + 0.02f), Math.min(1, fog[2] * 1.03f + 0.03f));
        set("HeatHaze", heat);
        set("Aberration", 0.15f + Atmosphere.shake * 1.8f + flash * 1.2f);
        set("BloomStrength", loadedMode.equals("lite") ? 0 : 0.75f + (1 - day) * 0.3f + flash * 0.8f + Atmosphere.glowStrength * 0.3f);
        set2("LightPos", rayX, rayY);
        set("RayStrength", loadedMode.equals("lite") ? 0 : Math.min(1.6f, rayStrength));
        set("RayDecay", 0.965f);
        float rs = loadedMode.equals("lite") ? 0 : 1;
        set3("RayColor", rayR * rs, rayG * rs, rayB * rs);
        set("Exposure", 1.0f + flash * 0.25f - skyDark * 0.04f);
        set("Contrast", 1.09f + skyDark * 0.1f);
        set("Saturation", 1.06f - skyDark * 0.28f - (1 - Atmosphere.fogScale) * 0.15f);
        set3("GradeColor", Atmosphere.gradeR, Atmosphere.gradeG, Atmosphere.gradeB);
        set("GradeAmount", Mth.clamp(Atmosphere.gradeA * 1.5f, 0, 0.75f));
        set("SplitTone", 0.9f);
        set("Vignette", 0.32f + Atmosphere.vignette * 0.6f);
        set("Grain", (float) cfg.filmGrain + skyDark * 0.12f);
        set("Letterbox", letterbox);
        set("Flash", flash * 0.22f);

        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        chain.process(pt);
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** Screen-space uv of a camera-relative direction, or null when behind the camera. */
    private static float[] project(Camera cam, Vec3 rel, Minecraft mc) {
        Vector3f look = cam.getLookVector(), up = cam.getUpVector(), left = cam.getLeftVector();
        double z = rel.x * look.x + rel.y * look.y + rel.z * look.z;
        if (z <= 0.01) return null;
        double x = -(rel.x * left.x + rel.y * left.y + rel.z * left.z) / z;
        double y = (rel.x * up.x + rel.y * up.y + rel.z * up.z) / z;
        double tanHalf = Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        double aspect = mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
        return new float[]{(float) (0.5 + x / (tanHalf * aspect) * 0.5), (float) (0.5 + y / tanHalf * 0.5)};
    }

    private static Iterable<PostPass> passes() { return ((PostChainAccessor) chain).nd$passes(); }
    private static void set(String n, float v) { for (PostPass p : passes()) p.getEffect().safeGetUniform(n).set(v); }
    private static void set2(String n, float a, float b) { for (PostPass p : passes()) p.getEffect().safeGetUniform(n).set(a, b); }
    private static void set3(String n, float a, float b, float c) { for (PostPass p : passes()) p.getEffect().safeGetUniform(n).set(a, b, c); }

    static DisasterType unused() { return DisasterType.TORNADO; }
    static boolean any() { return !ClientDisasterState.DISASTERS.isEmpty(); }
}
