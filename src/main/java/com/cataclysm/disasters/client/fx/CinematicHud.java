package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.registry.ModSounds;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Trailer-style launch countdown (cinema bars, a giant chromatic-split numeral inside a draining targeting
 * ring, rising ticks into a brass stinger) and the title card shown when two disasters fuse.
 */
public final class CinematicHud {
    private static final ResourceLocation ICONS = NaturalDisasters.id("textures/gui/disaster_icons.png");

    public static int total = -1;
    public static long startedAt, launchAt;
    public static int launchType = -1;

    private CinematicHud() {}

    // ------------------------------------------------------------------ countdown events

    public static void onCountdown(int type, int seconds) {
        long now = System.currentTimeMillis();
        if (seconds > 0 && (total < 0 || seconds > total || now - startedAt > 15000 || ClientDisasterState.countdownSeconds < 0)) {
            total = seconds;
            startedAt = now;
        }
        var sm = Minecraft.getInstance().getSoundManager();
        if (seconds > 0) {
            float step = Math.max(0, total - seconds);
            sm.play(SimpleSoundInstance.forUI(ModSounds.COUNTDOWN_TICK, 0.85f + step * 0.09f, 0.9f));
            if (seconds == Math.min(3, total)) sm.play(SimpleSoundInstance.forUI(ModSounds.COUNTDOWN_RISER, 1f, 0.55f));
            Atmosphere.kick += 0.18f;
        } else {
            launchAt = now;
            launchType = type;
            total = -1;
            sm.play(SimpleSoundInstance.forUI(ModSounds.COUNTDOWN_GO, 1f, 1f));
            Atmosphere.kick += 1.2f;
            Atmosphere.flash = Math.max(Atmosphere.flash, 0.6f);
        }
    }

    private static float easeOut(float x) { x = Mth.clamp(x, 0, 1); return 1 - (1 - x) * (1 - x) * (1 - x); }

    // ------------------------------------------------------------------ drawing

    private static void dotRing(GuiGraphics g, int cx, int cy, float radius, int n, float lit, float rot, int on, int off, int size) {
        for (int i = 0; i < n; i++) {
            float a = -Mth.HALF_PI + rot + i * Mth.TWO_PI / n;
            int px = cx + Math.round(Mth.cos(a) * radius), py = cy + Math.round(Mth.sin(a) * radius);
            g.fill(px - size / 2, py - size / 2, px - size / 2 + size, py - size / 2 + size, i < lit * n ? on : off);
        }
    }

    private static void bracket(GuiGraphics g, int x, int y, int dx, int dy, int len, int c) {
        g.fill(Math.min(x, x + dx * len), y, Math.max(x, x + dx * len) + 1, y + 1, c);
        g.fill(x, Math.min(y, y + dy * len), x + 1, Math.max(y, y + dy * len) + 1, c);
    }

    private static void spaced(GuiGraphics g, Font f, String s, int cx, int y, int color, int spacing) {
        int w = 0;
        for (char c : s.toCharArray()) w += f.width(String.valueOf(c)) + spacing;
        int x = cx - (w - spacing) / 2;
        for (char c : s.toCharArray()) { g.drawString(f, String.valueOf(c), x, y, color, false); x += f.width(String.valueOf(c)) + spacing; }
    }

    private static int alpha(int rgb, float a) { return (int) (Mth.clamp(a, 0, 1) * 255) << 24 | (rgb & 0xFFFFFF); }

    private static void edgeGlow(GuiGraphics g, int w, int h, int rgb, float a) {
        if (a <= 0.01f) return;
        int bands = 10;
        for (int i = 0; i < bands; i++) {
            int c = alpha(rgb, a * (1 - i / (float) bands) * 0.55f);
            int o = i * 3;
            g.fill(o, o, w - o, o + 3, c);
            g.fill(o, h - o - 3, w - o, h - o, c);
            g.fill(o, o + 3, o + 3, h - o - 3, c);
            g.fill(w - o - 3, o + 3, w - o, h - o - 3, c);
        }
    }

