package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.cataclysm.disasters.client.state.RemoteTargeting;
import com.cataclysm.disasters.disaster.DisasterSpecs;
import com.cataclysm.disasters.disaster.DisasterType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.cataclysm.disasters.client.fx.DisasterWorldRenderer.*;

/**
 * Designation marker drawn on the ground where the remote is aimed: the loaded disaster's footprint to scale
 * (dashed outer ring = everything it touches, solid ring = where it destroys), a turning reticle, and a pillar
 * of light that tightens and brightens while the button is held.
 */
public final class TargetMarker {
    private TargetMarker() {}

    public static void render(WorldRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || !RemoteTargeting.holdingRemote()) return;
        RemoteAnimator anim = RemoteAnimator.INSTANCE;
        if (anim.state() == RemoteAnimator.State.HIDDEN || anim.state() == RemoteAnimator.State.EQUIP || anim.state() == RemoteAnimator.State.UNEQUIP) return;
        Vec3 t = RemoteTargeting.target;
        if (t == null) return;
        var sel = RemoteTargeting.loaded();
        DisasterType type = DisasterType.byId(sel.disaster());
        var f = DisasterSpecs.footprint(type, sel.intensity());
        float pt = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
        float time = (mc.level.getGameTime() + pt) / 20f;
        float charge = anim.chargeProgress();
        Vec3 cam = ctx.camera().getPosition();
        int rgb = type.color;
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;

        mc.gameRenderer.lightTexture().turnOnLightLayer();
        mc.gameRenderer.overlayTexture().setupOverlayColor();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        pose.translate(t.x - cam.x, t.y - cam.y + 0.08, t.z - cam.z);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(SignatureEffects.STREAK));
        PoseStack.Pose p = pose.last();
        // footprint: everything it touches (dashed, slowly turning) and where it destroys (solid)
        int dashes = Math.max(16, (int) (f.area() * 0.8f));
        for (int i = 0; i < dashes; i += 2) groundArc(vc, p, f.area(), 0.35f, i * Mth.TWO_PI / dashes + time * 0.05f, (i + 1) * Mth.TWO_PI / dashes + time * 0.05f, col(r, g, b, 0.55f));
        groundArc(vc, p, f.damage(), 0.5f + charge * 0.4f, 0, Mth.TWO_PI, col(r, g, b, 0.45f + charge * 0.5f));
        if (f.core() > 1) groundArc(vc, p, f.core(), 0.3f, 0, Mth.TWO_PI, col(1, 1, 1, 0.5f));
        // reticle: four ticks turning, closing in as it charges
        float rr = 2.2f - charge * 1.2f;
        for (int k = 0; k < 4; k++) {
            float a = time * 1.2f + k * Mth.HALF_PI;
            groundArc(vc, p, rr, 0.18f, a, a + 0.9f, col(1, 1, 1, 0.9f));
        }
        // designation pillar
        VertexConsumer pv = buf.getBuffer(RenderType.entityTranslucentEmissive(SignatureEffects.GLOW));
        float w = 0.25f + charge * 0.35f, h = 60 + charge * 80;
        int c0 = col(r, g, b, 0.35f + charge * 0.6f), c1 = col(r, g, b, 0);
        band(pv, pose.last(), 12, 0, w, h, w * 0.4f, 0, 0, 0, 0, time, 0.5f, 0.5f, c0, c1, 1);
        buf.endBatch();
        mc.gameRenderer.overlayTexture().teardownOverlayColor();
        mc.gameRenderer.lightTexture().turnOffLightLayer();
    }

    /** Flat ring segment lying on the ground. */
    private static void groundArc(VertexConsumer vc, PoseStack.Pose p, float radius, float width, float a0, float a1, int c) {
        int seg = Math.max(2, (int) ((a1 - a0) * radius / 1.5f));
        for (int i = 0; i < seg; i++) {
            float t0 = a0 + (a1 - a0) * i / seg, t1 = a0 + (a1 - a0) * (i + 1) / seg;
            float r0 = radius - width / 2, r1 = radius + width / 2;
            SignatureEffects.put(vc, p, Mth.cos(t0) * r0, 0, Mth.sin(t0) * r0, 0, 0, c);
            SignatureEffects.put(vc, p, Mth.cos(t0) * r1, 0, Mth.sin(t0) * r1, 0, 1, c);
            SignatureEffects.put(vc, p, Mth.cos(t1) * r1, 0, Mth.sin(t1) * r1, 1, 1, c);
            SignatureEffects.put(vc, p, Mth.cos(t1) * r0, 0, Mth.sin(t1) * r0, 1, 0, c);
        }
    }
}
