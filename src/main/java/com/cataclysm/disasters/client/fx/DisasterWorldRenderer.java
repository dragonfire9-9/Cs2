package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Large-scale volumetric-looking meshes that particles alone cannot convey: tornado funnels and wall clouds,
 * supercell mesocyclones, the hurricane's spiral cloud shield, volcanic ash columns, wildfire smoke plumes and
 * the curling crest of a tsunami. Meshes are layered translucent shells with scrolling noise textures.
 */
public final class DisasterWorldRenderer {
    private static final ResourceLocation FUNNEL = NaturalDisasters.id("textures/environment/funnel.png");
    private static final ResourceLocation CLOUD = NaturalDisasters.id("textures/environment/storm_cloud.png");
    private static final ResourceLocation SPIRAL = NaturalDisasters.id("textures/environment/hurricane.png");
    private static final ResourceLocation FOAM = NaturalDisasters.id("textures/environment/wave_foam.png");
    private static final ResourceLocation ASH = NaturalDisasters.id("textures/environment/ash_column.png");

    private DisasterWorldRenderer() {}

    private static int dbgFrames;

    public static void render(WorldRenderContext ctx) {
        if (Boolean.getBoolean("nd.debugRender") && dbgFrames++ % 120 == 0)
            NaturalDisasters.LOG.info("[render-debug] fog={}..{} shape={} rd={} disasters={} meshes={} strengths={}", com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart(), com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd(), com.mojang.blaze3d.systems.RenderSystem.getShaderFogShape(), Minecraft.getInstance().options.getEffectiveRenderDistance(), ClientDisasterState.DISASTERS.size(), DisasterConfig.get().renderFunnelMeshes,
                    ClientDisasterState.DISASTERS.values().stream().map(t -> t.type() + ":" + t.smoothStrength + "@" + Math.round(t.horizontalDistance(ctx.camera().getPosition())) + " e0=" + t.cur.e0() + " e1=" + t.cur.e1() + " y=" + t.cur.y() + " camY=" + ctx.camera().getPosition().y).toList());
        if (!DisasterConfig.get().renderFunnelMeshes || ClientDisasterState.DISASTERS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
        float ip = ClientDisasterState.interp(pt);
        Vec3 cam = ctx.camera().getPosition();
        // The model-view stack already carries the camera rotation at this stage (LevelRenderer pushes it),
        // so geometry is supplied in camera-relative world axes with an identity pose.
        PoseStack pose = new PoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        // Entity shaders multiply by the lightmap and overlay textures, which vanilla has already unbound by
        // this stage of the frame; without them every vertex comes out fully transparent.
        ctx.lightmapTextureManager().turnOnLightLayer();
        mc.gameRenderer.overlayTexture().setupOverlayColor();
        // Storm fog is tuned for the terrain; giant structures (cloud bases, funnels, plumes) are lit volumes that
        // should still read as silhouettes through it, so they get a longer, softer fog range of their own.
        float fogStart = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart(), fogEnd = com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd();
        float terrainEnd = mc.gameRenderer.getRenderDistance();
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(Math.max(fogStart, terrainEnd * 0.55f));
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(Math.max(fogEnd, Math.max(terrainEnd * 1.7f, 320)));
        float time = (mc.level.getGameTime() + pt) / 20f;
        float bright = Mth.clamp(mc.level.getSkyDarken(pt) * (1 - Atmosphere.skyDark * 0.45f) + Atmosphere.flash * 0.8f, 0.12f, 1.2f);

        for (var t : ClientDisasterState.DISASTERS.values()) {
            double x = t.x(ip), y = t.y(ip), z = t.z(ip);
            if (cam.distanceToSqr(x, cam.y, z) > Math.pow(t.radius() + 600, 2)) continue;
            float s = t.smoothStrength;
            pose.pushPose();
            pose.translate(x - cam.x, y - cam.y, z - cam.z);
            switch (t.type()) {
                case TORNADO -> tornado(pose, buffers, t.e(0, ip), t.e(1, ip), t.intensity(), s, time, bright);
                case SUPERCELL -> mesocyclone(pose, buffers, t.radius() * 0.75f, t.e(1, ip), s, time, bright, 0.6f);
                case HURRICANE -> hurricane(pose, buffers, t.radius(), t.e(0, ip), s, time, bright, cam.y - y);
                case VOLCANO -> volcano(pose, buffers, t, ip, time, bright);
                case WILDFIRE -> plume(pose, buffers, Math.max(6, t.e(0, ip) * 0.5f), 70 + t.intensity() * 15, s, time, bright, 0.55f);
                case TSUNAMI -> tsunami(pose, buffers, t, ip, time, bright, cam, x, z);
                default -> {}
            }
            SignatureEffects.render(t, pose, buffers, cam, x, y, z, ip, time, bright);
            pose.popPose();
        }
        SignatureEffects.curtains(pose, buffers, cam, time, bright);
        buffers.endBatch();
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(fogStart);
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(fogEnd);
        mc.gameRenderer.overlayTexture().teardownOverlayColor();
        ctx.lightmapTextureManager().turnOffLightLayer();
    }

    // ------------------------------------------------------------------ meshes

    static int col(float r, float g, float b, float a) {
        return (int) (Mth.clamp(a, 0, 1) * 255) << 24 | (int) (Mth.clamp(r, 0, 1) * 255) << 16 | (int) (Mth.clamp(g, 0, 1) * 255) << 8 | (int) (Mth.clamp(b, 0, 1) * 255);
    }

    /** Ring strip between two horizontal circles (y0,r0)->(y1,r1), with optional centre wobble. */
    static void band(VertexConsumer vc, PoseStack.Pose p, int seg, float y0, float r0, float y1, float r1, float ox0, float oz0, float ox1, float oz1,
                             float uOff, float v0, float v1, int c0, int c1, float uRepeat) {
        for (int i = 0; i < seg; i++) {
            float a0 = i / (float) seg * Mth.TWO_PI, a1 = (i + 1) / (float) seg * Mth.TWO_PI;
            float u0 = i / (float) seg * uRepeat + uOff, u1 = (i + 1) / (float) seg * uRepeat + uOff;
            float c0x = Mth.cos(a0), s0 = Mth.sin(a0), c1x = Mth.cos(a1), s1 = Mth.sin(a1);
            vtx(vc, p, ox0 + c0x * r0, y0, oz0 + s0 * r0, u0, v0, c0, c0x, s0);
            vtx(vc, p, ox1 + c0x * r1, y1, oz1 + s0 * r1, u0, v1, c1, c0x, s0);
            vtx(vc, p, ox1 + c1x * r1, y1, oz1 + s1 * r1, u1, v1, c1, c1x, s1);
            vtx(vc, p, ox0 + c1x * r0, y0, oz0 + s1 * r0, u1, v0, c0, c1x, s1);
        }
    }

    static void vtx(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, int c, float nx, float nz) {
        vc.addVertex(p, x, y, z).setColor(c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, nx, 0, nz);
    }

    /** Horizontal disk (annulus) from r0 to r1 at height y. */
    static void disk(VertexConsumer vc, PoseStack.Pose p, int seg, float y, float r0, float r1, float rot, int cIn, int cOut, float uvScale) {
        for (int i = 0; i < seg; i++) {
            float a0 = i / (float) seg * Mth.TWO_PI + rot, a1 = (i + 1) / (float) seg * Mth.TWO_PI + rot;
            float[][] pts = {{Mth.cos(a0) * r0, Mth.sin(a0) * r0}, {Mth.cos(a0) * r1, Mth.sin(a0) * r1}, {Mth.cos(a1) * r1, Mth.sin(a1) * r1}, {Mth.cos(a1) * r0, Mth.sin(a1) * r0}};
            int[] cs = {cIn, cOut, cOut, cIn};
            for (int k = 0; k < 4; k++) {
                float u = 0.5f + (pts[k][0] * Mth.cos(rot) - pts[k][1] * Mth.sin(rot)) / (r1 * 2) * uvScale;
                float v = 0.5f + (pts[k][0] * Mth.sin(rot) + pts[k][1] * Mth.cos(rot)) / (r1 * 2) * uvScale;
                vc.addVertex(p, pts[k][0], y, pts[k][1]).setColor(cs[k]).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, -1, 0);
            }
        }
    }

