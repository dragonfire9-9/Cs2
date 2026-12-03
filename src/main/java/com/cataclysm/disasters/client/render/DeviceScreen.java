package com.cataclysm.disasters.client.render;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.disaster.Conditions;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.item.RemoteState;
import com.cataclysm.disasters.registry.ModComponents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Live display of the handheld device: status bar, weather, armed disaster, countdown, nearest active
 * disaster and a scrolling warning ticker. Drawn in a 120 x 90 virtual-pixel canvas mapped onto the screen face.
 */
public final class DeviceScreen {
    public static final int W = 120, H = 90;
    private static final ResourceLocation WHITE = NaturalDisasters.id("textures/misc/white.png");

    private DeviceScreen() {}

    public static void draw(PoseStack pose, MultiBufferSource buffers, ItemStack stack, float power, float flash, float time) {
        if (power <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        // Never cache the consumer: text rendering switches the shared buffer, which ends any builder we hold.
        MultiBufferSource quad = buffers;
        Matrix4f m = pose.last().pose();
        int alpha = (int) (power * 255);
        // backlight
        fill(quad, pose, 0, 0, W, H, argb((int) (alpha * 0.92f), 6, 26, 22));
        int level = ClientDisasterState.alertLevel();
        int statusColor = switch (level) { case 3 -> 0xE8302A; case 2 -> 0xF08A24; case 1 -> 0xE8C93A; default -> 0x3AE07A; };
        boolean blink = (System.currentTimeMillis() / 400) % 2 == 0;
        // header bar
        fill(quad, pose, 0, 0, W, 11, argb(alpha, (statusColor >> 16 & 255) / 3, (statusColor >> 8 & 255) / 3, (statusColor & 255) / 3));
        if (flash > 0) fill(quad, pose, 0, 0, W, H, argb((int) (flash * 160), 200, 255, 230));
        pose.pushPose();
        pose.translate(0, 0, 0.3f);
        m = pose.last().pose();
        int text = argb(alpha, 160, 255, 200);
        int dim = argb(alpha, 90, 170, 130);
        String status = switch (level) { case 3 -> "EMERGENCY"; case 2 -> "WARNING"; case 1 -> "WATCH"; default -> "NORMAL"; };
        if (power < 0.9f && time < 1) {
            str(font, m, buffers, "EDCU-7 BOOT", 30, 40, text);
            pose.popPose();
            return;
        }
        str(font, m, buffers, "EDCU-7", 2, 2, argb(alpha, 230, 255, 240));
        if (level < 3 || blink) str(font, m, buffers, status, W - 2 - font.width(status), 2, argb(alpha, statusColor >> 16 & 255, statusColor >> 8 & 255, statusColor & 255));

        Conditions c = ClientDisasterState.conditions;
        str(font, m, buffers, String.format("%s %.0f°C", c.weatherName(), c.temperatureC()), 2, 14, text);
        str(font, m, buffers, String.format("WIND %.0fm/s %s", c.windSpeed(), ClientDisasterState.compass(Math.cos(c.windDir()), Math.sin(c.windDir()))), 2, 24, dim);
        str(font, m, buffers, String.format("%.0fhPa RH%.0f%%", c.pressure(), c.humidity()), 2, 34, dim);

        RemoteState sel = stack.getOrDefault(ModComponents.REMOTE_STATE, RemoteState.DEFAULT);
        DisasterType st = DisasterType.byId(sel.disaster());
        fill(quad, pose, 0, 45, W, 46, argb(alpha / 2, 90, 200, 150));
        String armed = shorten(font, st.displayName.toUpperCase(), 84);
        str(font, m, buffers, armed, 2, 48, argb(alpha, 255, 120, 100));
        str(font, m, buffers, "L" + sel.intensity(), W - 2 - font.width("L" + sel.intensity()), 48, argb(alpha, 255, 200, 90));
        for (int i = 0; i < 5; i++) fill(quad, pose, 2 + i * 8, 58, 8 + i * 8, 60, i < sel.intensity() ? argb(alpha, 255, 90 + i * 20, 60) : argb(alpha / 3, 120, 120, 120));

        if (ClientDisasterState.countdownSeconds >= 0) {
            String cd = "T-" + ClientDisasterState.countdownSeconds;
            if (blink) {
                fill(quad, pose, 46, 52, W - 2, 72, argb(alpha, 120, 20, 16));
                str(font, m, buffers, cd, W - 4 - font.width(cd), 58, argb(alpha, 255, 230, 220));
            }
        }

        var player = mc.player;
        String line;
        if (ClientDisasterState.DISASTERS.isEmpty()) line = "NO ACTIVE EVENTS";
        else {
            var n = ClientDisasterState.nearest(player.position());
            Vec3 p = player.position();
            double d = n.horizontalDistance(p);
            line = ClientDisasterState.DISASTERS.size() + " ACTIVE | " + n.type().displayName.toUpperCase() + " " + (d < n.radius() ? "HERE" : Math.round(d) + "m " + ClientDisasterState.compass(n.cur.x() - p.x, n.cur.z() - p.z));
        }
        // ticker: a character-window marquee so the text never leaves the glass
        if (font.width(line) > W - 4) {
            String loop = line + "   \u2022   ";
            int start = (int) (time * 6) % loop.length();
            String doubled = loop + loop;
            String window = doubled.substring(start);
            line = font.plainSubstrByWidth(window, W - 4);
        }
        str(font, m, buffers, line, 2, 66, level >= 2 ? argb(alpha, 255, 170, 90) : text);
        String warn = warning();
        str(font, m, buffers, shorten(font, warn, W - 4), 2, 78, level >= 3 && blink ? argb(alpha, 255, 80, 70) : dim);
        pose.popPose();
    }

    private static String warning() {
        Conditions c = ClientDisasterState.conditions;
        int best = -1; float br = 0;
        for (int i = 0; i < c.risk().length; i++) if (c.risk()[i] > br) { br = c.risk()[i]; best = i; }
        if (best >= 0 && br > 0.25f) return DisasterType.byId(best).displayName.toUpperCase() + " RISK " + Math.round(br * 100) + "%";
        return c.seasonName().toUpperCase() + " | " + c.biome().toUpperCase();
    }

    private static String shorten(Font f, String s, int w) {
        if (f.width(s) <= w) return s;
        while (s.length() > 1 && f.width(s + ".") > w) s = s.substring(0, s.length() - 1);
        return s + ".";
    }

    private static void str(Font font, Matrix4f m, MultiBufferSource buf, String s, float x, float y, int color) {
        font.drawInBatch(s, x, y, color, false, m, buf, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
    }

    static int argb(int a, int r, int g, int b) { return (Math.max(0, Math.min(255, a)) << 24) | (r << 16) | (g << 8) | b; }

    static void fill(MultiBufferSource buffers, PoseStack pose, float x0, float y0, float x1, float y1, int color) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE));
        PoseStack.Pose p = pose.last();
        // the canvas is y-down with a flipped scale, so wind the quad to face the viewer
        vc.addVertex(p, x0, y0, 0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 0, -1);
        vc.addVertex(p, x0, y1, 0).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 0, -1);
        vc.addVertex(p, x1, y1, 0).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 0, -1);
        vc.addVertex(p, x1, y0, 0).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0, 0, -1);
    }

    static float animTime() { return RemoteAnimator.INSTANCE.ledPulse / 3f; }
}
