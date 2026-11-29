package dev.brick.gui.intro;

import dev.brick.gui.fx.Fx;
import dev.brick.gui.render.Mesh;
import dev.brick.util.Theme;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * First-open cinematic. Bricks spawn on the real floor in front of the player, rumble and shed dust,
 * launch row by row into a wall, fuse, get painted black, get an orange outline traced around them,
 * then fly at the camera and become the click GUI.
 *
 * Everything is drawn in the GUI pass: world positions are projected with the live camera, so the
 * bricks stay glued to the ground. Real Minecraft particles are spawned alongside for the dust.
 */
public final class BrickIntro {
	/** Plays once per game launch. */
	public static boolean played;

	// ------------------------------------------------------------ timeline (seconds)
	static final float SHAKE_START = 0.95f, BUILD_START = 2.15f, PAINT_START = 3.75f, PAINT_END = 4.55f;
	static final float FUSE_END = 4.7f, OUTLINE_START = 4.55f, OUTLINE_END = 5.2f, FLY_START = 5.3f, BIND_T = 6.0f;
	public static final float REVEAL_LEN = 0.75f;
	static final float WALL_W = 2.2f, WALL_DIST = 2.7f;

	private final Minecraft mc = Minecraft.getInstance();
	private final Fx fx = new Fx();
	private float t;
	private boolean ready, bound;
	private float flash, shock = -1, shake;
	private float lastSound, lastClack, nextRumble, nextBrush;
	private int cueMask;

	// wall frame captured at start
	private Vec3 wallC;
	private Vector3f r0, u0, n0, f0, light;
	private Quaternionf wallRot;
	private float ww, wh, bd, radiusPlane;
	private final List<Brick> bricks = new ArrayList<>();

	// live camera
	private Vec3 cam;
	private final Vector3f cf = new Vector3f(), cu = new Vector3f(), cr = new Vector3f();
	private float focal, sw, sh;

	// panel target
	private float pw, ph, pr;

	private static final class Brick {
		float u, v, su, sv; int row;
		Vec3 rest; Quaternionf restRot;
		float appearAt, launchAt, dur, seed, spin;
		Vec3 ctrl; Vector3f axis;
		int color;
		boolean spawned, launched, landed; float landT;
		// per-frame
		Vec3 pos; Quaternionf rot; float scale, depth;
	}

	public float time() { return t; }
	public boolean isBound() { return bound; }
	public boolean finished() { return bound && t > BIND_T + REVEAL_LEN + 0.6f && fx.size() == 0; }
	/** 0..1 reveal of the GUI contents after the panel lands. */
	public float reveal() { return bound ? clamp((t - BIND_T) / REVEAL_LEN) : 0; }
	public float shakeX() { return (float) (Math.sin(t * 71) * shake); }
	public float shakeY() { return (float) (Math.cos(t * 57) * shake); }

	/** Background dim the screen should use (0..1). */
	public float dim() { return 0.28f * smooth(0, 1.2f, t); }

	public void skip() {
		if (bound) { t = Math.max(t, BIND_T + REVEAL_LEN); return; }
		t = BIND_T - 0.0001f;
		for (Brick b : bricks) { b.spawned = b.launched = b.landed = true; }
		cueMask = -1 & ~(1 << 20);
	}

