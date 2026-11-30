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

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (DisasterConfig.get().colorGrading && Atmosphere.gradeA > 0.005f) {
            int a = (int) (Mth.clamp(Atmosphere.gradeA, 0, 0.5f) * 255);
            g.fill(0, 0, w, h, a << 24 | (int) (Atmosphere.gradeR * 255) << 16 | (int) (Atmosphere.gradeG * 255) << 8 | (int) (Atmosphere.gradeB * 255));
        }
        if (Atmosphere.vignette > 0.01f) {
            RenderSystem.enableBlend();
            g.setColor(1, 1, 1, Mth.clamp(Atmosphere.vignette, 0, 0.9f));
            g.blit(VIGNETTE, 0, 0, w, h, 0, 0, 256, 256, 256, 256);
            g.setColor(1, 1, 1, 1);
        }
        if (Atmosphere.flash > 0.02f) g.fill(0, 0, w, h, (int) (Atmosphere.flash * 150) << 24 | 0xEEF2FF);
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
            String s = "▲ INSIDE " + nearest.type().displayName.toUpperCase() + " ZONE";
            int c = (now / 500) % 2 == 0 ? 0xFFFF6A50 : 0xFFFFB0A0;
            g.drawString(mc.font, s, w - mc.font.width(s) - 6, h - 60, c, true);
        }
        // countdown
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
