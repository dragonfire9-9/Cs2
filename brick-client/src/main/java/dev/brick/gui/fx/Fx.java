package dev.brick.gui.fx;

import dev.brick.gui.render.Mesh;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lightweight particle system for the GUI. Particles live either in screen space or in world space
 * (projected through a {@link Projector} every frame, so they stick to the world while the camera moves).
 */
public final class Fx {
	public interface Projector {
		/** world -> {screenX, screenY, depth}; null when behind the camera. */
		@Nullable float[] project(double x, double y, double z);
	}

	public enum Kind { SPARK, EMBER, DUST, FLARE }

	public static final class P {
		Kind kind; boolean world;
		double x, y, z, vx, vy, vz;
		float life, max, size, drag, grav, seed;
		int color;
	}

	private final List<P> ps = new ArrayList<>();
	public int limit = 1400;

	public int size() { return ps.size(); }
	public void clear() { ps.clear(); }

	public P add(Kind k, boolean world, double x, double y, double z, double vx, double vy, double vz, float life, float size, int color) {
		if (ps.size() >= limit) return null;
		P p = new P();
		p.kind = k; p.world = world; p.x = x; p.y = y; p.z = z; p.vx = vx; p.vy = vy; p.vz = vz;
		p.max = life; p.size = size; p.color = color; p.seed = rnd().nextFloat() * 100f;
		switch (k) {
			case SPARK -> { p.drag = 1.8f; p.grav = world ? -5.5f : 260f; }
			case EMBER -> { p.drag = 1.2f; p.grav = world ? 0.35f : -18f; }
			case DUST -> { p.drag = 2.2f; p.grav = world ? 0.12f : -6f; }
			case FLARE -> { p.drag = 0; p.grav = 0; }
		}
		ps.add(p);
		return p;
	}

	public void tick(float dt) {
		for (int i = ps.size() - 1; i >= 0; i--) {
			P p = ps.get(i);
			p.life += dt;
			if (p.life >= p.max) { ps.remove(i); continue; }
			float d = (float) Math.exp(-p.drag * dt);
			p.vx *= d; p.vz *= d; p.vy *= d;
			if (p.world) p.vy += p.grav * dt; else p.vy += p.grav * dt;
			if (p.kind == Kind.EMBER || p.kind == Kind.DUST) {
				float w = (float) Math.sin(p.life * 3.1f + p.seed) * (p.world ? 0.25f : 14f);
				p.vx += w * dt;
			}
			p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt;
		}
	}

	/** Dust is drawn with normal blending, everything else additively. */
	public void render(GuiGraphics g, @Nullable Projector proj, float ox, float oy) {
		if (ps.isEmpty()) return;
		Mesh dust = Mesh.begin(g), light = Mesh.additive(g);
		for (P p : ps) {
			float sx, sy, scale = 1, sx0 = 0, sy0 = 0;
			if (p.world) {
				if (proj == null) continue;
				float[] s = proj.project(p.x, p.y, p.z);
				if (s == null) continue;
				sx = s[0]; sy = s[1]; scale = s[2];
				if (p.kind == Kind.SPARK) {
					float[] s0 = proj.project(p.x - p.vx * 0.035, p.y - p.vy * 0.035, p.z - p.vz * 0.035);
					if (s0 == null) continue;
					sx0 = s0[0]; sy0 = s0[1];
				}
			} else {
				sx = (float) p.x; sy = (float) p.y;
				sx0 = (float) (p.x - p.vx * 0.03); sy0 = (float) (p.y - p.vy * 0.03);
			}
			sx += ox; sy += oy; sx0 += ox; sy0 += oy;
			float t = p.life / p.max, fade = (1 - t) * Math.min(1, p.life * 12);
			float sz = p.size * scale;
			switch (p.kind) {
				case SPARK -> {
					int c = Mesh.alpha(p.color, fade);
					light.line(sx0, sy0, sx, sy, Math.max(light.px * 1.5f, sz * 0.5f), c & 0x00FFFFFF, c);
					light.radial(sx, sy, sz * 2.2f, Mesh.alpha(p.color, fade * 0.45f));
				}
				case EMBER -> {
					float fl = 0.7f + 0.3f * (float) Math.sin(p.life * 22 + p.seed);
					light.radial(sx, sy, sz * 3.2f, Mesh.alpha(p.color, fade * 0.35f * fl));
					light.circle(sx, sy, Math.max(light.px, sz * 0.45f), Mesh.alpha(0xFFFFE2B0, fade * fl));
				}
				case DUST -> {
					float grow = 1 + t * 1.6f;
					dust.radial(sx, sy, sz * grow, Mesh.alpha(p.color, fade * 0.55f));
				}
				case FLARE -> light.radial(sx, sy, sz * (0.6f + 0.6f * t), Mesh.alpha(p.color, fade));
			}
		}
		dust.end(g);
		light.end(g);
	}

	public static ThreadLocalRandom rnd() { return ThreadLocalRandom.current(); }
	public static float r(float a, float b) { return a + rnd().nextFloat() * (b - a); }
}