	// ============================================================ setup
	private void setup(float pw, float ph) {
		Camera c = mc.gameRenderer.getMainCamera();
		var pl = mc.player;
		f0 = new Vector3f(c.forwardVector());
		u0 = new Vector3f(c.upVector());
		r0 = new Vector3f(c.leftVector()).negate();
		n0 = new Vector3f(r0).cross(u0).normalize(); // faces the camera
		light = new Vector3f(u0).mul(0.95f).add(new Vector3f(r0).mul(-0.45f)).add(new Vector3f(n0).mul(0.6f)).normalize();
		Vec3 eye = c.position();
		wallC = eye.add(f0.x * WALL_DIST, f0.y * WALL_DIST, f0.z * WALL_DIST);
		wallRot = new Matrix3f().setColumn(0, r0).setColumn(1, u0).setColumn(2, n0).getNormalizedRotation(new Quaternionf());

		ww = WALL_W; wh = WALL_W * ph / pw;
		radiusPlane = 16 * ww / pw;
		int rows = 8;
		float bh = wh / rows;
		int cols = Math.max(4, Math.round(ww / (bh * 2.15f)));
		float bl = ww / cols;
		bd = bh * 0.8f;

		// floor area in front of the player
		Vector3f fh = new Vector3f(f0.x, 0, f0.z);
		if (fh.lengthSquared() < 1e-4) fh.set(-(float) Math.sin(Math.toRadians(pl.getYRot())), 0, (float) Math.cos(Math.toRadians(pl.getYRot())));
		fh.normalize();
		Vector3f sideH = new Vector3f(fh.z, 0, -fh.x);
		Vec3 feet = pl.position();

		// pick the pile distance from the camera pitch so the bricks are always in frame
		double fovY = Math.toRadians(mc.options.fov().get());
		double pitchDown = Math.toRadians(Math.max(-60, Math.min(80, pl.getXRot())));
		double eyeH = Math.max(0.6, eye.y - ground(eye.x + fh.x * 3, eye.z + fh.z * 3, feet.y + 0.6));
		double viewDown = pitchDown + fovY / 2 - Math.toRadians(9); // lowest visible angle, with a margin
		double near = viewDown > Math.toRadians(4) ? eyeH / Math.tan(viewDown) : 7;
		near = Math.max(1.5, Math.min(7, near));
		double far = near + 2.2 + near * 0.25;
		double spread = 1.25 + near * 0.12;

		List<double[]> placed = new ArrayList<>();
		int idx = 0;
		for (int r = 0; r < rows; r++) {
			boolean off = (r & 1) == 1;
			float x = -ww / 2;
			List<float[]> segs = new ArrayList<>();
			if (off) { segs.add(new float[]{x, bl / 2}); x += bl / 2; }
			while (x + bl <= ww / 2 + 1e-4f) { segs.add(new float[]{x, bl}); x += bl; }
			if (ww / 2 - x > 1e-3f) segs.add(new float[]{x, ww / 2 - x});
			for (float[] s : segs) {
				Brick b = new Brick();
				b.row = r;
				b.su = s[1]; b.sv = bh;
				b.u = s[0] + s[1] / 2; b.v = -wh / 2 + bh * (r + 0.5f);
				b.seed = Fx.r(0, 1000);
				b.color = Mesh.lerp(0xFF8A3B28, 0xFFB65B3D, Fx.r(0, 1));
				if (Fx.rnd().nextFloat() < 0.12f) b.color = Mesh.lerp(b.color, 0xFF5E2A1F, 0.5f);

				// pick a free spot on the floor
				double lx = 0, lz = 0, wx = 0, wz = 0, gy = 0; int layer = 0;
				for (int tries = 0; tries < 40; tries++) {
					lx = Fx.r((float) -spread, (float) spread); lz = Fx.r((float) near, (float) far);
					wx = feet.x + fh.x * lz + sideH.x * lx; wz = feet.z + fh.z * lz + sideH.z * lx;
					gy = ground(wx, wz, feet.y + 0.6);
					boolean ok = visible(eye, new Vec3(wx, gy + 0.08, wz));
					if (ok) for (double[] p : placed) if (Math.hypot(p[0] - lx, p[1] - lz) < 0.3) { ok = false; break; }
					if (ok) break;
					if (tries == 39) layer = 1;
				}
				placed.add(new double[]{lx, lz});
				b.rest = new Vec3(wx, gy + bd / 2 + layer * bd + 0.002, wz);
				float yaw = Fx.r(0, (float) Math.PI * 2);
				Vector3f a = new Vector3f((float) Math.cos(yaw), 0, (float) Math.sin(yaw));
				Vector3f bb = new Vector3f((float) Math.sin(yaw), 0, -(float) Math.cos(yaw));
				b.restRot = new Matrix3f().setColumn(0, a).setColumn(1, bb).setColumn(2, new Vector3f(0, 1, 0)).getNormalizedRotation(new Quaternionf());

				float distN = (float) Math.min(1, Math.hypot(lx, lz - (near + far) / 2) / 2.4);
				b.appearAt = 0.12f + distN * 0.55f + Fx.r(0, 0.14f);
				float colFrac = (b.u / ww + 0.5f);
				b.launchAt = BUILD_START + r * 0.135f + Math.abs(colFrac - 0.5f) * 0.12f + Fx.r(0, 0.05f);
				b.dur = Fx.r(0.6f, 0.74f);
				b.axis = new Vector3f(Fx.r(-1, 1), Fx.r(-1, 1), Fx.r(-1, 1)).normalize();
				b.spin = Fx.r(2.5f, 5.5f) * (Fx.rnd().nextBoolean() ? 1 : -1);
				Vec3 slot = slotWorld(b);
				Vec3 mid = b.rest.add(slot).scale(0.5);
				b.ctrl = mid.add(0, 0.7 + Fx.r(0, 0.7f), 0).add(n0.x * 0.5, n0.y * 0.5, n0.z * 0.5);
				bricks.add(b);
				idx++;
			}
		}
		ready = true;
	}

	private double ground(double x, double z, double startY) {
		var lvl = mc.level;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		// stop at solid ground or a water/lava surface; never more than ~3 blocks under the player's feet
		for (int y = (int) Math.floor(startY); y >= startY - 4; y--) {
			p.set(bx, y, bz);
			BlockState s = lvl.getBlockState(p);
			if (!s.getFluidState().isEmpty()) return y + s.getFluidState().getHeight(lvl, p);
			VoxelShape sh = s.getCollisionShape(lvl, p);
			if (!sh.isEmpty()) return y + sh.max(Direction.Axis.Y);
		}
		return Math.floor(startY) - 0.6;
	}

	/** True when nothing solid sits between the camera and the point, so bricks are never drawn over walls. */
	private boolean visible(Vec3 eye, Vec3 target) {
		try {
			var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, target,
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
			return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceToSqr(target) < 0.35 * 0.35;
		} catch (Exception e) { return true; }
	}

	private Vec3 slotWorld(Brick b) {
		return wallC.add(r0.x * b.u + u0.x * b.v, r0.y * b.u + u0.y * b.v, r0.z * b.u + u0.z * b.v);
	}

