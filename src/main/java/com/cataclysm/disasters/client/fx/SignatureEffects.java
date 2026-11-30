package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.DisasterType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import static com.cataclysm.disasters.client.fx.DisasterWorldRenderer.*;

/**
 * Signature visual for every disaster type, layered on top of the large-scale meshes: precipitation
 * curtains around the camera, rain and hail shafts, haboob dust walls, seismic rings, dust devils,
 * shooting-star streaks, wind ribbons, debris-flow fronts, flood torrents, volcanic lightning and glows.
 * All shapes are deterministic functions of time, so they animate smoothly with no per-frame allocation churn.
 */
public final class SignatureEffects {
    static final ResourceLocation RAIN = tex("curtain_rain"), HAIL = tex("curtain_hail"), SNOW = tex("curtain_snow"), SAND = tex("curtain_sand");
    static final ResourceLocation DUST_WALL = tex("dust_wall"), MUD = tex("mud_water"), GLOW = tex("glow"), STREAK = tex("streak");
    static final ResourceLocation FUNNEL = tex("funnel"), CLOUD = tex("storm_cloud"), FOAM = tex("wave_foam");

    private static ResourceLocation tex(String n) { return NaturalDisasters.id("textures/environment/" + n + ".png"); }

    private static float exposure = 1;

    private SignatureEffects() {}

    // ------------------------------------------------------------------ helpers

