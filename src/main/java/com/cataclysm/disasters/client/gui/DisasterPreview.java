package com.cataclysm.disasters.client.gui;

import com.cataclysm.disasters.disaster.DisasterType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * Procedurally animated miniature scenes for every disaster, drawn live in the control interface.
 * Intensity scales each scene (funnel width, wave height, number of meteors...).
 */
public final class DisasterPreview {
    private DisasterPreview() {}

    public static void draw(GuiGraphics g, DisasterType type, int intensity, int x, int y, int w, int h, float t) {
        g.enableScissor(x, y, x + w, y + h);
        float k = 0.6f + intensity * 0.2f;
        int ground = y + h - 14;
        switch (type) {
            case TORNADO -> {
                sky(g, x, y, w, h, 0xFF3B4352, 0xFF707A86);
                cloudBand(g, x, y + 4, w, 18, t, 0xFF2A2F38);
                ground(g, x, ground, w, h, 0xFF3F5A2C);
                int cx = x + w / 2 + (int) (Math.sin(t * 0.6) * w * 0.2);
                int top = y + 18, bottom = ground;
                for (int i = 0; i <= 24; i++) {
                    float f = i / 24f;
                    int yy = (int) Mth.lerp(f, top, bottom);
                    float rw = (4 + 18 * k) * (float) Math.pow(1 - f, 1.4) + 2 + k * 2;
                    int off = (int) (Math.sin(t * 7 + i * 0.6) * 2 + Math.sin(f * 3 + t) * 3 * f);
                    int shade = 0xFF000000 | gray(110 + (int) (40 * Math.sin(t * 9 + i)));
                    g.fill(cx + off - (int) rw, yy, cx + off + (int) rw, yy + 2, shade);
                }
                for (int i = 0; i < 10 + intensity * 4; i++) {
                    double a = t * (3 + i % 3) + i * 1.7;
                    float hh = (i * 37 % 100) / 100f;
                    int dx = (int) (Math.cos(a) * (8 + 14 * k) * (1 - hh * 0.5)), dy = (int) (hh * (bottom - top) * 0.8);
                    g.fill(cx + dx, bottom - dy, cx + dx + 2, bottom - dy + 2, 0xFF5A4630);
                }
                g.fill(cx - (int) (24 * k), bottom - 4, cx + (int) (24 * k), bottom, 0x806E5A44);
            }
            case SUPERCELL -> {
                sky(g, x, y, w, h, 0xFF262B3A, 0xFF59627A);
                ground(g, x, ground, w, h, 0xFF2F4426);
                for (int i = 0; i < 6; i++) {
                    int cw = (int) (w * 0.7 - i * 8);
                    g.fill(x + w / 2 - cw / 2 + (int) (Math.sin(t + i) * 3), y + 6 + i * 6, x + w / 2 + cw / 2, y + 14 + i * 6, 0xFF000000 | gray(55 + i * 8));
                }
                rain(g, x, y + 40, w, ground - y - 40, t, 3 + intensity * 2, 0x806E8DB0);
                if ((int) (t * 3) % 5 == 0 || (int) (t * 3.7) % 7 == 0) bolt(g, x + (int) ((t * 53) % (w - 20)) + 10, y + 44, ground, 0xFFFFF4A8);
            }
            case HURRICANE -> {
                g.fill(x, y, x + w, y + h, 0xFF0E2A44);
                int cx = x + w / 2, cy = y + h / 2;
                for (int arm = 0; arm < 4; arm++) {
                    for (int i = 0; i < 70; i++) {
                        double a = -t * 1.3 * k + arm * Math.PI / 2 + i * 0.09;
                        double r = 4 + i * 0.6 * (0.8 + k * 0.2);
                        int px = cx + (int) (Math.cos(a) * r), py = cy + (int) (Math.sin(a) * r * 0.85);
                        int c = 0xFF000000 | gray(160 + (i % 5) * 15);
                        g.fill(px, py, px + 3, py + 2, c);
                    }
                }
                g.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFF0E2A44);
            }
            case FLASH_FLOOD -> {
                sky(g, x, y, w, h, 0xFF3A4452, 0xFF66717F);
                rain(g, x, y, w, h, t, 6 + intensity * 3, 0x907E9DC0);
                house(g, x + w / 3, ground - 26, 28, 26);
                ground(g, x, ground, w, h, 0xFF4A3A28);
                float level = (float) ((Math.sin(t * 0.4) * 0.5 + 0.5) * (6 + intensity * 5));
                int wy = (int) (ground - level);
                for (int xx = x; xx < x + w; xx += 2) {
                    int wave = (int) (Math.sin(xx * 0.15 + t * 5) * 2);
                    g.fill(xx, wy + wave, xx + 2, y + h, 0xC0306A9E);
                }
            }
            case TSUNAMI -> {
                sky(g, x, y, w, h, 0xFF4A6A8A, 0xFF9EB8CC);
                g.fill(x, ground, x + w, y + h, 0xFFC8B47A);
                house(g, x + w - 30, ground - 16, 18, 16);
                float phase = (t * 0.25f) % 1.4f;
                int front = x + w - (int) (phase * w * 1.1f);
                int H = (int) (10 + intensity * 9);
                for (int xx = x; xx < x + w; xx++) {
                    float d = xx - front;
                    int hh = d < 0 ? 0 : (int) (H * Math.exp(-d * 0.03) + 3);
                    if (xx >= front) g.fill(xx, ground - hh, xx + 1, y + h, 0xFF1F5F8B);
                    if (xx >= front && xx < front + 6) g.fill(xx, ground - hh - 2, xx + 1, ground - hh + 1, 0xFFE6F4FF);
                }
            }
            case EARTHQUAKE -> {
                sky(g, x, y, w, h, 0xFF5B6E86, 0xFFA8B4C2);
                int sx = (int) (Math.sin(t * 40) * intensity * 0.8), sy = (int) (Math.cos(t * 33) * intensity * 0.5);
                for (int i = 0; i < 4; i++) {
                    int bx = x + 12 + i * (w / 4), bh = 18 + (i * 13) % 20;
                    int tilt = (int) (Math.sin(t * 20 + i) * intensity * 0.6);
                    g.fill(bx + sx + tilt, ground - bh + sy, bx + 16 + sx + tilt, ground + sy, 0xFF8A8478);
                    for (int wy = ground - bh + 4; wy < ground - 4; wy += 6) g.fill(bx + 3 + sx + tilt, wy + sy, bx + 7 + sx + tilt, wy + 3 + sy, 0xFFE8D58A);
                }
                g.fill(x, ground + sy, x + w, y + h, 0xFF6B4E33);
                int cracks = intensity;
                for (int c = 0; c < cracks; c++) {
                    int cx0 = x + 10 + (c * 47) % (w - 20);
                    for (int i = 0; i < 10; i++) g.fill(cx0 + (int) (Math.sin(i * 1.7 + c) * 3), ground + sy + i, cx0 + 2 + (int) (Math.sin(i * 1.7 + c) * 3), ground + sy + i + 1, 0xFF1E140A);
                }
            }
            case VOLCANO -> {
                sky(g, x, y, w, h, 0xFF2A1E1E, 0xFF6A4434);
                int cx = x + w / 2, peak = y + h / 3;
                for (int yy = peak; yy < y + h; yy++) {
                    int half = (int) ((yy - peak) * 1.3) + 6;
                    g.fill(cx - half, yy, cx + half, yy + 1, 0xFF3C3030);
                }
                g.fill(cx - 6, peak, cx + 6, peak + 3, 0xFFFF6A1A);
                for (int i = 0; i < 12 + intensity * 6; i++) {
                    float life = ((t * 0.8f + i * 0.137f) % 1f);
                    double a = (i * 2.39) % (Math.PI * 0.8) + Math.PI * 0.1;
                    float v = 30 + intensity * 8;
                    int px = cx + (int) (Math.cos(a) * v * life * 1.4), py = peak - (int) (Math.sin(a) * v * life * 1.6 - 40 * life * life);
                    g.fill(px, py, px + 2, py + 2, life < 0.5f ? 0xFFFFD040 : 0xFFE0501A);
                }
                for (int i = 0; i < 8; i++) {
                    float life = (t * 0.2f + i / 8f) % 1f;
                    int r = (int) (4 + life * 20 * k);
                    int py = peak - (int) (life * (h / 2.2f));
                    g.fill(cx - r + (int) (life * 12), py - r / 2, cx + r + (int) (life * 12), py + r / 2, (int) ((1 - life) * 180) << 24 | 0x3A3434);
                }
            }
            case WILDFIRE -> {
                sky(g, x, y, w, h, 0xFF4A2A1A, 0xFFB0602A);
                ground(g, x, ground, w, h, 0xFF2A2016);
                for (int i = 0; i < 9; i++) {
                    int tx = x + 6 + i * (w / 9);
                    g.fill(tx + 4, ground - 18, tx + 6, ground, 0xFF3A2414);
                    g.fill(tx, ground - 30, tx + 10, ground - 16, 0xFF1E3A16);
                    if ((i + (int) (t * 2)) % 3 != 0 || intensity >= 4) {
                        int fh = (int) (10 + 8 * k + Math.sin(t * 13 + i) * 4);
                        g.fill(tx + 1, ground - 16 - fh, tx + 9, ground - 4, 0xD0FF7A1A);
                        g.fill(tx + 3, ground - 12 - fh / 2, tx + 7, ground - 4, 0xE0FFD24A);
                    }
                }
                for (int i = 0; i < 10; i++) {
                    float life = (t * 0.3f + i * 0.1f) % 1f;
                    int r = (int) (5 + life * 14);
                    g.fill(x + (i * 29) % w - r, (int) (ground - 30 - life * 60), x + (i * 29) % w + r, (int) (ground - 30 - life * 60 + r), (int) ((1 - life) * 140) << 24 | 0x2A2420);
                }
            }
            case BLIZZARD -> {
                sky(g, x, y, w, h, 0xFF9AA8B8, 0xFFDDE6EE);
                ground(g, x, ground, w, h, 0xFFF2F6FA);
                int n = 40 + intensity * 25;
                for (int i = 0; i < n; i++) {
                    float px = (i * 53 + t * (60 + intensity * 20)) % (w + 40) - 20, py = (i * 97 + t * 40) % h;
                    g.fill(x + (int) px, y + (int) py, x + (int) px + 2, y + (int) py + 2, 0xE0FFFFFF);
                }
                g.fill(x, y, x + w, y + h, (int) (intensity * 22) << 24 | 0xEEF4FA);
            }
            case SANDSTORM -> {
                sky(g, x, y, w, h, 0xFFB08850, 0xFFD8B47A);
                ground(g, x, ground, w, h, 0xFFD6B06A);
                for (int i = 0; i < 60 + intensity * 20; i++) {
                    float px = (i * 37 + t * (90 + intensity * 30)) % (w + 40) - 20, py = (i * 61) % h;
                    g.fill(x + (int) px, y + (int) py, x + (int) px + 6, y + (int) py + 1, 0xA0E8C890);
                }
                g.fill(x, y, x + w, y + h, (int) (intensity * 26) << 24 | 0xA47840);
            }
            case METEOR_SHOWER -> {
                g.fill(x, y, x + w, y + h, 0xFF070A18);
                for (int i = 0; i < 30; i++) g.fill(x + (i * 71) % w, y + (i * 43) % (h - 20), x + (i * 71) % w + 1, y + (i * 43) % (h - 20) + 1, 0xFFFFFFFF);
                ground(g, x, ground, w, h, 0xFF1E2418);
                for (int i = 0; i < 2 + intensity * 2; i++) {
                    float life = (t * 0.5f + i * 0.31f) % 1f;
                    int sx = x + w - (int) (life * w * 0.9) - (i * 17) % 30, sy = y + (int) (life * (ground - y));
                    for (int tr = 0; tr < 14; tr++) g.fill(sx + tr * 2, sy - tr * 2, sx + tr * 2 + 2, sy - tr * 2 + 2, (255 - tr * 17) << 24 | 0xFFB040);
                    g.fill(sx - 1, sy - 1, sx + 3, sy + 3, 0xFFFFF0C0);
                    if (life > 0.93f) g.fill(sx - 8, ground - 6, sx + 8, ground, 0xC0FF8030);
                }
            }
            case WINDSTORM -> {
                sky(g, x, y, w, h, 0xFF5A6A60, 0xFF9AAA9E);
                ground(g, x, ground, w, h, 0xFF3A5A2A);
                for (int i = 0; i < 3; i++) {
                    int tx = x + 30 + i * 50;
                    float bend = (float) (Math.sin(t * 3 + i) * 0.3 + 0.6) * k;
                    for (int s = 0; s < 20; s++) g.fill(tx + (int) (s * s * bend * 0.06), ground - s, tx + 3 + (int) (s * s * bend * 0.06), ground - s + 1, 0xFF4A3018);
                    g.fill(tx + (int) (400 * bend * 0.06) - 8, ground - 30, tx + (int) (400 * bend * 0.06) + 10, ground - 18, 0xFF2A5A20);
                }
                for (int i = 0; i < 16 + intensity * 4; i++) {
                    float px = (i * 41 + t * 160) % (w + 60) - 30;
                    g.fill(x + (int) px, y + 8 + (i * 23) % (h - 30), x + (int) px + 20, y + 9 + (i * 23) % (h - 30), 0x90E8F0E8);
                }
            }
            case LANDSLIDE -> {
                sky(g, x, y, w, h, 0xFF5E708A, 0xFFA2B0C0);
                for (int xx = x; xx < x + w; xx++) {
                    int top = y + 12 + (int) ((xx - x) * 0.6);
                    g.fill(xx, top, xx + 1, y + h, 0xFF5C4630);
                    g.fill(xx, top, xx + 1, top + 3, 0xFF3E6A2A);
                }
                for (int i = 0; i < 6 + intensity * 3; i++) {
                    float life = (t * 0.35f + i * 0.13f) % 1f;
                    int bx = x + 10 + (int) (life * (w - 20)), by = y + 8 + (int) (life * (w - 20) * 0.6) + (i % 3) * 3;
                    g.fill(bx, by, bx + 5, by + 5, 0xFF8A6A48);
                }
            }
            case DROUGHT -> {
                float shimmer = (float) Math.sin(t * 2);
                sky(g, x, y, w, h, 0xFFE8B060, 0xFFF8E0A0);
                g.fill(x + w - 40, y + 8, x + w - 16, y + 32, 0xFFFFE070);
                g.fill(x, ground, x + w, y + h, 0xFFB08A58);
                for (int i = 0; i < 8; i++) {
                    int cx = x + 8 + i * (w / 8);
                    for (int s = 0; s < 8; s++) g.fill(cx + (int) (Math.sin(s + i) * 3), ground + s, cx + 1 + (int) (Math.sin(s + i) * 3), ground + s + 1, 0xFF5A3A18);
                }
                for (int yy = y + 40; yy < ground; yy += 3) g.fill(x, yy, x + w, yy + 1, (int) (20 + shimmer * 10) << 24 | 0xFFF0D0);
            }
            case HAILSTORM -> {
                sky(g, x, y, w, h, 0xFF4A5468, 0xFF8A96A8);
                ground(g, x, ground, w, h, 0xFF3A5A2A);
                int n = 12 + intensity * 8;
                for (int i = 0; i < n; i++) {
                    float life = (t * 0.9f + i * 0.0731f) % 1f;
                    int px = x + (i * 37) % w, py = y + (int) (life * (ground - y));
                    int s = 1 + intensity / 2;
                    g.fill(px, py, px + s + 1, py + s + 1, 0xFFE8F4FF);
                }
            }
        }
        g.disableScissor();
    }

    private static int gray(int v) { v = Mth.clamp(v, 0, 255); return v << 16 | v << 8 | v; }

    private static void sky(GuiGraphics g, int x, int y, int w, int h, int top, int bottom) { g.fillGradient(x, y, x + w, y + h, top, bottom); }

    private static void ground(GuiGraphics g, int x, int gy, int w, int h, int c) { g.fill(x, gy, x + w, gy + 40, c); }

    private static void cloudBand(GuiGraphics g, int x, int y, int w, int h, float t, int c) {
        for (int i = 0; i < w; i += 4) g.fill(x + i, y, x + i + 4, y + h + (int) (Math.sin(i * 0.2 + t) * 3), c);
    }

    private static void rain(GuiGraphics g, int x, int y, int w, int h, float t, int n, int c) {
        for (int i = 0; i < n * 6; i++) {
            float px = (i * 31 + t * 30) % w, py = (i * 57 + t * 220) % Math.max(1, h);
            g.fill(x + (int) px, y + (int) py, x + (int) px + 1, y + (int) py + 5, c);
        }
    }

    private static void bolt(GuiGraphics g, int x, int y0, int y1, int c) {
        int xx = x;
        for (int y = y0; y < y1; y += 4) {
            xx += (y * 7 % 5) - 2;
            g.fill(xx, y, xx + 2, y + 4, c);
        }
    }

    private static void house(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y + h / 3, x + w, y + h, 0xFFB49A78);
        for (int i = 0; i < h / 3; i++) g.fill(x + i, y + h / 3 - i, x + w - i, y + h / 3 - i + 1, 0xFF8A3A2A);
        g.fill(x + w / 2 - 3, y + h - 8, x + w / 2 + 3, y + h, 0xFF5A3A22);
    }
}