	// ============================================================ frame
	/** Advances the cinematic and draws the world-space part. Returns true while the GUI must stay hidden. */
	public void update(float dt, float screenW, float screenH, float pw, float ph, float pr) {
		this.pw = pw; this.ph = ph; this.pr = pr;
		sw = screenW; sh = screenH;
		if (!ready) { setup(pw, ph); played = true; }
		t += dt;
		Camera c = mc.gameRenderer.getMainCamera();
		cam = c.position();
		cf.set(c.forwardVector()); cu.set(c.upVector()); cr.set(c.leftVector()).negate();
		double fov = Math.toRadians(mc.options.fov().get());
		focal = (float) ((sh / 2) / Math.tan(fov / 2));
		shake *= (float) Math.exp(-dt * 9);
		flash *= (float) Math.exp(-dt * 6);
		if (shock >= 0) { shock += dt; if (shock > 0.9f) shock = -1; }
		fx.tick(dt);
		simulate(dt);
	}

	private @Nullable float[] project(double x, double y, double z) {
		double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
		double zc = dx * cf.x + dy * cf.y + dz * cf.z;
		if (zc < 0.04) return null;
		double xr = dx * cr.x + dy * cr.y + dz * cr.z, yu = dx * cu.x + dy * cu.y + dz * cu.z;
		return new float[]{(float) (sw / 2 + xr / zc * focal), (float) (sh / 2 - yu / zc * focal), (float) (focal / zc)};
	}

	// ------------------------------------------------------------ simulation + cues
	private void simulate(float dt) {
		float paintK = paintFront();
		for (Brick b : bricks) {
			if (!b.spawned && t >= b.appearAt) { b.spawned = true; onSpawn(b); }
			if (!b.launched && t >= b.launchAt) { b.launched = true; onLaunch(b); }
			float s = clamp((t - b.launchAt) / b.dur);
			if (!b.landed && b.launched && s >= 1) { b.landed = true; b.landT = t; onLand(b); }

			Vec3 slot = slotWorld(b);
			if (!b.launched) {
				float a = clamp((t - b.appearAt) / 0.42f);
				b.scale = backOut(a);
				double rise = (1 - easeOut(a)) * bd * 1.6;
				float amp = 0.02f * smooth(SHAKE_START, BUILD_START - 0.2f, t) + 0.006f * smooth(BUILD_START - 0.25f, BUILD_START, t);
				double jx = Math.sin(t * 43 + b.seed) * amp, jz = Math.cos(t * 37 + b.seed * 1.7) * amp;
				double jy = Math.abs(Math.sin(t * 29 + b.seed * 0.3)) * amp * 0.8;
				b.pos = b.rest.add(jx, jy - rise, jz);
				b.rot = new Quaternionf(b.restRot)
					.rotateX((float) Math.sin(t * 31 + b.seed) * amp * 3.2f)
					.rotateY((float) Math.cos(t * 27 + b.seed) * amp * 2.4f);
			} else {
				float e = inOutCubic(s);
				double it = 1 - e;
				b.pos = b.rest.scale(it * it).add(b.ctrl.scale(2 * it * e)).add(slot.scale(e * e));
				b.rot = new Quaternionf(b.restRot).slerp(wallRot, easeOut(s));
				b.rot.premul(new Quaternionf().fromAxisAngleRad(b.axis, (float) Math.sin(Math.PI * s) * b.spin));
				b.scale = 1;
				if (b.landed) {
					float k = t - b.landT;
					double push = Math.exp(-k * 16) * Math.sin(k * 40) * 0.025;
					b.pos = slot.add(n0.x * push, n0.y * push, n0.z * push);
					b.rot = new Quaternionf(wallRot);
					b.scale = 1 + 0.07f * (float) Math.exp(-k * 18);
				}
			}
			double dx = b.pos.x - cam.x, dy = b.pos.y - cam.y, dz = b.pos.z - cam.z;
			b.depth = (float) (dx * cf.x + dy * cf.y + dz * cf.z);
		}

		// rumble + dust while shaking
		if (t > SHAKE_START && t < BUILD_START + 0.4f) {
			float k = smooth(SHAKE_START, BUILD_START - 0.3f, t);
			int n = (int) (dt * 140 * k) + (Fx.rnd().nextFloat() < dt * 140 * k % 1 ? 1 : 0);
			for (int i = 0; i < n; i++) {
				Brick b = bricks.get(Fx.rnd().nextInt(bricks.size()));
				if (b.launched || !b.spawned) continue;
				double ox = Fx.r(-0.2f, 0.2f), oz = Fx.r(-0.2f, 0.2f);
				fx.add(Fx.Kind.DUST, true, b.rest.x + ox, b.rest.y + bd * 0.4, b.rest.z + oz,
					Fx.r(-0.15f, 0.15f), Fx.r(0.25f, 0.7f), Fx.r(-0.15f, 0.15f), Fx.r(1.2f, 2.2f), Fx.r(0.05f, 0.11f),
					Mesh.lerp(0xFF9C8573, 0xFFC9B8A6, Fx.r(0, 1)));
				if (Fx.rnd().nextFloat() < 0.25f) particle(ParticleTypes.WHITE_ASH, b.rest.x + ox, b.rest.y + 0.1, b.rest.z + oz, 0, 0.02, 0);
				if (Fx.rnd().nextFloat() < 0.12f) particle(brickBits(), b.rest.x + ox, b.rest.y + 0.05, b.rest.z + oz, 0, 0.1, 0);
			}
			if (t >= nextRumble && t < BUILD_START) {
				nextRumble = t + Fx.r(0.07f, 0.12f);
				sound(Fx.rnd().nextBoolean() ? SoundEvents.MUD_BRICKS_HIT : SoundEvents.TUFF_BRICKS_STEP, Fx.r(0.5f, 0.75f), 0.30f * k);
				shake = Math.max(shake, 0.9f * k);
			}
		}
		cue(1, SHAKE_START, () -> sound(SoundEvents.DECORATED_POT_HIT, 0.55f, 0.6f));
		cue(2, BUILD_START - 0.45f, () -> sound(SoundEvents.BREEZE_CHARGE, 0.85f, 0.55f));
		cue(3, BUILD_START, () -> sound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.15f, 0.45f));

