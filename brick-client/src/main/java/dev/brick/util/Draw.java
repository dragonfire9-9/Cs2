package dev.brick.util;

import dev.brick.gui.render.Mesh;
import net.minecraft.client.gui.GuiGraphics;

/** Small immediate-mode helpers on top of {@link Mesh}. Every shape is anti-aliased. */
public final class Draw {
	private Draw() {}

	public static int alpha(int c, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF); }

	public static int lerp(int a, int b, float t) { return Mesh.lerp(a, b, t); }

	/** Anti-aliased rounded rectangle. */
	public static void round(GuiGraphics g, float x, float y, float w, float h, float r, int c) {
		if (w <= 0 || h <= 0 || (c >>> 24) == 0) return;
		Mesh.begin(g).roundRect(x, y, w, h, r, c).end(g);
	}

	public static void roundV(GuiGraphics g, float x, float y, float w, float h, float r, int top, int bot) {
		if (w <= 0 || h <= 0) return;
		Mesh.begin(g).roundRectV(x, y, w, h, r, top, bot).end(g);
	}

	public static void stroke(GuiGraphics g, float x, float y, float w, float h, float r, float t, int c) {
		Mesh.begin(g).stroke(x, y, w, h, r, t, c).end(g);
	}

	/** Soft additive glow around an element. Draw this before the element itself. */
	public static void glow(GuiGraphics g, float x, float y, float w, float h, float r, int color, int radius, float strength) {
		if (strength <= 0.01f) return;
		Mesh.additive(g).glow(x, y, w, h, r, radius * 1.6f, alpha(color, 255), Math.min(1f, strength * 0.42f)).end(g);
	}

	public static void gradH(GuiGraphics g, float x, float y, float w, float h, int c1, int c2) {
		Mesh.begin(g).gradH(x, y, w, h, c1, c2).end(g);
	}

	public static boolean in(double mx, double my, float x, float y, float w, float h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/** Small pill toggle. */
	public static void toggle(GuiGraphics g, float x, float y, float t) { pill(g, x, y, 26, 14, t); }

	/** Large toggle used on module cards. */
	public static void toggleL(GuiGraphics g, float x, float y, float t) { pill(g, x, y, 30, 16, t); }

	private static void pill(GuiGraphics g, float x, float y, float w, float h, float t) {
		t = Math.max(0, Math.min(1, t));
		float r = h / 2f;
		if (t > 0.02f) Mesh.additive(g).glow(x, y, w, h, r, 7, Theme.c1(), 0.30f * t).end(g);
		Mesh m = Mesh.begin(g);
		m.roundRectV(x, y, w, h, r, lerp(0xFF1C1C21, Theme.c1(), t), lerp(0xFF141418, Theme.c2(), t));
		m.stroke(x, y, w, h, r, 1, lerp(0x22FFFFFF, 0x40FFFFFF, t));
		float k = h - 4, kx = x + 2 + (w - 4 - k) * ease(t);
		m.circle(kx + k / 2, y + 2 + k / 2 + 0.6f, k / 2 + 0.6f, 0x50000000);
		m.circle(kx + k / 2, y + 2 + k / 2, k / 2, lerp(0xFF8A8A94, 0xFFFFFFFF, t));
		m.end(g);
	}

	public static float ease(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
}