    /** Returns true if it drew (so the plain countdown is skipped). */
    public static boolean renderCountdown(GuiGraphics g, Minecraft mc, int w, int h) {
        long now = System.currentTimeMillis();
        Font font = mc.font;
        RenderSystem.enableBlend();
        // launch: flash, stamp, bars retract
        if (now - launchAt < 1600 && launchType >= 0) {
            float t = (now - launchAt) / 1600f;
            DisasterType type = DisasterType.byId(launchType);
            g.fill(0, 0, w, h, alpha(0xFFFFFF, (1 - t) * (1 - t) * (1 - t) * 0.45f));
            int bar = (int) (h * 0.09f * (1 - easeOut(t * 1.5f)));
            g.fill(0, 0, w, bar, 0xFF000000); g.fill(0, h - bar, w, h, 0xFF000000);
            edgeGlow(g, w, h, type.color, 1 - t);
            float k = Mth.clamp(h / 330f, 0.45f, 1.15f);
            float sc = (3.2f + t * 1.2f) * k;
            float fade = 1 - t * t;
            g.fill(0, h / 2 - (int) (24 * k), w, h / 2 + (int) (26 * k), alpha(0x000000, 0.55f * fade));
            g.pose().pushPose();
            g.pose().translate(w / 2f, h / 2f - 6 * k, 0);
            g.pose().scale(sc, sc, 1);
            String s = "DEPLOYED";
            g.drawString(font, s, -font.width(s) / 2 + 1, -4, alpha(0x000000, fade * 0.8f), false);
            g.drawString(font, s, -font.width(s) / 2, -4, alpha(type.color, fade), false);
            g.pose().popPose();
            g.pose().pushPose();
            g.pose().translate(w / 2f, h / 2f + 12 * k, 0);
            g.pose().scale(k, k, 1);
            spaced(g, font, type.displayName.toUpperCase(), 0, 0, alpha(0xFFFFFF, fade), 3);
            g.pose().popPose();
            return true;
        }
        int secs = ClientDisasterState.countdownSeconds;
        if (secs <= 0 || total <= 0) return false;
        DisasterType type = DisasterType.byId(ClientDisasterState.countdownType);
        int col = type.color;
        float e = Mth.clamp((now - ClientDisasterState.countdownSetAt) / 1000f, 0, 1);  // progress through this second
        float intro = easeOut((now - startedAt) / 450f);

        // cinema bars and pulsing edges
        int bar = (int) (h * 0.09f * intro);
        g.fill(0, 0, w, bar, 0xFF000000); g.fill(0, h - bar, w, h, 0xFF000000);
        g.fill(0, 0, w, h, alpha(0x000000, 0.25f * intro));
        edgeGlow(g, w, h, secs == 1 ? 0xFF2A1A : col, (1 - e) * (1 - e) * (secs == 1 ? 1f : 0.7f));

        // everything inside the reticle is laid out at a reference size and scaled to fit the GUI
        float k = Mth.clamp(h / 330f, 0.45f, 1.15f);
        g.pose().pushPose();
        g.pose().translate(w / 2f, h / 2f - 6 * k, 0);
        g.pose().scale(k, k, 1);
        int cx = 0, cy = 0;
        float spin = (now % 100000) / 1000f;
        // targeting rings
        dotRing(g, cx, cy, 52, 120, 1 - e, 0, alpha(col, 0.95f), 0x30FFFFFF, 2);
        dotRing(g, cx, cy, 60, 36, 1, spin * 0.6f, 0x70FFFFFF, 0, 1);
        dotRing(g, cx, cy, 44, 18, 1, -spin * 1.1f, alpha(col, 0.5f), 0, 1);
        int bc = alpha(0xFFFFFF, 0.6f), L = 10;
        bracket(g, cx - 92, cy - 70, 1, 1, L, bc); bracket(g, cx + 92, cy - 70, -1, 1, L, bc);
        bracket(g, cx - 92, cy + 70, 1, -1, L, bc); bracket(g, cx + 92, cy + 70, -1, -1, L, bc);
        // sweeping scanline through the reticle
        int sy = cy - 70 + (int) ((now % 1400) / 1400f * 140);
        g.fill(cx - 90, sy, cx + 90, sy + 1, alpha(col, 0.25f));

        // giant numeral: punch-in with chromatic split
        float punch = easeOut(e * 4);
        float sc = 6.5f * (1.55f - 0.55f * punch);
        float split = (1 - punch) * 4 + 0.6f;
        String n = Integer.toString(secs);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(sc, sc, 1);
        int nx = -font.width(n) / 2, ny = -4;
        float na = 0.35f + 0.65f * punch;
        g.drawString(font, n, nx - (int) Math.ceil(split / sc * 2), ny, alpha(0xFF3040, na * 0.8f), false);
        g.drawString(font, n, nx + (int) Math.ceil(split / sc * 2), ny, alpha(0x30E0FF, na * 0.8f), false);
        g.drawString(font, n, nx, ny, alpha(0xFFFFFF, na), false);
        g.pose().popPose();

        // header: icon + name; footer: level, lock and the countdown pips
        int idx = type.ordinal();
        spaced(g, font, "T - MINUS", cx, cy - 92, 0xB0FFFFFF, 3);
        String name = type.displayName.toUpperCase();
        int nw = font.width(name);
        g.blit(ICONS, cx - nw / 2 - 20, cy - 80, 16, 16, (idx % 4) * 32, (idx / 4) * 32, 32, 32, 128, 128);
        g.drawString(font, name, cx - nw / 2, cy - 76, alpha(col, 1), true);
        String lvl = "LEVEL " + ClientDisasterState.countdownIntensity + "  •  " + DisasterType.intensityName(ClientDisasterState.countdownIntensity).toUpperCase();
        spaced(g, font, lvl, cx, cy + 68, 0xD0FFFFFF, 1);
        boolean blink = (now / 250) % 2 == 0;
        spaced(g, font, "TARGET LOCKED", cx, cy + 80, blink ? 0xFFFF5A4A : 0x80FF5A4A, 2);
        int pip = 14, gap = 4, pw = total * pip + (total - 1) * gap, px = cx - pw / 2;
        for (int i = 0; i < total; i++) {
            boolean done = i < total - secs;
            boolean current = i == total - secs;
            int c = done ? alpha(col, 1) : current ? alpha(col, 0.35f + 0.65f * (1 - e)) : 0x40FFFFFF;
            g.fill(px + i * (pip + gap), cy + 94, px + i * (pip + gap) + pip, cy + 97, c);
        }
        g.pose().popPose();
        return true;
    }