		// paint: hot edge sparks + sizzle
		if (t > PAINT_START && t < PAINT_END + 0.1f) {
			if (t >= nextBrush) { nextBrush = t + 0.13f; sound(SoundEvents.BRUSH_GENERIC, Fx.r(1.2f, 1.6f), 0.5f); }
			float[][] seg = paintLine(paintK);
			if (seg != null) {
				int n = (int) (dt * 160) + 1;
				for (int i = 0; i < n; i++) {
					float f = Fx.r(0, 1);
					float u = seg[0][0] + (seg[1][0] - seg[0][0]) * f, v = seg[0][1] + (seg[1][1] - seg[0][1]) * f;
					Vec3 w = plane(u, v, 0.01f);
					Vector3f d = new Vector3f(n0).mul(Fx.r(0.4f, 1.4f)).add(Fx.r(-0.8f, 0.8f), Fx.r(0f, 1.2f), Fx.r(-0.8f, 0.8f));
					fx.add(Fx.Kind.SPARK, true, w.x, w.y, w.z, d.x, d.y, d.z, Fx.r(0.25f, 0.6f), Fx.r(0.006f, 0.012f), Fx.rnd().nextBoolean() ? Theme.c1() : 0xFFFFC27A);
				}
			}
		}
		cue(4, PAINT_START, () -> sound(SoundEvents.FIRE_EXTINGUISH, 1.35f, 0.35f));
		cue(5, PAINT_END, () -> sound(SoundEvents.FIRE_EXTINGUISH, 0.9f, 0.25f));
		cue(6, OUTLINE_START, () -> sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1f));
		cue(7, OUTLINE_END - 0.05f, () -> { sound(SoundEvents.BEACON_POWER_SELECT, 1.35f, 0.45f); sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2f, 0.7f); });
		cue(8, FLY_START, () -> { sound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.75f, 0.5f); sound(SoundEvents.ENDER_EYE_LAUNCH, 0.8f, 0.6f); });
		if (!bound && t >= BIND_T) bind();

		// outline tracer sparks
		if (t > OUTLINE_START && t < OUTLINE_END) {
			float p = easeInOut(clamp((t - OUTLINE_START) / (OUTLINE_END - OUTLINE_START)));
			for (float[] h : outlineHeads(p)) {
				Vec3 w = plane(h[0], h[1], 0.01f);
				for (int i = 0; i < 3; i++) {
					Vector3f d = new Vector3f(n0).mul(Fx.r(0.2f, 0.9f)).add(Fx.r(-0.7f, 0.7f), Fx.r(-0.2f, 1.1f), Fx.r(-0.7f, 0.7f));
					fx.add(Fx.Kind.SPARK, true, w.x, w.y, w.z, d.x, d.y, d.z, Fx.r(0.2f, 0.5f), 0.009f, 0xFFFFB061);
				}
			}
		}
	}

	private void cue(int bit, float at, Runnable r) {
		if (t >= at && (cueMask & (1 << bit)) == 0) { cueMask |= 1 << bit; if (t < at + 0.5f) r.run(); }
	}

	private void onSpawn(Brick b) {
		for (int i = 0; i < 5; i++)
			particle(brickBits(), b.rest.x + Fx.r(-0.15f, 0.15f), b.rest.y, b.rest.z + Fx.r(-0.15f, 0.15f), 0, Fx.r(0.05f, 0.2f), 0);
		particle(ParticleTypes.DUST_PLUME, b.rest.x, b.rest.y, b.rest.z, 0, 0.02, 0);
		for (int i = 0; i < 3; i++)
			fx.add(Fx.Kind.DUST, true, b.rest.x + Fx.r(-0.2f, 0.2f), b.rest.y, b.rest.z + Fx.r(-0.2f, 0.2f),
				Fx.r(-0.4f, 0.4f), Fx.r(0.2f, 0.6f), Fx.r(-0.4f, 0.4f), Fx.r(0.9f, 1.6f), Fx.r(0.08f, 0.14f), 0xFFB09A86);
		if (t - lastSound > 0.05f) {
			lastSound = t;
			sound(Fx.rnd().nextBoolean() ? SoundEvents.MUD_BRICKS_PLACE : SoundEvents.TUFF_BRICKS_PLACE, Fx.r(0.75f, 1.1f), 0.42f);
		}
	}

	private void onLaunch(Brick b) {
		for (int i = 0; i < 4; i++)
			particle(brickBits(), b.rest.x, b.rest.y, b.rest.z, Fx.r(-0.1f, 0.1f), Fx.r(0.1f, 0.3f), Fx.r(-0.1f, 0.1f));
		particle(new DustParticleOptions(0xA89380, 1.6f), b.rest.x, b.rest.y, b.rest.z, 0, 0.05, 0);
		for (int i = 0; i < 4; i++)
			fx.add(Fx.Kind.DUST, true, b.rest.x, b.rest.y, b.rest.z, Fx.r(-0.9f, 0.9f), Fx.r(0.1f, 0.5f), Fx.r(-0.9f, 0.9f), Fx.r(0.7f, 1.3f), Fx.r(0.07f, 0.12f), 0xFFAE9884);
	}

	private void onLand(Brick b) {
		Vec3 w = slotWorld(b).add(n0.x * bd * 0.5, n0.y * bd * 0.5, n0.z * bd * 0.5);
		for (int i = 0; i < 7; i++) {
			Vector3f d = new Vector3f(r0).mul(Fx.r(-1.6f, 1.6f)).add(new Vector3f(u0).mul(Fx.r(-0.6f, 1.4f))).add(new Vector3f(n0).mul(Fx.r(0.3f, 1.2f)));
			fx.add(Fx.Kind.SPARK, true, w.x, w.y, w.z, d.x, d.y, d.z, Fx.r(0.2f, 0.45f), 0.008f, Fx.rnd().nextBoolean() ? Theme.c1() : 0xFFFFD3A0);
		}
		fx.add(Fx.Kind.FLARE, true, w.x, w.y, w.z, 0, 0, 0, 0.22f, 0.22f, Mesh.withA(Theme.c1(), 0x70));
		fx.add(Fx.Kind.DUST, true, w.x, w.y - b.sv / 2, w.z, Fx.r(-0.3f, 0.3f), -0.1, Fx.r(-0.3f, 0.3f), 0.8f, 0.06f, 0xFFB7A28F);
		shake = Math.max(shake, 1.4f);
		if (t - lastClack > 0.045f) {
			lastClack = t;
			sound(Fx.rnd().nextBoolean() ? SoundEvents.MUD_BRICKS_PLACE : SoundEvents.DECORATED_POT_INSERT, Fx.r(1.05f, 1.5f), 0.5f);
		}
	}

	private void bind() {
		bound = true;
		flash = 1;
		shock = 0;
		shake = 3.2f;
		sound(SoundEvents.BEACON_ACTIVATE, 1.3f, 0.55f);
		sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.9f, 0.9f);
		sound(SoundEvents.UI_TOAST_IN, 1.0f, 0.8f);
		float x0 = (sw - pw) / 2, y0 = (sh - ph) / 2;
		for (int i = 0; i < 110; i++) {
			float[] e = perimeterPoint(x0, y0, pw, ph, Fx.r(0, 1));
			float ang = Fx.r(0, (float) Math.PI * 2);
			float sp = Fx.r(30, 160);
			fx.add(Fx.rnd().nextFloat() < 0.55f ? Fx.Kind.EMBER : Fx.Kind.SPARK, false, e[0], e[1], 0,
				e[2] * sp + Math.cos(ang) * 20, e[3] * sp + Math.sin(ang) * 20 - 30, 0, Fx.r(0.5f, 1.3f), Fx.r(1.2f, 2.6f),
				Fx.rnd().nextBoolean() ? Theme.c1() : 0xFFFFB46B);
		}
	}

	/** Point on a rect perimeter with outward normal, f in 0..1. */
	private static float[] perimeterPoint(float x, float y, float w, float h, float f) {
		float per = 2 * (w + h), d = f * per;
		if (d < w) return new float[]{x + d, y, 0, -1};
		d -= w;
		if (d < h) return new float[]{x + w, y + d, 1, 0};
		d -= h;
		if (d < w) return new float[]{x + w - d, y + h, 0, 1};
		d -= w;
		return new float[]{x, y + h - d, -1, 0};
	}

	// ============================================================ drawing
	/** Draws the bricks / projected panel. Call before the GUI (which only shows once bound). */
	public void renderWorld(GuiGraphics g) {
		if (!ready) return;
		g.pose().pushMatrix();
		g.pose().translate(shakeX(), shakeY());
		float panelA = smooth(PAINT_END - 0.05f, FUSE_END, t);
		if (!bound) {
			if (panelA < 1) drawBricks(g);
			if (panelA > 0) drawPanel(g, panelA);
			fx.render(g, this::project, 0, 0);
		}
		g.pose().popMatrix();
	}

	/** Flash, shockwave and screen-space embers, drawn over the GUI. */
	public void renderOverlay(GuiGraphics g) {
		if (!bound) return;
		float x0 = (sw - pw) / 2, y0 = (sh - ph) / 2;
		Mesh m = Mesh.additive(g);
		if (shock >= 0) {
			float e = easeOut(clamp(shock / 0.8f));
			float grow = 4 + e * 90;
			m.stroke(x0 - grow, y0 - grow, pw + grow * 2, ph + grow * 2, pr + grow, 2.2f * (1 - e) + 0.5f, Mesh.alpha(Theme.c1(), (1 - e) * 0.9f));
			m.glow(x0 - grow, y0 - grow, pw + grow * 2, ph + grow * 2, pr + grow, 18, Theme.c1(), (1 - e) * 0.35f);
		}
		if (flash > 0.01f) {
			m.rect(0, 0, sw, sh, Mesh.alpha(Theme.c1(), flash * 0.22f));
			m.glow(x0, y0, pw, ph, pr, 60, 0xFFFFE0B8, flash * 0.6f);
		}
		m.end(g);
		g.pose().pushMatrix();
		g.pose().translate(shakeX(), shakeY());
		fx.render(g, this::project, 0, 0);
		g.pose().popMatrix();
	}

	// ------------------------------------------------------------ bricks
	private static final int[][] FACES = {
		{0, 1, 3, 2}, {4, 6, 7, 5}, // -x, +x
		{0, 4, 5, 1}, {2, 3, 7, 6}, // -y, +y
		{0, 2, 6, 4}, {1, 5, 7, 3}  // -z, +z (+z = front, faces camera on the wall)
	};
	private static final float[][] NORMALS = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

	private void drawBricks(GuiGraphics g) {
		List<Brick> order = new ArrayList<>();
		for (Brick b : bricks) if (b.spawned && b.scale > 0.01f && b.depth > 0.05f) order.add(b);
		order.sort(Comparator.comparingDouble((Brick b) -> -b.depth));
		float gap = 0.014f * (1 - smooth(PAINT_START, FUSE_END - 0.15f, t));
		float paintK = paintFront();
		Mesh m = Mesh.begin(g);
		Mesh glow = Mesh.additive(g);
		float[] sx = new float[8], sy = new float[8];
		Vector3f[] wc = new Vector3f[8];
		for (Brick b : order) {
			float hx = Math.max(0.001f, b.su / 2 - gap) * b.scale, hy = Math.max(0.001f, b.sv / 2 - gap) * b.scale, hz = bd / 2 * b.scale;
			boolean ok = true;
			for (int i = 0; i < 8; i++) {
				Vector3f l = new Vector3f((i & 4) != 0 ? hx : -hx, (i & 2) != 0 ? hy : -hy, (i & 1) != 0 ? hz : -hz);
				b.rot.transform(l);
				wc[i] = l;
				float[] p = project(b.pos.x + l.x, b.pos.y + l.y, b.pos.z + l.z);
				if (p == null) { ok = false; break; }
				sx[i] = p[0]; sy[i] = p[1];
			}
			if (!ok) continue;
			for (int f = 0; f < 6; f++) {
				Vector3f nrm = b.rot.transform(new Vector3f(NORMALS[f][0], NORMALS[f][1], NORMALS[f][2]));
				int[] q = FACES[f];
				float fcx = 0, fcy = 0, fcz = 0;
				for (int k : q) { fcx += wc[k].x; fcy += wc[k].y; fcz += wc[k].z; }
				double vx = cam.x - (b.pos.x + fcx / 4), vy = cam.y - (b.pos.y + fcy / 4), vz = cam.z - (b.pos.z + fcz / 4);
				if (nrm.x * vx + nrm.y * vy + nrm.z * vz <= 0) continue;
				float diff = Math.max(0, nrm.dot(light));
				float[] pts = new float[8]; int[] cols = new int[4];
				for (int k = 0; k < 4; k++) {
					int vi = q[k];
					pts[k * 2] = sx[vi]; pts[k * 2 + 1] = sy[vi];
					float ao = 0.88f + 0.12f * (wc[vi].y > 0 ? 1 : 0);
					float shade = (0.34f + 0.8f * diff) * ao + (f == 3 ? 0.08f : 0);
					int brick = scale(b.color, shade);
					// paint coverage, evaluated at the vertex position on the wall
					float pu = b.u + dot(wc[vi], r0), pv = b.v + dot(wc[vi], u0);
					float paint = b.landed ? paintAt(pu, pv, paintK) : 0;
					int black = Mesh.lerp(0xFF050506, 0xFF2E2E34, diff * diff);
					int c = Mesh.lerp(brick, black, paint);
					cols[k] = c;
				}
				m.poly(pts, cols);
				if (b.landed && f == 5) {
					float pu = b.u, pv = b.v;
					float wet = (float) Math.exp(-Math.max(0, paintK - q(pu, pv)) * 22) * paintAt(pu, pv, paintK);
					if (wet > 0.02f) {
						int[] gc = new int[4];
						java.util.Arrays.fill(gc, Mesh.alpha(Theme.c1(), wet * 0.55f));
						glow.poly(pts, gc);
					}
				}
			}
			// crisp highlight on the top-front edge
			if (b.landed || b.launched) {
				int e0 = 3, e1 = 7; // (+y,+z) edge: corners 3 (-x,+y,+z) and 7 (+x,+y,+z)
				float paint = b.landed ? paintAt(b.u, b.v + b.sv / 2, paintK) : 0;
				m.line(sx[e0], sy[e0], sx[e1], sy[e1], m.px * 1.5f, Mesh.lerp(0x55FFD9C2, 0x30FFFFFF, paint));
			}
		}
		m.end(g);
		glow.end(g);

		// hot paint edge across the wall
		float[][] seg = paintLine(paintK);
		if (seg != null && t > PAINT_START && t < PAINT_END + 0.05f) {
			Mesh hot = Mesh.additive(g);
			int steps = 18;
			float[] prev = null;
			for (int i = 0; i <= steps; i++) {
				float f = i / (float) steps;
				float u = seg[0][0] + (seg[1][0] - seg[0][0]) * f, v = seg[0][1] + (seg[1][1] - seg[0][1]) * f;
				Vec3 w = plane(u, v, bd / 2 + 0.005f);
				float[] p = project(w.x, w.y, w.z);
				if (p != null && prev != null) {
					hot.line(prev[0], prev[1], p[0], p[1], 10, Mesh.alpha(Theme.c1(), 0.22f));
					hot.line(prev[0], prev[1], p[0], p[1], 3.2f, Mesh.alpha(Theme.c1(), 0.8f));
					hot.line(prev[0], prev[1], p[0], p[1], 1.2f, 0xFFFFE6C8);
				}
				prev = p;
			}
			hot.end(g);
		}
	}

	private static float dot(Vector3f a, Vector3f b) { return a.dot(b); }

	private static int scale(int c, float s) {
		int r = Math.min(255, (int) (((c >> 16) & 255) * s)), gg = Math.min(255, (int) (((c >> 8) & 255) * s)), b = Math.min(255, (int) ((c & 255) * s));
		return (c & 0xFF000000) | (r << 16) | (gg << 8) | b;
	}

	// ------------------------------------------------------------ paint wipe
	/** Diagonal coordinate across the wall: 0 at the top-left corner, 1 at the bottom-right. */
	private float q(float u, float v) { return (u / ww + 0.5f) * 0.62f + (0.5f - v / wh) * 0.38f; }

	private float paintFront() { return -0.08f + 1.2f * easeInOut(clamp((t - PAINT_START) / (PAINT_END - PAINT_START))); }

	private float paintAt(float u, float v, float k) { return clamp((k - q(u, v)) / 0.07f); }

	/** The wipe front as a segment in wall coordinates. */
	private @Nullable float[][] paintLine(float k) {
		// q = a*u + b*v + c  ->  v = (k - c - a*u) / b
		float a = 0.62f / ww, b = -0.38f / wh, c = 0.31f + 0.19f;
		List<float[]> pts = new ArrayList<>();
		for (int i = 0; i <= 40; i++) {
			float u = -ww / 2 + ww * i / 40f;
			float v = (k - c - a * u) / b;
			if (v >= -wh / 2 && v <= wh / 2) pts.add(new float[]{u, v});
		}
		if (pts.size() < 2) return null;
		return new float[][]{pts.get(0), pts.get(pts.size() - 1)};
	}

	// ------------------------------------------------------------ projected panel
	/** Current wall frame (moves during the fly-in). */
	private Vec3 frameC; private final Vector3f fr = new Vector3f(), fu = new Vector3f(), fn = new Vector3f();

	private void updateFrame() {
		float s = clamp((t - FLY_START) / (BIND_T - FLY_START));
		if (s <= 0) { frameC = wallC; fr.set(r0); fu.set(u0); fn.set(n0); return; }
		float dStar = ww * focal / pw;
		float e;
		if (s < 0.22f) e = -0.06f * (float) Math.sin(Math.PI * s / 0.22f);
		else e = inOutCubic((s - 0.22f) / 0.78f);
		Vec3 target = cam.add(cf.x * dStar, cf.y * dStar, cf.z * dStar);
		frameC = new Vec3(wallC.x + (target.x - wallC.x) * e, wallC.y + (target.y - wallC.y) * e, wallC.z + (target.z - wallC.z) * e);
		Quaternionf q0 = new Matrix3f().setColumn(0, r0).setColumn(1, u0).setColumn(2, n0).getNormalizedRotation(new Quaternionf());
		Vector3f nCam = new Vector3f(cr).cross(cu).normalize();
		Quaternionf q1 = new Matrix3f().setColumn(0, cr).setColumn(1, cu).setColumn(2, nCam).getNormalizedRotation(new Quaternionf());
		Quaternionf q = q0.slerp(q1, clamp(e));
		float wob = (float) Math.sin(Math.PI * s);
		q.rotateY(wob * 0.32f).rotateX(-wob * 0.14f).rotateZ(wob * 0.05f);
		fr.set(1, 0, 0); q.transform(fr);
		fu.set(0, 1, 0); q.transform(fu);
		fn.set(0, 0, 1); q.transform(fn);
	}

	private Vec3 plane(float u, float v, float n) {
		if (frameC == null) updateFrame();
		return frameC.add(fr.x * u + fu.x * v + fn.x * n, fr.y * u + fu.y * v + fn.y * n, fr.z * u + fu.z * v + fn.z * n);
	}

	/** Rounded-rect outline in wall units, starting at top-centre and going clockwise. */
	private float[] planePath(float d) {
		float hw = ww / 2 + d, hh = wh / 2 + d, r = Math.max(0.0005f, radiusPlane + d);
		int seg = 8;
		List<Float> out = new ArrayList<>();
		out.add(0f); out.add(hh);
		float[][] cs = {{hw - r, hh - r, 90}, {hw - r, -hh + r, 0}, {-hw + r, -hh + r, -90}, {-hw + r, hh - r, -180}};
		for (float[] c : cs)
			for (int i = 0; i <= seg; i++) {
				double a = Math.toRadians(c[2] - 90.0 * i / seg);
				out.add(c[0] + (float) Math.cos(a) * r); out.add(c[1] + (float) Math.sin(a) * r);
			}
		out.add(0f); out.add(hh);
		float[] p = new float[out.size()];
		for (int i = 0; i < p.length; i++) p[i] = out.get(i);
		return p;
	}

	private @Nullable float[] projPath(float[] path, float n) {
		float[] o = new float[path.length];
		for (int i = 0; i < path.length / 2; i++) {
			Vec3 w = plane(path[i * 2], path[i * 2 + 1], n);
			float[] p = project(w.x, w.y, w.z);
			if (p == null) return null;
			o[i * 2] = p[0]; o[i * 2 + 1] = p[1];
		}
		return o;
	}

	private void band(Mesh m, float[] a, float[] b, int ca, int cb) {
		for (int i = 0; i + 1 < a.length / 2; i++)
			m.quad(a[i * 2], a[i * 2 + 1], ca, b[i * 2], b[i * 2 + 1], cb, b[i * 2 + 2], b[i * 2 + 3], cb, a[i * 2 + 2], a[i * 2 + 3], ca);
	}

	private void drawPanel(GuiGraphics g, float alpha) {
		updateFrame();
		float unit = ww / pw; // wall units per gui pixel
		float[] core = projPath(planePath(-0.5f * unit * 0.5f), 0);
		if (core == null) return;
		Vec3 cw = plane(0, 0, 0);
		float[] cp = project(cw.x, cw.y, cw.z);
		if (cp == null) return;
		float op = (float) dev.brick.gui.GeneralSettings.OPACITY.value;
		float outline = smooth(OUTLINE_START, OUTLINE_END, t);

		// glow behind
		if (outline > 0) {
			Mesh gl = Mesh.additive(g);
			float[] prev = projPath(planePath(0), 0);
			for (int s = 1; s <= 6; s++) {
				float[] next = projPath(planePath(s * 5 * unit), 0);
				if (prev == null || next == null) break;
				float a0 = (float) Math.pow(1 - (s - 1) / 6f, 2), a1 = (float) Math.pow(1 - s / 6f, 2);
				band(gl, prev, next, Mesh.alpha(Theme.c1(), 0.34f * a0 * outline * alpha), Mesh.alpha(Theme.c1(), 0.34f * a1 * outline * alpha));
				prev = next;
			}
			gl.end(g);
		}

		Mesh m = Mesh.begin(g);
		int top = Mesh.alpha(0xFF111114, op * alpha), bot = Mesh.alpha(0xFF08080A, op * alpha);
		for (int i = 0; i + 1 < core.length / 2; i++) {
			float vy0 = (core[i * 2 + 1] - (cp[1] - ph / 2)) / ph, vy1 = (core[i * 2 + 3] - (cp[1] - ph / 2)) / ph;
			m.tri(cp[0], cp[1], Mesh.lerp(top, bot, 0.5f), core[i * 2], core[i * 2 + 1], Mesh.lerp(top, bot, vy0), core[i * 2 + 2], core[i * 2 + 3], Mesh.lerp(top, bot, vy1));
		}
		float[] feather = projPath(planePath(0.5f * unit * 0.5f + unit * 0.4f), 0);
		if (feather != null) band(m, core, feather, Mesh.lerp(top, bot, 0.5f), 0);
		m.end(g);

		// tracing outline from top-centre both ways
		if (outline > 0 || t > OUTLINE_START) {
			float p = easeInOut(clamp((t - OUTLINE_START) / (OUTLINE_END - OUTLINE_START)));
			float[] path = projPath(planePath(-0.6f * unit), 0.002f);
			if (path != null) {
				Mesh o = Mesh.additive(g), base = Mesh.begin(g);
				int n = path.length / 2 - 1;
				float half = n / 2f;
				for (int i = 0; i < n; i++) {
					float fromStart = Math.min(i + 1, n - i) ; // distance (in segments) from top-centre
					if (fromStart > p * half + 0.5f) continue;
					base.line(path[i * 2], path[i * 2 + 1], path[i * 2 + 2], path[i * 2 + 3], 1.4f, Mesh.alpha(Theme.c1(), alpha));
					o.line(path[i * 2], path[i * 2 + 1], path[i * 2 + 2], path[i * 2 + 3], 6f, Mesh.alpha(Theme.c1(), 0.28f * alpha));
				}
				if (p < 1) for (float[] h : outlineHeads(p)) {
					Vec3 w = plane(h[0], h[1], 0.002f);
					float[] s = project(w.x, w.y, w.z);
					if (s != null) { o.radial(s[0], s[1], 26, Mesh.alpha(0xFFFFC890, 0.7f)); o.radial(s[0], s[1], 8, 0xFFFFFFFF); }
				}
				base.end(g); o.end(g);
			}
		}
	}

	/** Positions (wall units) of the two outline tracer heads. */
	private List<float[]> outlineHeads(float p) {
		float[] path = planePath(0);
		int n = path.length / 2 - 1;
		float half = n / 2f, k = p * half;
		List<float[]> out = new ArrayList<>(2);
		for (int dir = 0; dir < 2; dir++) {
			float idx = dir == 0 ? k : n - k;
			int i = Math.max(0, Math.min(n - 1, (int) Math.floor(idx)));
			float f = idx - i;
			out.add(new float[]{path[i * 2] + (path[i * 2 + 2] - path[i * 2]) * f, path[i * 2 + 1] + (path[i * 2 + 3] - path[i * 2 + 1]) * f});
		}
		return out;
	}

	// ============================================================ helpers
	private ParticleOptions brickBits() { return new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BRICKS.defaultBlockState()); }

	private void particle(ParticleOptions o, double x, double y, double z, double vx, double vy, double vz) {
		try { if (mc.level != null) mc.level.addParticle(o, x, y, z, vx, vy, vz); } catch (Exception ignored) {}
	}

	private void sound(SoundEvent ev, float pitch, float vol) {
		try { mc.getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch, vol)); } catch (Exception ignored) {}
	}

	public static float clampPub(float v) { return clamp(v); }
	static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
	static float smooth(float a, float b, float x) { float t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); }
	static float easeOut(float t) { t = clamp(t); return 1 - (1 - t) * (1 - t) * (1 - t); }
	static float easeInOut(float t) { t = clamp(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
	static float inOutCubic(float t) { return easeInOut(t); }
	static float backOut(float t) { t = clamp(t); float c1 = 1.9f, c3 = c1 + 1; return 1 + c3 * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2); }
}