    static float hash(int i, int salt) {
        int h = i * 374761393 + salt * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    /** Camera-facing ribbon between two camera-relative points (u runs tail -> head). */
    static void ribbon(VertexConsumer vc, PoseStack.Pose p, Vector3f a, Vector3f b, float width, int cTail, int cHead) {
        Vector3f dir = new Vector3f(b).sub(a);
        Vector3f mid = new Vector3f(a).add(b).mul(0.5f);
        Vector3f side = new Vector3f(dir).cross(mid);
        if (side.lengthSquared() < 1e-8f) return;
        side.normalize().mul(width * 0.5f);
        put(vc, p, a.x - side.x, a.y - side.y, a.z - side.z, 0, 0, cTail);
        put(vc, p, a.x + side.x, a.y + side.y, a.z + side.z, 0, 1, cTail);
        put(vc, p, b.x + side.x, b.y + side.y, b.z + side.z, 1, 1, cHead);
        put(vc, p, b.x - side.x, b.y - side.y, b.z - side.z, 1, 0, cHead);
    }

    /** Camera-facing square sprite centred on a camera-relative point. */
    static void billboard(VertexConsumer vc, PoseStack.Pose p, Vector3f c, float size, int color) {
        Vector3f toCam = new Vector3f(c).negate();
        if (toCam.lengthSquared() < 1e-6f) return;
        toCam.normalize();
        Vector3f right = new Vector3f(0, 1, 0).cross(toCam);
        if (right.lengthSquared() < 1e-6f) right.set(1, 0, 0);
        right.normalize().mul(size);
        Vector3f up = new Vector3f(toCam).cross(right).normalize().mul(size);
        put(vc, p, c.x - right.x - up.x, c.y - right.y - up.y, c.z - right.z - up.z, 0, 1, color);
        put(vc, p, c.x + right.x - up.x, c.y + right.y - up.y, c.z + right.z - up.z, 1, 1, color);
        put(vc, p, c.x + right.x + up.x, c.y + right.y + up.y, c.z + right.z + up.z, 1, 0, color);
        put(vc, p, c.x - right.x + up.x, c.y - right.y + up.y, c.z - right.z + up.z, 0, 0, color);
    }

    static void put(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, int c) {
        vc.addVertex(p, x, y, z).setColor(c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 1, 0);
    }

    static float groundAt(double x, double z, double fallback) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.hasChunkAt(BlockPos.containing(x, 0, z))) return (float) fallback;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }

    // ------------------------------------------------------------------ camera-space precipitation curtains

    /**
     * Volumetric-looking precipitation: three concentric textured cylinders around the camera, slanted by
     * the wind and scrolled with the fall speed. Hidden under roofs.
     */
    public static void curtains(PoseStack pose, MultiBufferSource buf, Vec3 cam, float time, float bright) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        boolean sky = mc.level.canSeeSky(BlockPos.containing(cam.x, cam.y + 1, cam.z));
        exposure += ((sky ? 1 : 0) - exposure) * 0.08f;
        if (exposure < 0.02f) return;
        float rain = 0, hail = 0, snow = 0, sand = 0;
        Vec3 p = mc.player.position();
        for (var t : ClientDisasterState.DISASTERS.values()) {
            double d = t.horizontalDistance(p);
            float inside = (float) Mth.clamp(1 - (d - t.radius()) / 24, 0, 1) * t.smoothStrength;
            int I = t.intensity();
            switch (t.type()) {
                case SUPERCELL -> rain = Math.max(rain, inside * (0.45f + I * 0.08f));
                case FLASH_FLOOD -> rain = Math.max(rain, inside * 0.7f);
                case HURRICANE -> rain = Math.max(rain, inside * (d < t.e(0, 1) ? 0.05f : 0.6f + I * 0.08f));
                case TORNADO -> rain = Math.max(rain, (float) Mth.clamp(1 - d / (t.e(0, 1) * 6 + 20), 0, 1) * 0.6f * t.smoothStrength);
                case WINDSTORM -> { if (I >= 3) rain = Math.max(rain, inside * 0.3f); }
                case HAILSTORM -> { hail = Math.max(hail, inside * (0.35f + I * 0.1f)); rain = Math.max(rain, inside * 0.35f); }
                case BLIZZARD -> snow = Math.max(snow, inside * (0.45f + I * 0.11f));
                case SANDSTORM -> sand = Math.max(sand, inside * (0.4f + I * 0.12f));
                default -> {}
            }
        }
        float wx = (float) Atmosphere.windX * 18, wz = (float) Atmosphere.windZ * 18;
        if (rain > 0.01f) curtain(pose, buf, RAIN, rain * exposure, time * 2.6f, 0, wx * 0.5f, wz * 0.5f, 0.75f * bright, 0.8f * bright, 0.9f * bright);
        if (hail > 0.01f) curtain(pose, buf, HAIL, hail * exposure, time * 3.4f, 0, wx * 0.3f, wz * 0.3f, bright, bright, bright);
        if (snow > 0.01f) curtain(pose, buf, SNOW, snow * exposure, time * 0.55f, time * 0.25f, wx * 2.2f, wz * 2.2f, bright, bright, bright);
        if (sand > 0.01f) curtain(pose, buf, SAND, sand * exposure, time * 0.15f, time * 0.9f, wx * 3.5f, wz * 3.5f, bright, bright * 0.95f, bright * 0.9f);
    }

    private static void curtain(PoseStack pose, MultiBufferSource buf, ResourceLocation tex, float amount, float vScroll, float uScroll,
                                float slantX, float slantZ, float r, float g, float b) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(tex));
        PoseStack.Pose p = pose.last();
        float[] radii = {5.5f, 10f, 17f};
        for (int k = 0; k < radii.length; k++) {
            float rad = radii[k];
            float a = Mth.clamp(amount * (0.62f - k * 0.14f), 0, 0.85f);
            int cBot = col(r, g, b, a * 0.6f), cMid = col(r, g, b, a), cTop = col(r, g, b, 0);
            float uRep = Math.max(2, Math.round(rad * Mth.TWO_PI / 9f));
            float v0 = vScroll * (1 + k * 0.35f) + k * 0.37f;
            float u0 = uScroll * (1 + k * 0.5f) + k * 0.21f;
            // two stacked bands: dense around eye level, fading out completely above so no rim is ever visible
            band(vc, p, 28, -14, rad, 6, rad, -slantX * 0.7f, -slantZ * 0.7f, 0, 0, u0, v0 + 2.4f, v0 + 0.8f, cBot, cMid, uRep);
            band(vc, p, 28, 6, rad, 30, rad * 1.15f, 0, 0, slantX, slantZ, u0, v0 + 0.8f, v0 - 1.1f, cMid, cTop, uRep);
        }
    }

    // ------------------------------------------------------------------ per-disaster signatures (pose at disaster position)

    public static void render(ClientDisasterState.Tracked t, PoseStack pose, MultiBufferSource buf, Vec3 cam, double x, double y, double z,
                              float ip, float time, float bright) {
        float s = t.smoothStrength;
        int I = t.intensity();
        switch (t.type()) {
            case SUPERCELL -> shaft(pose, buf, RAIN, t.radius() * 0.22f, t.e(1, ip), t.radius() * 0.18f, 0, s * 0.55f, time * 2.2f, bright * 0.55f, bright * 0.58f, bright * 0.64f);
            case HAILSTORM -> {
                mesocycloneTinted(pose, buf, t.radius() * 0.9f, 70, s, time, bright);
                shaft(pose, buf, HAIL, t.radius() * 0.3f, 70, 0, 0, s * 0.5f, time * 3f, bright * 0.8f, bright * 0.9f, bright * 0.85f);
            }
            case FLASH_FLOOD -> floodSurface(pose, buf, t, ip, y, time, bright);
            case TSUNAMI -> waterWall(pose, buf, t, ip, y, time, bright);
            case EARTHQUAKE -> seismicRings(pose, buf, t, ip, time, bright);
            case VOLCANO -> volcanoGlow(pose, buf, t, ip, y, time, cam, x, z);
            case WILDFIRE -> {
                VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
                float ext = Math.max(6, t.e(0, ip));
                float flick = 0.8f + 0.2f * Mth.sin(time * 9) * Mth.sin(time * 5.3f);
                Vector3f c = new Vector3f((float) (x - cam.x), (float) (y - cam.y) + 3, (float) (z - cam.z));
                pose.pushPose();
                pose.translate(-(x - cam.x), -(y - cam.y), -(z - cam.z));
                billboard(vc, pose.last(), c, ext * 0.9f + 6, col(1f, 0.45f, 0.12f, 0.45f * s * flick));
                billboard(vc, pose.last(), c.add(0, ext * 0.2f, 0), ext * 0.5f + 4, col(1f, 0.75f, 0.35f, 0.3f * s * flick));
                pose.popPose();
            }
            case SANDSTORM -> haboob(pose, buf, t, ip, x, y, z, time, bright);
            case METEOR_SHOWER -> meteorStreaks(pose, buf, t, cam, x, y, z, time);
            case WINDSTORM -> windRibbons(pose, buf, t, cam, x, y, z, time, bright);
            case LANDSLIDE -> slideFront(pose, buf, t, ip, x, y, z, time, bright);
            case DROUGHT -> dustDevils(pose, buf, t, cam, x, y, z, time, bright);
            case BLIZZARD -> {
                // low ground blizzard: drifting snow skimming over the surface around the camera
                VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(SNOW));
                pose.pushPose();
                pose.translate(cam.x - x, groundAt(cam.x, cam.z, cam.y - 1.6) - y, cam.z - z);
                float a = t.e(0, ip);
                float ux = Mth.cos(a), uz = Mth.sin(a);
                float inside = (float) Mth.clamp(1 - (t.horizontalDistance(cam) - t.radius()) / 24, 0, 1) * s;
                band(vc, pose.last(), 32, 0, 12, 1.8f, 12.5f, 0, 0, ux * 1.5f, uz * 1.5f, time * 0.6f, 0.6f, 0f, col(bright, bright, bright, 0.55f * inside), col(bright, bright, bright, 0), 8);
                pose.popPose();
            }
            default -> {}
        }
    }

    /** Vertical precipitation shaft hanging from the cloud base (visible from afar). */
    static void shaft(PoseStack pose, MultiBufferSource buf, ResourceLocation tex, float r, float h, float ox, float oz, float alpha, float scroll,
                      float cr, float cg, float cb) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(tex));
        PoseStack.Pose p = pose.last();
        for (int k = 0; k < 2; k++) {
            float rr = r * (1 - k * 0.3f);
            band(vc, p, 24, -2, rr * 1.15f, h, rr, ox, oz, ox, oz, k * 0.3f, scroll + h / 30f, scroll, col(cr, cg, cb, alpha * (0.6f + k * 0.4f)), col(cr, cg, cb, alpha * 0.9f), Math.max(2, rr / 4));
        }
    }

    static void mesocycloneTinted(PoseStack pose, MultiBufferSource buf, float r, float base, float s, float time, float bright) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(CLOUD));
        PoseStack.Pose p = pose.last();
        float b = bright * 0.55f;
        // the eerie green cast of a hail core
        disk(vc, p, 48, base, 0, r, time * 0.04f, col(b * 0.62f, b * 0.95f, b * 0.82f, 0.75f * s), col(b * 0.8f, b, b * 0.9f, 0), 1.3f);
        disk(vc, p, 48, base + 6, 0, r * 1.3f, -time * 0.025f, col(b * 0.7f, b * 0.85f, b * 0.8f, 0.6f * s), col(b, b, b, 0), 1.7f);
    }

    static void floodSurface(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, double y, float time, float bright) {
        float level = t.e(0, ip), base = t.e(1, ip), flow = t.e(2, ip);
        if (level - base < 0.4f) return;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(MUD));
        PoseStack.Pose p = pose.last();
        float h = level - (float) y + 0.9f;
        float R = t.radius() + 2;
        float fx = Mth.cos(flow), fz = Mth.sin(flow);
        int n = 12;
        float step = 2 * R / n;
        float a = 0.9f * Math.max(0.5f, t.smoothStrength);
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            float x0 = -R + i * step, z0 = -R + j * step, x1 = x0 + step, z1 = z0 + step;
            float[][] q = {{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}};
            for (float[] c : q) {
                float d = Mth.sqrt(c[0] * c[0] + c[1] * c[1]) / R;
                float edge = Mth.clamp((1 - d) * 4, 0, 1);
                float along = c[0] * fx + c[1] * fz, across = -c[0] * fz + c[1] * fx;
                float u = along / 14f - time * 0.45f, v = across / 14f + Mth.sin(time * 0.7f + along * 0.1f) * 0.05f;
                float wob = Mth.sin(along * 0.4f - time * 3) * 0.06f;
                put(vc, p, c[0], h + wob, c[1], u, v, col(bright * 0.85f, bright * 0.8f, bright * 0.72f, a * edge));
            }
        }
    }

    static void waterWall(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, double y, float time, float bright) {
        float front = t.e(0, ip), h = t.e(1, ip), hw = t.e(2, ip), sea = t.e(3, ip);
        if (h < 1) return;
        double ux = t.cur.dirX(), uz = t.cur.dirZ();
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(FOAM));
        PoseStack.Pose p = pose.last();
        float base = (float) (sea - y) - 1;
        float fx = (float) (ux * (front + 0.6)), fz = (float) (uz * (front + 0.6));
        float px = (float) -uz, pz = (float) ux;
        int segs = 24;
        for (int i = 0; i < segs; i++) {
            float w0 = (i / (float) segs * 2 - 1) * hw, w1 = ((i + 1) / (float) segs * 2 - 1) * hw;
            float e0 = 1 - (float) Math.pow(Math.abs(w0) / hw, 4), e1 = 1 - (float) Math.pow(Math.abs(w1) / hw, 4);
            float top0 = base + h * 0.62f * e0 + 1, top1 = base + h * 0.62f * e1 + 1;
            int cb = col(0.2f * bright, 0.45f * bright, 0.55f * bright, 0.85f), ct = col(0.7f * bright, 0.88f * bright, 0.95f * bright, 0.9f);
            quad(vc, p, fx + px * w0, base, fz + pz * w0, fx + px * w1, base, fz + pz * w1, fx + px * w1, top1, fz + pz * w1, fx + px * w0, top0, fz + pz * w0,
                    w0 / 10, time * 0.8f + 1, w1 / 10, time * 0.8f, cb, ct);
        }
    }

    static void seismicRings(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, float time, float bright) {
        float shake = t.e(1, ip);
        if (shake < 0.05f) return;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(DUST_WALL));
        PoseStack.Pose p = pose.last();
        float R = t.radius();
        float period = 1.1f, speed = R / 2.6f;
        for (int k = 0; k < 3; k++) {
            float age = ((time + k * period) % (period * 3));
            float r = 2 + age * speed;
            if (r > R) continue;
            float fade = (1 - r / R) * shake;
            float h = 1.6f + shake * 4.5f * (1 - r / R);
            float bb = Math.max(0.35f, bright);
            // a rolling wall of dust kicked up by the surface wave, with a dense lip at the ground
            band(vc, p, 56, -0.5f, r, h, r + 2.5f + h * 0.7f, 0, 0, 0, 0, time * 0.1f + k, 1, 0.3f,
                    col(bb * 0.62f, bb * 0.5f, bb * 0.36f, Math.min(1, 1.1f * fade)), col(bb * 0.78f, bb * 0.68f, bb * 0.55f, 0), Math.max(3, r / 5));
            band(vc, p, 56, -0.4f, r - 0.8f, h * 0.45f, r + 0.6f, 0, 0, 0, 0, -time * 0.2f + k, 1, 0.5f,
                    col(bb * 0.55f, bb * 0.44f, bb * 0.32f, Math.min(1, 0.9f * fade)), col(bb * 0.7f, bb * 0.6f, bb * 0.48f, 0.2f * fade), Math.max(3, r / 4));
        }
    }

    static void volcanoGlow(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, double y, float time, Vec3 cam, double x, double z) {
        float phase = t.e(0, ip), vent = t.e(1, ip), power = t.e(3, ip);
        if (phase < 1) return;
        PoseStack.Pose p;
        float flick = 0.85f + 0.15f * Mth.sin(time * 11);
        Vector3f c = new Vector3f((float) (x - cam.x), (float) (vent - cam.y) + 1, (float) (z - cam.z));
        int I = t.intensity();
        // the glow sprites are in camera space, so pop the disaster translation
        pose.pushPose();
        pose.translate(-(x - cam.x), -(y - cam.y), -(z - cam.z));
        p = pose.last();
        billboard(buf.getBuffer(RenderType.entityTranslucentEmissive(GLOW)), p, c, (6 + I * 3) * (0.4f + power), col(1f, 0.4f, 0.1f, 0.65f * flick * Math.min(1, power + 0.3f)));
        billboard(buf.getBuffer(RenderType.entityTranslucentEmissive(GLOW)), p, new Vector3f(c).add(0, 4, 0), (3 + I * 1.5f) * (0.5f + power), col(1f, 0.85f, 0.5f, 0.5f * flick));
        // volcanic lightning inside the ash plume
        if (phase == 2 && power > 0.3f && I >= 3) {
            int slot = (int) (time * 4);
            if (hash(slot, t.cur.id()) < 0.18f + I * 0.04f) {
                float H = 60 + I * 30 * power;
                Vector3f a = new Vector3f(c).add((hash(slot, 3) - 0.5f) * 20, 10 + hash(slot, 4) * H * 0.5f, (hash(slot, 5) - 0.5f) * 20);
                for (int seg = 0; seg < 7; seg++) {
                    Vector3f b = new Vector3f(a).add((hash(slot * 7 + seg, 6) - 0.5f) * 9, (hash(slot * 7 + seg, 7) - 0.65f) * 10, (hash(slot * 7 + seg, 8) - 0.5f) * 9);
                    ribbon(buf.getBuffer(RenderType.entityTranslucentEmissive(STREAK)), p, a, b, 0.7f, col(0.85f, 0.8f, 1f, 0.95f), col(1, 1, 1, 1));
                    a = b;
                }
                billboard(buf.getBuffer(RenderType.entityTranslucentEmissive(GLOW)), p, a, 10, col(0.8f, 0.75f, 1f, 0.4f));
            }
        }
        pose.popPose();
    }

    static void haboob(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, double x, double y, double z, float time, float bright) {
        float a = t.e(0, ip);
        float dx = Mth.cos(a), dz = Mth.sin(a), px = -dz, pz = dx;
        float R = t.radius(), s = t.smoothStrength;
        int I = t.intensity();
        float H = 35 + I * 14;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(DUST_WALL));
        PoseStack.Pose p = pose.last();
        int segs = 40;
        for (int layer = 0; layer < 3; layer++) {
            float lead = R * (0.95f - layer * 0.08f);
            float alpha = s * (0.9f - layer * 0.25f);
            float roll = time * (0.05f + layer * 0.02f);
            for (int i = 0; i < segs; i++) {
                float w0 = (i / (float) segs * 2 - 1) * R * 1.1f, w1 = ((i + 1) / (float) segs * 2 - 1) * R * 1.1f;
                float b0 = -(w0 / R) * (w0 / R) * R * 0.35f, b1 = -(w1 / R) * (w1 / R) * R * 0.35f;
                float h0 = H * (0.75f + 0.25f * Mth.sin(w0 * 0.07f + layer + time * 0.2f) + 0.12f * Mth.sin(w0 * 0.23f)), h1 = H * (0.75f + 0.25f * Mth.sin(w1 * 0.07f + layer + time * 0.2f) + 0.12f * Mth.sin(w1 * 0.23f));
                float e0 = Mth.clamp(1.15f - Math.abs(w0) / (R * 1.1f), 0, 1), e1 = Mth.clamp(1.15f - Math.abs(w1) / (R * 1.1f), 0, 1);
                float x0 = dx * (lead + b0) + px * w0, z0 = dz * (lead + b0) + pz * w0, x1 = dx * (lead + b1) + px * w1, z1 = dz * (lead + b1) + pz * w1;
                float g0 = groundAt(x + x0, z + z0, y) - (float) y - 2, g1 = groundAt(x + x1, z + z1, y) - (float) y - 2;
                int cb = col(bright * 0.62f, bright * 0.45f, bright * 0.28f, alpha * e0), ct = col(bright * 0.85f, bright * 0.66f, bright * 0.44f, alpha * e1 * 0.85f);
                quad(vc, p, x0, g0, z0, x1, g1, z1, x1, g1 + h1 * e1, z1, x0, g0 + h0 * e0, z0,
                        w0 / 40f + layer * 0.3f, 1 + roll, w1 / 40f + layer * 0.3f, roll, cb, ct);
            }
        }
    }

    static void meteorStreaks(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, Vec3 cam, double x, double y, double z, float time) {
        float radiant = t.e(0, 1);
        float s = t.smoothStrength;
        int I = t.intensity();
        int n = 5 + I * 5;
        float dx = Mth.cos(radiant), dz = Mth.sin(radiant);
        pose.pushPose();
        pose.translate(-(x - cam.x), -(y - cam.y), -(z - cam.z));
        PoseStack.Pose p = pose.last();
        for (int pass = 0; pass < 2; pass++) {
        // pass 0: trails, pass 1: glowing heads (one render type per pass; switching types ends the other builder)
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(pass == 0 ? STREAK : GLOW));
        for (int i = 0; i < n; i++) {
            float period = 2.2f + hash(i, 1) * 3.5f;
            float local = time + hash(i, 2) * period;
            int cycle = (int) (local / period);
            float life = (local % period) / 0.9f;
            if (life > 1) continue;
            int key = i * 131 + cycle;
            float sx = (float) (x - cam.x) + (hash(key, 3) - 0.5f) * 260, sz = (float) (z - cam.z) + (hash(key, 4) - 0.5f) * 260;
            float sy = (float) (y - cam.y) + 120 + hash(key, 5) * 60;
            float speed = 110 + hash(key, 6) * 60;
            Vector3f head = new Vector3f(sx + dx * speed * life, sy - speed * 0.45f * life, sz + dz * speed * life);
            float len = 18 + hash(key, 7) * 20;
            Vector3f tail = new Vector3f(head).sub(dx * len, -len * 0.45f, dz * len);
            float a = Mth.sin(life * Mth.PI) * s;
            float warm = hash(key, 8);
            if (pass == 0) ribbon(vc, p, tail, head, 0.9f + hash(key, 9) * 0.8f, col(1, 0.7f, 0.4f, 0), col(1, 0.85f + warm * 0.15f, 0.6f + warm * 0.4f, a));
            else billboard(vc, p, head, 2.2f, col(1, 0.9f, 0.7f, a * 0.9f));
        }
        }
        pose.popPose();
    }

    static void windRibbons(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, Vec3 cam, double x, double y, double z, float time, float bright) {
        double d = t.horizontalDistance(cam);
        float inside = (float) Mth.clamp(1 - (d - t.radius()) / 24, 0, 1) * t.smoothStrength;
        if (inside < 0.02f) return;
        float a = t.e(0, 1), gust = t.e(1, 1);
        int I = t.intensity();
        float dx = Mth.cos(a), dz = Mth.sin(a);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(STREAK));
        pose.pushPose();
        pose.translate(-(x - cam.x), -(y - cam.y), -(z - cam.z));
        PoseStack.Pose p = pose.last();
        int n = 26 + I * 9;
        float box = 26, speed = 18 + I * 7;
        for (int i = 0; i < n; i++) {
            float along = ((hash(i, 1) * box * 2 + time * speed * (0.8f + hash(i, 2) * 0.5f)) % (box * 2)) - box;
            float across = (hash(i, 3) - 0.5f) * box * 2;
            float up = -1.5f + hash(i, 4) * 7 + Mth.sin(time * 2 + i) * 0.4f;
            Vector3f head = new Vector3f(dx * along - dz * across, up, dz * along + dx * across);
            float len = 3 + hash(i, 5) * 5 + I;
            Vector3f tail = new Vector3f(head).sub(dx * len, Mth.sin(time * 3 + i) * 0.3f, dz * len);
            float fade = Mth.clamp(1 - Math.abs(along) / box, 0, 1);
            float wb = Math.max(0.55f, bright);
            ribbon(vc, p, tail, head, 0.09f + hash(i, 6) * 0.12f, col(wb, wb, wb, 0), col(wb, wb, wb, Math.min(0.85f, 0.75f * inside * (0.5f + gust * 0.6f) * fade)));
        }
        pose.popPose();
    }

    static void slideFront(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, double x, double y, double z, float time, float bright) {
        float row = t.e(0, ip), length = t.e(1, ip);
        float fade = Mth.clamp((length + 6 - row) / 6, 0, 1) * t.smoothStrength;
        if (fade < 0.02f) return;
        float dx = t.cur.dirX(), dz = t.cur.dirZ();
        float hw = 4 + t.intensity() * 2;
        float fx = dx * row, fz = dz * row;
        float gy = groundAt(x + fx, z + fz, y) - (float) y;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(DUST_WALL));
        PoseStack.Pose p = pose.last();
        for (int k = 0; k < 3; k++) {
            float r0 = hw * (1.1f - k * 0.2f), r1 = hw * (0.4f - k * 0.08f);
            float h = 4 + t.intensity() * 1.5f + k * 2;
            band(vc, p, 24, gy - 1, r0, gy + h, r1, fx, fz, fx + dx * 2, fz + dz * 2, time * 0.15f + k, 1 - time * 0.3f, -time * 0.3f,
                    col(bright * 0.6f, bright * 0.5f, bright * 0.4f, 0.8f * fade), col(bright * 0.75f, bright * 0.65f, bright * 0.55f, 0), 3);
        }
    }

    static void dustDevils(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, Vec3 cam, double x, double y, double z, float time, float bright) {
        double d = t.horizontalDistance(cam);
        float inside = (float) Mth.clamp(1 - (d - t.radius()) / 24, 0, 1) * t.smoothStrength;
        if (inside < 0.05f || t.intensity() < 2) return;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(FUNNEL));
        int n = 1 + t.intensity() / 2;
        for (int i = 0; i < n; i++) {
            float period = 24 + hash(i, 1) * 12;
            float local = time + hash(i, 2) * period;
            int cycle = (int) (local / period);
            float life = (local % period) / period;
            float alpha = Mth.sin(life * Mth.PI) * inside;
            int key = i * 31 + cycle;
            float ang = hash(key, 3) * Mth.TWO_PI, dist = 22 + hash(key, 4) * 40;
            double px = cam.x + Mth.cos(ang) * dist + Mth.sin(time * 0.13f + i) * 6 + life * 18 * Mth.cos(ang + 1);
            double pz = cam.z + Mth.sin(ang) * dist + Mth.cos(time * 0.11f + i) * 6 + life * 18 * Mth.sin(ang + 1);
            float gy = groundAt(px, pz, cam.y - 1.6);
            float H = 14 + hash(key, 5) * 14;
            pose.pushPose();
            pose.translate(px - x, gy - y, pz - z);
            PoseStack.Pose p = pose.last();
            int slices = 10;
            for (int k = 0; k < slices; k++) {
                float f0 = k / (float) slices, f1 = (k + 1) / (float) slices;
                float r0 = 0.5f + f0 * f0 * 5, r1 = 0.5f + f1 * f1 * 5;
                float o0 = Mth.sin(f0 * 5 + time * 1.7f) * f0 * 1.5f, o1 = Mth.sin(f1 * 5 + time * 1.7f) * f1 * 1.5f;
                band(vc, p, 14, f0 * H, r0, f1 * H, r1, o0, 0, o1, 0, time * 3.5f, f0 - time, f1 - time,
                        col(bright * 0.78f, bright * 0.64f, bright * 0.45f, alpha * 0.55f * (1 - f0 * 0.7f)), col(bright * 0.8f, bright * 0.68f, bright * 0.5f, alpha * 0.55f * (1 - f1 * 0.7f)), 2);
            }
            pose.popPose();
        }
    }

    static boolean enabled() { return DisasterConfig.get().renderFunnelMeshes; }
    static DisasterType unused() { return DisasterType.DROUGHT; }
}