    static void tornado(PoseStack pose, MultiBufferSource buf, float fr, float height, int intensity, float s, float time, float bright) {
        if (fr <= 0.1f || s <= 0.01f) return;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(FUNNEL));
        PoseStack.Pose p = pose.last();
        int slices = 28;
        float H = Math.max(40, height);
        // condensation funnel: narrow at the ground widening into the wall cloud, rope-like sway
        for (int layer = 0; layer < 3; layer++) {
            float lr = 1f + layer * 0.22f;
            float spin = time * (2.2f + intensity * 0.5f) * (layer == 1 ? -0.7f : 1f);
            float alpha = (layer == 0 ? 1f : layer == 1 ? 0.6f : 0.32f) * Math.min(1, s * 1.4f);
            for (int i = 0; i < slices; i++) {
                float f0 = i / (float) slices, f1 = (i + 1) / (float) slices;
                float y0 = f0 * H, y1 = f1 * H;
                float r0 = radiusAt(f0, fr, intensity) * lr, r1 = radiusAt(f1, fr, intensity) * lr;
                float ox0 = sway(f0, time), oz0 = sway(f0 + 3.1f, time * 0.8f), ox1 = sway(f1, time), oz1 = sway(f1 + 3.1f, time * 0.8f);
                // dense, dark condensation funnel: darkest and dust-stained near the ground, greyer aloft
                float b = Math.max(0.28f, bright);
                float shade0 = b * (0.3f + 0.22f * f0 + layer * 0.08f), shade1 = b * (0.3f + 0.22f * f1 + layer * 0.08f);
                float a0 = alpha * Math.min(1, f0 * 8 + 0.4f), a1 = alpha * Math.min(1, f1 * 8 + 0.4f);
                band(vc, p, 20, y0, r0, y1, r1, ox0, oz0, ox1, oz1, spin, f0 * 2 - time * 0.6f, f1 * 2 - time * 0.6f,
                        col(shade0 * (1.08f - f0 * 0.12f), shade0 * (0.98f - f0 * 0.02f), shade0 * (0.86f + f0 * 0.14f), a0),
                        col(shade1 * (1.08f - f1 * 0.12f), shade1 * (0.98f - f1 * 0.02f), shade1 * (0.86f + f1 * 0.14f), a1), 2);
            }
        }
        // debris cloud at the base
        float dr = fr * (1.6f + intensity * 0.15f);
        for (int k = 0; k < 2; k++) {
            float spin = time * (3f + k);
            band(vc, p, 24, 0, dr * (0.7f + k * 0.3f), 6 + intensity * 2, dr * (1.1f + k * 0.35f), 0, 0, 0, 0, spin, 0, 1,
                    col(Math.max(0.28f, bright) * 0.5f, Math.max(0.28f, bright) * 0.41f, Math.max(0.28f, bright) * 0.31f, 0.85f * s), col(Math.max(0.28f, bright) * 0.55f, Math.max(0.28f, bright) * 0.48f, Math.max(0.28f, bright) * 0.4f, 0), 3);
        }
        // rotating wall cloud
        VertexConsumer cv = buf.getBuffer(RenderType.entityTranslucent(CLOUD));
        disk(cv, p, 40, H, 0, fr * 10 + 30, time * 0.25f, col(bright * 0.35f, bright * 0.37f, bright * 0.42f, 0.95f * s), col(bright * 0.4f, bright * 0.42f, bright * 0.48f, 0), 1.5f);
        band(cv, p, 40, H - 6 - intensity, fr * 3.2f, H, fr * 6, 0, 0, 0, 0, time * 0.15f, 0, 1, col(bright * 0.32f, bright * 0.34f, bright * 0.38f, 0.85f * s), col(bright * 0.35f, bright * 0.37f, bright * 0.42f, 0.9f * s), 3);
    }

    static float radiusAt(float f, float fr, int intensity) {
        float wedge = 0.25f + intensity * 0.12f;
        return fr * (wedge + (1 - wedge) * (float) Math.pow(f, 1.8)) * (1 + f * 1.8f);
    }

    static float sway(float f, float time) {
        return (float) (Math.sin(f * 4 + time * 0.7) * 3 + Math.sin(f * 9 + time * 1.3) * 1.2) * f * (1 - f) * 2;
    }

    static void mesocyclone(PoseStack pose, MultiBufferSource buf, float r, float base, float s, float time, float bright, float alpha) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(CLOUD));
        PoseStack.Pose p = pose.last();
        float b = Math.max(0.22f, bright);
        // near-black rotating base, a paler shelf cloud on its rim, and a lowered wall cloud at the centre
        disk(vc, p, 48, base, 0, r, time * 0.05f, col(b * 0.14f, b * 0.15f, b * 0.18f, 0.97f * s), col(b * 0.3f, b * 0.32f, b * 0.36f, 0.55f * s), 1.2f);
        disk(vc, p, 56, base - 3, r * 0.85f, r * 1.35f, -time * 0.03f, col(b * 0.42f, b * 0.44f, b * 0.48f, 0.75f * s), col(b * 0.5f, b * 0.52f, b * 0.56f, 0), 1.6f);
        disk(vc, p, 48, base + 8, 0, r * 1.6f, -time * 0.02f, col(b * 0.25f, b * 0.26f, b * 0.3f, 0.7f * s), col(b * 0.3f, b * 0.3f, b * 0.34f, 0), 2f);
        band(vc, p, 32, base - 14, r * 0.16f, base, r * 0.28f, 0, 0, 0, 0, time * 0.1f, 0, 1, col(b * 0.12f, b * 0.13f, b * 0.16f, 0.9f * s), col(b * 0.15f, b * 0.16f, b * 0.19f, 0.95f * s), 2);
    }

    private static void hurricane(PoseStack pose, MultiBufferSource buf, float r, float eye, float s, float time, float bright, double camAbove) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(SPIRAL));
        PoseStack.Pose p = pose.last();
        float h = 115;
        float b = bright * 0.75f;
        for (int k = 0; k < 3; k++) {
            disk(vc, p, 64, h + k * 10, eye * 0.6f, r * (1.1f + k * 0.15f), -time * (0.04f - k * 0.008f), col(b * 0.85f, b * 0.9f, b, 0.85f * s), col(b, b, b, 0.3f * s), 1);
        }
        // eyewall cylinder
        VertexConsumer cv = buf.getBuffer(RenderType.entityTranslucent(CLOUD));
        band(cv, p, 40, 20, eye * 1.05f, h + 20, eye * 1.6f, 0, 0, 0, 0, time * 0.2f, 0, 3, col(b * 0.7f, b * 0.75f, b * 0.8f, 0.85f * s), col(b, b, b, 0.9f * s), 4);
    }

    private static void volcano(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, float time, float bright) {
        float phase = t.e(0, ip), vent = t.e(1, ip), power = t.e(3, ip);
        if (power <= 0.05f) return;
        float ventRel = (float) (vent - t.y(ip));
        float H = 60 + t.intensity() * 30 * power;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(ASH));
        PoseStack.Pose p = pose.last();
        int slices = 14;
        float b = Math.max(bright, 0.25f);
        for (int i = 0; i < slices; i++) {
            float f0 = i / (float) slices, f1 = (i + 1) / (float) slices;
            float r0 = 3 + f0 * f0 * (20 + t.intensity() * 12) * power, r1 = 3 + f1 * f1 * (20 + t.intensity() * 12) * power;
            float glow0 = Math.max(0, 1 - f0 * 4) * (phase == 2 ? 1 : 0.3f), glow1 = Math.max(0, 1 - f1 * 4) * (phase == 2 ? 1 : 0.3f);
            band(vc, p, 18, ventRel + f0 * H, r0, ventRel + f1 * H, r1, f0 * f0 * 12, 0, f1 * f1 * 12, 0, time * 0.05f, f0 * 2 - time * 0.25f, f1 * 2 - time * 0.25f,
                    col(b * 0.4f + glow0 * 0.8f, b * 0.36f + glow0 * 0.3f, b * 0.33f, 0.9f * power * (1 - f0 * 0.3f)),
                    col(b * 0.4f + glow1 * 0.8f, b * 0.36f + glow1 * 0.3f, b * 0.33f, 0.9f * power * (1 - f1 * 0.3f)), 2);
        }
        // umbrella cloud
        disk(vc, p, 40, ventRel + H, 0, 30 + t.intensity() * 18 * power, time * 0.02f, col(b * 0.35f, b * 0.32f, b * 0.3f, 0.9f * power), col(b * 0.4f, b * 0.38f, b * 0.36f, 0), 1);
        float pyro = t.e(2, ip);
        if (pyro > 1) {
            VertexConsumer pv = buf.getBuffer(RenderType.entityTranslucent(ASH));
            band(pv, pose.last(), 48, 0, pyro - 2, 8, pyro + 3, 0, 0, 0, 0, time * 0.3f, 0, 1, col(0.6f, 0.45f, 0.35f, 0.85f), col(0.4f, 0.36f, 0.34f, 0), 6);
        }
    }

    private static void plume(PoseStack pose, MultiBufferSource buf, float r, float H, float s, float time, float bright, float alpha) {
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(ASH));
        PoseStack.Pose p = pose.last();
        int slices = 10;
        for (int i = 0; i < slices; i++) {
            float f0 = i / (float) slices, f1 = (i + 1) / (float) slices;
            float lean0 = f0 * f0 * 25, lean1 = f1 * f1 * 25;
            band(vc, p, 16, 4 + f0 * H, r * (0.6f + f0 * 1.8f), 4 + f1 * H, r * (0.6f + f1 * 1.8f), lean0, 0, lean1, 0, time * 0.05f, f0 - time * 0.2f, f1 - time * 0.2f,
                    col(bright * 0.45f + (1 - f0) * 0.25f, bright * 0.38f + (1 - f0) * 0.08f, bright * 0.33f, alpha * s * (1 - f0)), col(bright * 0.45f, bright * 0.4f, bright * 0.36f, alpha * s * (1 - f1)), 2);
        }
    }

    private static void tsunami(PoseStack pose, MultiBufferSource buf, ClientDisasterState.Tracked t, float ip, float time, float bright, Vec3 cam, double x, double z) {
        float front = t.e(0, ip), h = t.e(1, ip), hw = t.e(2, ip), sea = t.e(3, ip);
        if (h < 0.5f) return;
        double ux = t.cur.dirX(), uz = t.cur.dirZ();
        if (ux * ux + uz * uz < 1e-4) return;
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(FOAM));
        PoseStack.Pose p = pose.last();
        float baseY = (float) (sea - t.y(ip));
        float fx = (float) (ux * front), fz = (float) (uz * front);
        float px = (float) -uz, pz = (float) ux;
        int segs = 24;
        // crest lip: a curling sheet just ahead of the water wall
        int prof = 8;
        for (int i = 0; i < segs; i++) {
            float w0 = (i / (float) segs * 2 - 1) * hw, w1 = ((i + 1) / (float) segs * 2 - 1) * hw;
            float e0 = 1 - (float) Math.pow(Math.abs(w0) / hw, 4), e1 = 1 - (float) Math.pow(Math.abs(w1) / hw, 4);
            for (int k = 0; k < prof; k++) {
                float a0 = k / (float) prof * Mth.PI * 0.9f, a1 = (k + 1) / (float) prof * Mth.PI * 0.9f;
                float[] q0 = lip(a0, h), q1 = lip(a1, h);
                int c0 = col(0.75f * bright, 0.88f * bright, bright, 0.8f), c1 = col(0.85f * bright, 0.95f * bright, bright, 0.75f);
                float uo = time * 0.4f;
                quad(vc, p,
                        fx + px * w0 + (float) ux * q0[0] * e0, baseY + q0[1] * e0, fz + pz * w0 + (float) uz * q0[0] * e0,
                        fx + px * w1 + (float) ux * q0[0] * e1, baseY + q0[1] * e1, fz + pz * w1 + (float) uz * q0[0] * e1,
                        fx + px * w1 + (float) ux * q1[0] * e1, baseY + q1[1] * e1, fz + pz * w1 + (float) uz * q1[0] * e1,
                        fx + px * w0 + (float) ux * q1[0] * e0, baseY + q1[1] * e0, fz + pz * w0 + (float) uz * q1[0] * e0,
                        w0 / 8 + uo, k / (float) prof, w1 / 8 + uo, (k + 1f) / prof, c0, c1);
            }
        }
    }

    /** Curl profile of the breaking crest (forward, up) for parameter a in [0, 0.9pi]. */
    private static float[] lip(float a, float h) {
        float r = h * 0.45f;
        return new float[]{-r + Mth.sin(a) * r * 1.2f + 1, h * 0.55f + (1 - Mth.cos(a)) * r};
    }

    static void quad(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
                             float u0, float v0, float u1, float v1, int c0, int c1) {
        vc.addVertex(p, x0, y0, z0).setColor(c0).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 1, 0);
        vc.addVertex(p, x1, y1, z1).setColor(c0).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 1, 0);
        vc.addVertex(p, x2, y2, z2).setColor(c1).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 1, 0);
        vc.addVertex(p, x3, y3, z3).setColor(c1).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 1, 0);
    }
}