    /** "CATASTROPHE" title card when two disasters fuse. */
    public static void renderBanner(GuiGraphics g, Minecraft mc, int w, int h) {
        var b = CinematicFX.BANNER;
        if (b.name == null) return;
        long now = System.currentTimeMillis();
        float t = (now - b.at) / 1000f;
        if (t > 7) return;
        Font font = mc.font;
        RenderSystem.enableBlend();
        float in = easeOut(t * 2.5f), out = Mth.clamp((7 - t) * 1.5f, 0, 1);
        float a = in * out;
        int bar = (int) (h * 0.08f * a);
        g.fill(0, 0, w, bar, 0xFF000000); g.fill(0, h - bar, w, h, 0xFF000000);
        edgeGlow(g, w, h, (now / 140) % 2 == 0 ? b.colorA : b.colorB, Mth.clamp(1.2f - t * 0.4f, 0, 1) * out);
        int cy = h / 3;
        // glitch jitter for the first second
        int jx = t < 1 ? (int) ((Math.random() - 0.5) * 8 * (1 - t)) : 0;
        spaced(g, font, "⚠  CATASTROPHE  ⚠", w / 2 + jx, cy - 20, alpha(0xFF4A3A, a), 4);
        float sc = 2.6f + (1 - in) * 1.5f;
        g.pose().pushPose();
        g.pose().translate(w / 2f + jx, cy, 0);
        g.pose().scale(sc, sc, 1);
        int tw = font.width(b.name);
        g.drawString(font, b.name, -tw / 2 - 1, -4, alpha(b.colorA, a * 0.8f), false);
        g.drawString(font, b.name, -tw / 2 + 1, -4, alpha(b.colorB, a * 0.8f), false);
        g.drawString(font, b.name, -tw / 2, -4, alpha(0xFFFFFF, a), false);
        g.pose().popPose();
        int lw = (int) (Math.min(w - 40, 260) * in);
        g.fill(w / 2 - lw / 2, cy + 16, w / 2, cy + 17, alpha(b.colorA, a));
        g.fill(w / 2, cy + 16, w / 2 + lw / 2, cy + 17, alpha(b.colorB, a));
        String sub = b.a.displayName.toUpperCase() + "  +  " + b.b.displayName.toUpperCase();
        spaced(g, font, sub, w / 2, cy + 22, alpha(0xE0E0E0, a), 2);
    }
}
