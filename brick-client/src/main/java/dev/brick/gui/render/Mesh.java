package dev.brick.gui.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Batched vector geometry for the GUI: any number of coloured quads submitted as ONE gui element.
 * Vertices are floats, so edges land on physical pixels, and every shape gets a 1-physical-pixel
 * alpha feather, which is what makes the rounded corners look smooth instead of stair-stepped.
 *
 * Usage: {@code Mesh m = Mesh.begin(g); m.roundRect(...); m.glow(...); m.end(g);}
 */
public final class Mesh implements GuiElementRenderState {
	/** Same shaders as the vanilla GUI pipeline, but light adds onto what is behind it. Used for glows, sparks, flashes. */
	public static final RenderPipeline ADDITIVE = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("brickclient", "pipeline/gui_additive"))
			.withBlend(BlendFunction.LIGHTNING)
			.withCull(false)
			.build());
	/** Vanilla GUI pipeline but without back-face culling, so projected 3D faces render whatever their winding. */
	public static final RenderPipeline FLAT = RenderPipelines.register(
		RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("brickclient", "pipeline/gui_flat"))
			.withCull(false)
			.build());

	public interface Paint { int at(float x, float y); }

	private static final int SEG = 10; // segments per rounded corner

	private final RenderPipeline pipeline;
	private final Matrix3x2f pose;
	@Nullable private final ScreenRectangle scissor;
	private float[] xy = new float[256];
	private int[] col = new int[128];
	private int n;
	private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
	@Nullable private ScreenRectangle bounds;
	/** Size of one physical pixel in GUI units. */
	public final float px;

	private Mesh(GuiGraphics g, RenderPipeline p) {
		pipeline = p;
		pose = new Matrix3x2f(g.pose());
		scissor = g.scissorStack.peek();
		float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
		float s = (float) Math.sqrt(Math.abs(pose.m00() * pose.m11() - pose.m01() * pose.m10()));
		px = 1f / Math.max(0.25f, scale * Math.max(0.05f, s));
	}

	public static Mesh begin(GuiGraphics g) { return new Mesh(g, FLAT); }
	public static Mesh additive(GuiGraphics g) { return new Mesh(g, ADDITIVE); }

	public boolean isEmpty() { return n == 0; }

	public void end(GuiGraphics g) {
		if (n == 0) return;
		ScreenRectangle r = new ScreenRectangle((int) Math.floor(minX), (int) Math.floor(minY),
			(int) Math.ceil(maxX - Math.floor(minX)) + 1, (int) Math.ceil(maxY - Math.floor(minY)) + 1).transformMaxBounds(pose);
		bounds = scissor != null ? scissor.intersection(r) : r;
		if (bounds == null || bounds.width() <= 0 || bounds.height() <= 0) return;
		g.guiRenderState.submitGuiElement(this);
	}

	// ------------------------------------------------------------------ GuiElementRenderState
	@Override public void buildVertices(VertexConsumer vc) {
		for (int i = 0; i < n; i++) vc.addVertexWith2DPose(pose, xy[i * 2], xy[i * 2 + 1]).setColor(col[i]);
	}
	@Override public RenderPipeline pipeline() { return pipeline; }
	@Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
	@Override public @Nullable ScreenRectangle scissorArea() { return scissor; }
	@Override public @Nullable ScreenRectangle bounds() { return bounds; }
	public Matrix3x2fc poseMatrix() { return pose; }

	// ------------------------------------------------------------------ raw
	private void v(float x, float y, int c) {
		if (n * 2 + 2 > xy.length) { xy = Arrays.copyOf(xy, xy.length * 2); col = Arrays.copyOf(col, col.length * 2); }
		xy[n * 2] = x; xy[n * 2 + 1] = y; col[n] = c; n++;
		if (x < minX) minX = x; if (x > maxX) maxX = x;
		if (y < minY) minY = y; if (y > maxY) maxY = y;
	}

	public Mesh quad(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3) {
		if (((c0 | c1 | c2 | c3) >>> 24) == 0) return this;
		v(x0, y0, c0); v(x1, y1, c1); v(x2, y2, c2); v(x3, y3, c3);
		return this;
	}

	public Mesh tri(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
		return quad(x0, y0, c0, x1, y1, c1, x2, y2, c2, x2, y2, c2);
	}

	public Mesh rect(float x, float y, float w, float h, int c) {
		return quad(x, y, c, x, y + h, c, x + w, y + h, c, x + w, y, c);
	}

	public Mesh gradV(float x, float y, float w, float h, int top, int bot) {
		return quad(x, y, top, x, y + h, bot, x + w, y + h, bot, x + w, y, top);
	}

	public Mesh gradH(float x, float y, float w, float h, int left, int right) {
		return quad(x, y, left, x, y + h, left, x + w, y + h, right, x + w, y, right);
	}

	// ------------------------------------------------------------------ rounded rect paths
	/** Fills out with (x,y) pairs of a rounded rect outline, clockwise from top-left corner. */
	private static float[] path(float x, float y, float w, float h, float r) {
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2f));
		float[] p = new float[4 * (SEG + 1) * 2];
		float[][] cs = {{x + r, y + r, 180}, {x + w - r, y + r, 270}, {x + w - r, y + h - r, 0}, {x + r, y + h - r, 90}};
		int k = 0;
		for (float[] c : cs) {
			for (int i = 0; i <= SEG; i++) {
				double a = Math.toRadians(c[2] + 90.0 * i / SEG);
				p[k++] = c[0] + (float) Math.cos(a) * r;
				p[k++] = c[1] + (float) Math.sin(a) * r;
			}
		}
		return p;
	}

	private static int mul(int c, float a) {
		int al = Math.round((c >>> 24) * Math.max(0, Math.min(1, a)));
		return (al << 24) | (c & 0xFFFFFF);
	}

	/** Band between two concentric rounded-rect outlines (offset dIn and dOut from the base shape). */
	private void band(float x, float y, float w, float h, float r, float dIn, float dOut, Paint pIn, float aIn, Paint pOut, float aOut) {
		float[] a = path(x - dIn, y - dIn, w + 2 * dIn, h + 2 * dIn, r + dIn);
		float[] b = path(x - dOut, y - dOut, w + 2 * dOut, h + 2 * dOut, r + dOut);
		int m = a.length / 2;
		for (int i = 0; i < m; i++) {
			int j = (i + 1) % m;
			float ax0 = a[i * 2], ay0 = a[i * 2 + 1], ax1 = a[j * 2], ay1 = a[j * 2 + 1];
			float bx0 = b[i * 2], by0 = b[i * 2 + 1], bx1 = b[j * 2], by1 = b[j * 2 + 1];
			quad(ax0, ay0, mul(pIn.at(ax0, ay0), aIn), bx0, by0, mul(pOut.at(bx0, by0), aOut),
				bx1, by1, mul(pOut.at(bx1, by1), aOut), ax1, ay1, mul(pIn.at(ax1, ay1), aIn));
		}
	}

	/** Anti-aliased filled rounded rect with an arbitrary paint (gradients, sheens...). */
	public Mesh roundRect(float x, float y, float w, float h, float r, Paint p) {
		if (w <= 0 || h <= 0) return this;
		float f = px * 0.5f;
		float[] a = path(x + f, y + f, w - 2 * f, h - 2 * f, r - f);
		float cx = x + w / 2, cy = y + h / 2;
		int cc = p.at(cx, cy);
		int m = a.length / 2;
		for (int i = 0; i < m; i++) {
			int j = (i + 1) % m;
			tri(cx, cy, cc, a[i * 2], a[i * 2 + 1], p.at(a[i * 2], a[i * 2 + 1]), a[j * 2], a[j * 2 + 1], p.at(a[j * 2], a[j * 2 + 1]));
		}
		band(x, y, w, h, r, -f, f, p, 1, p, 0);
		return this;
	}

	public Mesh roundRect(float x, float y, float w, float h, float r, int c) {
		return roundRect(x, y, w, h, r, (px, py) -> c);
	}

	public Mesh roundRectV(float x, float y, float w, float h, float r, int top, int bot) {
		return roundRect(x, y, w, h, r, (px, py) -> lerp(top, bot, (py - y) / Math.max(1e-3f, h)));
	}

	/** Anti-aliased stroke centred `inset` inside the shape edge (0 = flush with the edge). */
	public Mesh stroke(float x, float y, float w, float h, float r, float thick, Paint p) {
		float f = px * 0.5f;
		float o = 0, i = -thick;
		band(x, y, w, h, r, i + f, o - f, p, 1, p, 1);
		band(x, y, w, h, r, o - f, o + f, p, 1, p, 0);
		band(x, y, w, h, r, i + f, i - f, p, 1, p, 0);
		return this;
	}

	public Mesh stroke(float x, float y, float w, float h, float r, float thick, int c) {
		return stroke(x, y, w, h, r, thick, (px, py) -> c);
	}

	/** Soft outer glow: smooth falloff from the shape edge out to `radius`. Pair with {@link #additive}. */
	public Mesh glow(float x, float y, float w, float h, float r, float radius, Paint p, float strength) {
		int steps = 6;
		for (int s = 0; s < steps; s++) {
			float t0 = s / (float) steps, t1 = (s + 1) / (float) steps;
			band(x, y, w, h, r, radius * t0, radius * t1, p, strength * fall(t0), p, strength * fall(t1));
		}
		return this;
	}

	public Mesh glow(float x, float y, float w, float h, float r, float radius, int c, float strength) {
		return glow(x, y, w, h, r, radius, (px, py) -> c, strength);
	}

	/** Inner glow: brightest at the edge, fading towards the centre. */
	public Mesh innerGlow(float x, float y, float w, float h, float r, float depth, int c, float strength) {
		int steps = 4;
		Paint p = (px, py) -> c;
		for (int s = 0; s < steps; s++) {
			float t0 = s / (float) steps, t1 = (s + 1) / (float) steps;
			band(x, y, w, h, r, -depth * t0, -depth * t1, p, strength * fall(t0), p, strength * fall(t1));
		}
		return this;
	}

	private static float fall(float t) { float u = 1 - t; return u * u * (0.35f + 0.65f * u); }

	// ------------------------------------------------------------------ circles / lines
	public Mesh circle(float cx, float cy, float r, int c) {
		if (r <= 0) return this;
		return roundRect(cx - r, cy - r, 2 * r, 2 * r, r, c);
	}

	/** Radial light: centre colour falling off to transparent at radius. */
	public Mesh radial(float cx, float cy, float r, int c) {
		if (r <= 0 || (c >>> 24) == 0) return this;
		int segs = 28, rings = 4;
		float[] rs = new float[rings + 1];
		for (int k = 0; k <= rings; k++) rs[k] = r * k / rings;
		for (int i = 0; i < segs; i++) {
			double a0 = Math.PI * 2 * i / segs, a1 = Math.PI * 2 * (i + 1) / segs;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			for (int k = 0; k < rings; k++) {
				float ra = rs[k], rb = rs[k + 1];
				int ca = mul(c, fall(k / (float) rings)), cb = mul(c, fall((k + 1) / (float) rings));
				quad(cx + c0 * ra, cy + s0 * ra, ca, cx + c0 * rb, cy + s0 * rb, cb, cx + c1 * rb, cy + s1 * rb, cb, cx + c1 * ra, cy + s1 * ra, ca);
			}
		}
		return this;
	}

	/** Anti-aliased line with round-ish caps. */
	public Mesh line(float x0, float y0, float x1, float y1, float width, int c0, int c1) {
		float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy);
		if (len < 1e-4f) return this;
		float nx = -dy / len, ny = dx / len;
		float hw = Math.max(px * 0.5f, width / 2 - px * 0.5f), f = px;
		quad(x0 + nx * hw, y0 + ny * hw, c0, x1 + nx * hw, y1 + ny * hw, c1, x1 - nx * hw, y1 - ny * hw, c1, x0 - nx * hw, y0 - ny * hw, c0);
		int t0 = c0 & 0xFFFFFF, t1 = c1 & 0xFFFFFF;
		quad(x0 + nx * hw, y0 + ny * hw, c0, x0 + nx * (hw + f), y0 + ny * (hw + f), t0, x1 + nx * (hw + f), y1 + ny * (hw + f), t1, x1 + nx * hw, y1 + ny * hw, c1);
		quad(x0 - nx * hw, y0 - ny * hw, c0, x1 - nx * hw, y1 - ny * hw, c1, x1 - nx * (hw + f), y1 - ny * (hw + f), t1, x0 - nx * (hw + f), y0 - ny * (hw + f), t0);
		return this;
	}

	public Mesh line(float x0, float y0, float x1, float y1, float width, int c) { return line(x0, y0, x1, y1, width, c, c); }

	/** Convex polygon fan with per-vertex colours (used for projected 3D faces). */
	public Mesh poly(float[] pts, int[] cols) {
		int m = pts.length / 2;
		for (int i = 1; i + 1 < m; i++)
			tri(pts[0], pts[1], cols[0], pts[i * 2], pts[i * 2 + 1], cols[i], pts[i * 2 + 2], pts[i * 2 + 3], cols[i + 1]);
		return this;
	}

	// ------------------------------------------------------------------ colour helpers
	public static int lerp(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int r = 0;
		for (int s = 24; s >= 0; s -= 8) {
			int x = (a >>> s) & 255, y = (b >>> s) & 255;
			r |= ((int) (x + (y - x) * t + 0.5f) & 255) << s;
		}
		return r;
	}

	public static int alpha(int c, float a) { return mul(c | 0xFF000000, a); }
	public static int withA(int c, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF); }
}
