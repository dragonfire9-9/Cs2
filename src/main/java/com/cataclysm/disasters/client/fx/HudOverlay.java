package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.DisasterType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Full-screen colour grading, vignette, lightning flash, emergency alert banners and the activation countdown. */
public final class HudOverlay {
    private static final ResourceLocation VIGNETTE = NaturalDisasters.id("textures/misc/vignette.png");
    private static final ResourceLocation ICONS = NaturalDisasters.id("textures/gui/disaster_icons.png");

    private HudOverlay() {}

    /** The loaded disaster's mark over the hotbar, the charge ring round the crosshair, and NO TARGET IN RANGE. */
    private static void designator(GuiGraphics g, Minecraft mc, int w, int h) {
        if (mc.screen != null || !com.cataclysm.disasters.client.state.RemoteTargeting.holdingRemote()) return;
        var anim = com.cataclysm.disasters.client.anim.RemoteAnimator.INSTANCE;
        if (anim.state() == com.cataclysm.disasters.client.anim.RemoteAnimator.State.HIDDEN) return;
        var sel = com.cataclysm.disasters.client.state.RemoteTargeting.loaded();
        DisasterType t = DisasterType.byId(sel.disaster());
        int color = 0xFF000000 | t.color;
        long now = System.currentTimeMillis();
        boolean charging = anim.isCharging();
        int baseY = h - 62 - (mc.player.isCreative() ? 0 : 10);
        // mark: icon, name, level and terrain damage state
        String title = charging ? com.cataclysm.disasters.disaster.DisasterSpecs.chargeWords(t) : t.displayName.toUpperCase() + "  L" + sel.intensity();
        String sub = "TERRAIN DAMAGE " + (ClientDisasterState.terrainDamage ? "ON" : "OFF");
        int tw = Math.max(mc.font.width(title), (int) (mc.font.width(sub) * 0.75f)) + 22;
        int x = (w - tw) / 2;
        g.fill(x - 2, baseY - 2, x + tw + 2, baseY + 18, 0x90000000);
        RenderSystem.enableBlend();
        int idx = t.ordinal();
        g.blit(ICONS, x, baseY, 16, 16, (idx % 4) * 32, (idx / 4) * 32, 32, 32, 128, 128);
        g.drawString(mc.font, title, x + 20, baseY, charging ? color : 0xFFFFFFFF, true);
        g.pose().pushPose();
        g.pose().translate(x + 20, baseY + 10, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(mc.font, sub, 0, 0, ClientDisasterState.terrainDamage ? 0xFFE0A060 : 0xFF70C0A0, true);
        g.pose().popPose();
        // charge ring round the crosshair
        float c = anim.chargeProgress();
        if (charging && c > 0) {
            int cx = w / 2, cy = h / 2;
            int n = 32;
            for (int i = 0; i < n; i++) {
                float a = -Mth.HALF_PI + i * Mth.TWO_PI / n;
                boolean lit = i < c * n;
                int px = cx + Math.round(Mth.cos(a) * 11), py = cy + Math.round(Mth.sin(a) * 11);
                g.fill(px - 1, py - 1, px + 1, py + 1, lit ? color : 0x50FFFFFF);
            }
        }
        if (now - com.cataclysm.disasters.client.state.RemoteTargeting.noTargetAt < 1800) {
            String s = "NO TARGET IN RANGE";
            g.drawString(mc.font, s, (w - mc.font.width(s)) / 2, h / 2 + 18, 0xFFFF5A4A, true);
        } else if (com.cataclysm.disasters.client.state.RemoteTargeting.target != null && !charging && anim.state() == com.cataclysm.disasters.client.anim.RemoteAnimator.State.IDLE) {
            String s = Math.round(com.cataclysm.disasters.client.state.RemoteTargeting.targetDistance) + "m";
            g.pose().pushPose();
            g.pose().translate(w / 2f + 8, h / 2f + 6, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.drawString(mc.font, s, 0, 0, 0xC0FFFFFF, true);
            g.pose().popPose();
        }
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        int w = g.guiWidth(), h = g.guiHeight();
        boolean post = CinematicPost.active();
        if (!post && DisasterConfig.get().colorGrading && Atmosphere.gradeA > 0.005f) {
            int a = (int) (Mth.clamp(Atmosphere.gradeA, 0, 0.5f) * 255);
            g.fill(0, 0, w, h, a << 24 | (int) (Atmosphere.gradeR * 255) << 16 | (int) (Atmosphere.gradeG * 255) << 8 | (int) (Atmosphere.gradeB * 255));
        }
        if (!post && Atmosphere.vignette > 0.01f) {
            RenderSystem.enableBlend();
            g.setColor(1, 1, 1, Mth.clamp(Atmosphere.vignette, 0, 0.9f));
            g.blit(VIGNETTE, 0, 0, w, h, 0, 0, 256, 256, 256, 256);
            g.setColor(1, 1, 1, 1);
        }
        if (!post && Atmosphere.flash > 0.02f) g.fill(0, 0, w, h, (int) (Atmosphere.flash * 150) << 24 | 0xEEF2FF);
        designator(g, mc, w, h);
        if (!DisasterConfig.get().hudAlerts) return;

        // alert banner
        var alert = ClientDisasterState.ALERTS.peekLast();
        long now = System.currentTimeMillis();
        if (alert != null && now - alert.time() < 9000) {
            float age = (now - alert.time()) / 1000f;
            float slide = Mth.clamp(age * 4, 0, 1) * Mth.clamp((9 - age) * 2, 0, 1);
            String title = "\u26A0 " + alert.type().displayName.toUpperCase() + (alert.natural() ? " WARNING" : " INITIATED");
            Vec3 p = mc.player.position();
            double dx = alert.pos().x - p.x, dz = alert.pos().z - p.z;
            String sub = "Level " + alert.intensity() + " " + DisasterType.intensityName(alert.intensity()) + " \u2022 " + Math.round(Math.sqrt(dx * dx + dz * dz)) + "m " + ClientDisasterState.compass(dx, dz) + " \u2022 Seek shelter";
            int bw = Math.min(w - 8, Math.max(mc.font.width(title), mc.font.width(sub)) + 44), bh = 34, x = (w - bw) / 2, y = (int) (-bh + (bh + 6) * slide);
            boolean blink = (now / 300) % 2 == 0;
            g.fill(x, y, x + bw, y + bh, 0xE0200808);
            g.fill(x, y, x + bw, y + 3, blink ? 0xFFE8382E : 0xFF801A14);
            for (int i = 0; i < bw; i += 10) g.fill(x + i, y + bh - 3, x + i + 5, y + bh, 0xFFE0B020);
            int idx = alert.type().ordinal();
            RenderSystem.enableBlend();
            g.blit(ICONS, x + 6, y + 6, 22, 22, (idx % 4) * 32, (idx / 4) * 32, 32, 32, 128, 128);
            g.drawString(mc.font, title, x + 34, y + 7, blink ? 0xFFFF5A4A : 0xFFFFFFFF, false);
            g.drawString(mc.font, sub, x + 34, y + 19, 0xFFE0C890, false);
        }
        // inside a disaster
        var nearest = ClientDisasterState.nearest(mc.player.position());
        if (nearest != null && nearest.horizontalDistance(mc.player.position()) < nearest.radius()) {
            String zone = nearest.cur.fused()
                    ? com.cataclysm.disasters.disaster.Catastrophes.name(nearest.type(), DisasterType.byId(nearest.cur.fusedType())) + " CATASTROPHE"
                    : nearest.type().displayName;
            String s = "▲ INSIDE " + zone.toUpperCase() + " ZONE";
            int c = (now / 500) % 2 == 0 ? 0xFFFF6A50 : 0xFFFFB0A0;
            g.drawString(mc.font, s, w - mc.font.width(s) - 6, h - 60, c, true);
        }
        CinematicHud.renderBanner(g, mc, w, h);
        // countdown
        if (DisasterConfig.get().cinematicCountdown && CinematicHud.renderCountdown(g, mc, w, h)) return;
        if (ClientDisasterState.countdownSeconds > 0) {
            String s = DisasterType.byId(ClientDisasterState.countdownType).displayName.toUpperCase() + " IN " + ClientDisasterState.countdownSeconds;
            g.pose().pushPose();
            g.pose().translate(w / 2f, h / 2f - 40, 0);
            g.pose().scale(2, 2, 1);
            g.drawCenteredString(mc.font, s, 0, 0, 0xFFFF4A3A);
            g.pose().popPose();
        }
    }
}
