package dev.brick.gui;

import dev.brick.BrickConfig;
import dev.brick.gui.fx.Fx;
import dev.brick.gui.intro.BrickIntro;
import dev.brick.gui.render.Mesh;
import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.module.ModuleManager;
import dev.brick.setting.Setting;
import dev.brick.setting.Setting.*;
import dev.brick.util.Draw;
import dev.brick.util.Fonts;
import dev.brick.util.Friends;
import dev.brick.util.Icons;
import dev.brick.util.Keys;
import dev.brick.util.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Brick Client menu: a black glass panel with an orange rim and soft orange bloom, a sliding tab
 * indicator, animated hover states everywhere, and a spring so the panel floats after the cursor.
 * The first time it opens in a game session the {@link BrickIntro} cinematic builds it from bricks.
 */
public class ClickGui extends Screen {
	private static final int SIDE = 160, R = 16;
	private static final int TEXT = 0xFFF5F2EE, DIM = 0xFF8E8984, MUTED = 0xFF5E5A56;
	private static final int BG_TOP = 0xFF111114, BG_BOT = 0xFF08080A;
	private static final int CARD_TOP = 0xFF131316, CARD_BOT = 0xFF0F0F12, LINE = 0x12FFFFFF;
	private static final java.util.Set<String> RISKY = java.util.Set.of("Kill Aura", "Criticals", "Velocity", "HitBox", "Static HitBoxes", "Aim Assist", "Trigger Bot", "Auto Clicker", "Anchor Macro", "Auto Hit Crystal", "Mace Swap");
	private String tipText; private float tipX, tipY;

	private enum Page {
		COMBAT("Combat", "MODULES", Category.COMBAT, "Fight smarter"),
		MOVEMENT("Movement", "MODULES", Category.MOVEMENT, "Get around"),
		DONUT("DonutSMP", "MODULES", Category.DONUT, "DonutSMP helpers"),
		VISUALS("Visuals", "MODULES", Category.VISUALS, "Make it pretty"),
		UTIL("Util", "MODULES", Category.UTIL, "Handy tools"),
		MISC("Misc", "MODULES", Category.MISC, "Everything else"),
		BOTS("Bots", "MODULES", Category.BOTS, "Autonomous players"),
		SETTINGS("Settings", "GENERAL", null, "Client preferences"),
		CONFIGS("Configs", "GENERAL", null, "Save your loadouts"),
		THEMES("Theme", "GENERAL", null, "Pick your accent"),
		SOCIAL("Socials", "GENERAL", null, "Friends and hosting");
		final String label, group, sub; final Category cat;
		Page(String l, String g, Category c, String s) { label = l; group = g; cat = c; sub = s; }
	}

	private interface Click { void on(int btn, double mx, double my); }
	private interface Drag { void on(double mx, double my); }

	private static final class Hit {
		final float x, y, w, h; final float[] clip; Click click; Drag drag;
		Hit(float x, float y, float w, float h, float[] clip) { this.x = x; this.y = y; this.w = w; this.h = h; this.clip = clip; }
		boolean contains(double mx, double my) {
			if (!Draw.in(mx, my, x, y, w, h)) return false;
			return clip == null || Draw.in(mx, my, clip[0], clip[1], clip[2] - clip[0], clip[3] - clip[1]);
		}
	}

	private final List<Hit> hits = new ArrayList<>();
	private float[] clip;
	private Page page = Page.COMBAT;
	private static Page lastPage = Page.COMBAT;
	private final float[] scrollTarget = new float[Page.values().length];
	private float scrollAnim, maxScroll;
	private Module popup, listening;
	private float popX, popY, popOpen;
	private float popScroll;
	private final float[] popRect = new float[4];
	private Hit active;
	private String search = ""; private boolean searchFocus; private int botSel;
	private final long openedAt = System.currentTimeMillis();
	private String flash = ""; private long flashAt;
	private float px, py, pw, ph;

	// animation state
	private final Map<String, float[]> anims = new HashMap<>();
	private long lastNanos;
	private float dt = 0.016f, time;
	private BrickIntro intro;
	private boolean wasBound;
	private float ox, oy, vx, vy, scale = 0.9f, vs, open, closeT = -1, sweep = -1, indY = -1;
	private float lmx, lmy; // mouse in panel space
	private float sox, soy; // offset actually drawn this frame
	private float fit = 1;
	private final Fx ambient = new Fx();
	private float emberClock;

	public ClickGui() {
		super(Component.literal("Brick Client"));
		page = lastPage;
		if (!BrickIntro.played && GeneralSettings.INTRO.value && Minecraft.getInstance().level != null) intro = new BrickIntro();
		else { oy = 22; scale = 0.92f; }
	}

	@Override public boolean isPauseScreen() { return false; }

	/** No vanilla blur: the world stays visible behind the glass. */
	@Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

	private Hit hit(float x, float y, float w, float h, Click c) { Hit t = new Hit(x, y, w, h, clip); t.click = c; hits.add(t); return t; }

	private float anim(String key, boolean on, float speed) {
		float[] a = anims.computeIfAbsent(key, k -> new float[]{on ? 1 : 0});
		a[0] += ((on ? 1 : 0) - a[0]) * (1 - (float) Math.exp(-speed * dt));
		return a[0];
	}

	private boolean over(float x, float y, float w, float h) { return Draw.in(lmx, lmy, x, y, w, h) && (popup == null || inPopup()); }
	private boolean inPopup() { return popup != null && Draw.in(lmx, lmy, popRect[0], popRect[1], popRect[2], popRect[3]); }

	private static void click(float pitch) {
		try { Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.35f)); } catch (Exception ignored) {}
	}

	// ------------------------------------------------------------------ render
	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
		long now = System.nanoTime();
		float rawDt = lastNanos == 0 ? 0.016f : Math.max(0.0005f, Math.min(0.25f, (now - lastNanos) / 1e9f));
		dt = rawDt; // everything follows the real clock; springs are sub-stepped below
		lastNanos = now;
		time += dt;
		hits.clear(); clip = null; tipText = null;

		// the panel is laid out at 720x410 and scaled to fit, so it looks the same at every GUI scale
		fit = Math.min(1.2f, Math.min((width - 36) / 720f, (height - 36) / 410f));
		pw = 720; ph = 410;
		px = (width - pw) / 2f; py = (height - ph) / 2f;
		float cx = px + pw / 2, cy = py + ph / 2;

		boolean introHidden = false;
		if (intro != null) {
			intro.update(rawDt, width, height, pw * fit, ph * fit, R * fit);
			introHidden = !intro.isBound();
			if (intro.isBound() && !wasBound) { wasBound = true; scale = 1.0f; vs = 1.5f; ox = oy = 0; sweep = 0; }
		}

		// --- open / close / puppy springs
		if (closeT >= 0) {
			closeT += dt;
			if (closeT > 0.2f) { super.onClose(); return; }
		}
		open = closeT >= 0 ? Math.max(0, 1 - closeT / 0.2f) : Math.min(1, open + dt / 0.28f);
		float targetScale = closeT >= 0 ? 0.94f : 1f;
		float follow = 0.022f;
		float tx = Math.max(-10, Math.min(10, (mouseX - cx) * follow)), ty = Math.max(-7, Math.min(7, (mouseY - cy) * follow));
		ty += (float) Math.sin(time * 1.6f) * 1.4f;
		if (closeT >= 0) ty += 10;
		float k = 70, d = 9.5f; // a bit under-damped: playful, like it's following you
		float ks = 160, ds = 14;
		int steps = Math.max(1, (int) Math.ceil(dt / (1 / 120f)));
		float h = dt / steps;
		for (int i = 0; i < steps; i++) {
			vx += ((tx - ox) * k - vx * d) * h; vy += ((ty - oy) * k - vy * d) * h;
			ox += vx * h; oy += vy * h;
			vs += ((targetScale - scale) * ks - vs * ds) * h; scale += vs * h;
		}
		float gs = (float) Minecraft.getInstance().getWindow().getGuiScale();
		sox = Math.round(ox * gs) / gs; soy = Math.round(oy * gs) / gs;
		if (intro != null && intro.isBound()) { sox += intro.shakeX(); soy += intro.shakeY(); }

		// --- background dim + vignette
		float dim;
		if (intro != null && introHidden) dim = intro.dim();
		else if (intro != null) dim = 0.28f + 0.1f * intro.reveal();
		else dim = 0.38f * open;
		if (closeT >= 0) dim *= open;
		vignette(g, dim);

		if (intro != null) intro.renderWorld(g);

		if (introHidden) {
			float a = BrickIntro.clampPub((intro.time() - 1.2f) / 0.6f) * 0.7f;
			if (a > 0.02f) {
				String s = "Click or press any key to skip";
				Fonts.draw(g, s, (int) (width / 2f - Fonts.width(s) / 2f), height - 18, Mesh.alpha(0xFFFFFFFF, a * 0.6f));
			}
			return;
		}

		// ambient embers drifting up behind the panel
		emberClock += dt;
		while (emberClock > 0.09f) {
			emberClock -= 0.09f;
			float ex = px + Fx.r(-20, pw + 20), ey = py + ph + Fx.r(-30, 10);
			ambient.add(Fx.Kind.EMBER, false, ex, ey, 0, Fx.r(-6, 6), Fx.r(-38, -14), 0, Fx.r(2.2f, 4.5f), Fx.r(0.8f, 1.7f), Fx.rnd().nextBoolean() ? Theme.c1() : Theme.c2());
		}
		ambient.tick(dt);

		// --- panel transform
		float ts = scale * fit;
		lmx = (mouseX - cx - sox) / ts + cx;
		lmy = (mouseY - cy - soy) / ts + cy;
		g.pose().pushMatrix();
		g.pose().translate(cx + sox, cy + soy);
		g.pose().scale(ts, ts);
		g.pose().translate(-cx, -cy);
		ambient.render(g, null, 0, 0);

		// opening: the panel pops in solid and the contents reveal on top; closing: contents hide first, then the panel fades
		float fade = closeT >= 0 ? Draw.ease(Math.min(1, open * 2)) : 1;
		drawFrame(g, px, py, pw, ph, fade);
		drawSidebar(g);
		drawContent(g);

		// staggered content reveal (after the cinematic, or the normal open fade)
		float rev = closeT >= 0 ? Math.max(0, open * 2 - 1) : intro != null ? intro.reveal() : open;
		revealCover(g, px + 10, py + 10, SIDE - 16, ph - 20, 12, stage(rev, 0f, 0.55f), fade);
		revealCover(g, px + SIDE + 2, py + 8, pw - SIDE - 10, ph - 16, 12, stage(rev, 0.2f, 0.85f), fade);

		if (sweep >= 0) {
			sweep += dt / 1.1f;
			if (sweep > 1) sweep = -1; else lightSweep(g, sweep);
		}
		if (popup != null) drawPopup(g); else popOpen = 0;
		if (tipText != null && popup == null) drawTip(g);
		g.pose().popMatrix();

		if (intro != null) {
			intro.renderOverlay(g);
			if (intro.finished()) intro = null;
		}
	}

	private static float stage(float t, float a, float b) { return Draw.ease((t - a) / (b - a)); }

	private void revealCover(GuiGraphics g, float x, float y, float w, float h, float r, float shown, float frame) {
		if (shown >= 0.999f) return;
		Mesh.begin(g).roundRect(x - 1, y - 1, w + 2, h + 2, r, Mesh.alpha(BG_BOT, (1 - shown) * frame * (float) GeneralSettings.OPACITY.value)).end(g);
	}

	private void vignette(GuiGraphics g, float dim) {
		if (dim <= 0.005f) return;
		Mesh m = Mesh.begin(g);
		m.rect(0, 0, width, height, Mesh.alpha(0xFF000000, dim));
		float e = Math.min(width, height) * 0.35f;
		int c = Mesh.alpha(0xFF000000, dim * 1.1f);
		m.gradV(0, 0, width, e, c, 0); m.gradV(0, height - e, width, e, 0, c);
		m.gradH(0, 0, e, height, c, 0); m.gradH(width - e, 0, e, height, 0, c);
		m.end(g);
	}

	// ------------------------------------------------------------------ frame
	private void drawFrame(GuiGraphics g, float x, float y, float w, float h, float a) {
		float op = (float) GeneralSettings.OPACITY.value;
		float breathe = 0.82f + 0.18f * (float) Math.sin(time * 1.6f);
		int c1 = Theme.c1(), c2 = Theme.c2();
		Mesh shadow = Mesh.begin(g);
		shadow.glow(x, y + 6, w, h, R, 26, 0xFF000000, 0.55f * a);
		shadow.end(g);
		Mesh gl = Mesh.additive(g);
		gl.glow(x, y, w, h, R, 46, c1, 0.17f * breathe * a);
		gl.glow(x, y, w, h, R, 14, c1, 0.22f * a);
		gl.end(g);

		Mesh m = Mesh.begin(g);
		m.roundRectV(x, y, w, h, R, Mesh.alpha(BG_TOP, op * a), Mesh.alpha(BG_BOT, op * a));
		m.end(g);
		Mesh in = Mesh.additive(g);
		in.innerGlow(x, y, w, h, R, 22, c1, 0.06f * a);
		in.radial(x + w * 0.22f, y + 6, w * 0.42f, Mesh.alpha(c1, 0.045f * a));
		in.end(g);
		Mesh rim = Mesh.begin(g);
		rim.stroke(x, y, w, h, R, 1.35f, (sx, sy) -> Mesh.alpha(Mesh.lerp(c1, c2, (sx - x) / w * 0.65f + (sy - y) / h * 0.35f), a * 0.95f));
		rim.stroke(x + 1.4f, y + 1.4f, w - 2.8f, h - 2.8f, R - 1.4f, 1f,
			(sx, sy) -> Mesh.alpha(0xFFFFFFFF, Math.max(0, 1 - (sy - y) / (h * 0.35f)) * 0.07f * a));
		rim.end(g);
	}

	private void lightSweep(GuiGraphics g, float s) {
		float span = pw + ph;
		float xx = px - ph + span * Draw.ease(s) * 1.05f;
		float a = (float) Math.sin(Math.PI * s);
		g.enableScissor((int) px, (int) py, (int) (px + pw), (int) (py + ph));
		Mesh m = Mesh.additive(g);
		int c = Mesh.alpha(0xFFFFE2C0, 0.10f * a), z = c & 0xFFFFFF;
		m.quad(xx - 40, py + ph, z, xx, py + ph, c, xx + ph * 0.6f, py, c, xx + ph * 0.6f - 40, py, z);
		m.quad(xx, py + ph, c, xx + 28, py + ph, z, xx + ph * 0.6f + 28, py, z, xx + ph * 0.6f, py, c);
		m.end(g);
		g.disableScissor();
	}

	private int enabledIn(Category c) { int n = 0; for (Module m : ModuleManager.of(c)) if (m.enabled) n++; return n; }

	// ------------------------------------------------------------------ sidebar
	private void drawSidebar(GuiGraphics g) {
		float sx = px + 10, sy = py + 10, sw = SIDE - 16, sh = ph - 20;
		Mesh m = Mesh.begin(g);
		m.roundRectV(sx, sy, sw, sh, 12, 0xC00D0D10, 0xC00A0A0C);
		m.stroke(sx, sy, sw, sh, 12, 1, LINE);
		m.end(g);
		Mesh.additive(g).roundRect(sx, sy + sh * 0.55f, sw, sh * 0.45f, 12,
			(x, y) -> Mesh.alpha(Theme.c1(), 0.06f * Math.max(0, (y - (sy + sh * 0.55f)) / (sh * 0.45f)))).end(g);

		// logo: a little orange brick tile
		float lx = sx + 12, ly = sy + 12, ls = 24;
		Mesh.additive(g).glow(lx, ly, ls, ls, 7, 10, Theme.c1(), 0.35f).end(g);
		Mesh lg = Mesh.begin(g);
		lg.roundRect(lx, ly, ls, ls, 7, (x, y) -> Mesh.lerp(Theme.c1(), Theme.c2(), ((x - lx) + (y - ly)) / (ls * 2)));
		int mortar = 0xFF0E0A08;
		float rowH = 4.2f, gx = lx + 5, gw = ls - 10, gy = ly + 5.4f;
		for (int r = 0; r < 3; r++) {
			float yy = gy + r * (rowH + 1.2f);
			if (r % 2 == 0) { lg.roundRect(gx, yy, gw * 0.48f, rowH, 1, mortar); lg.roundRect(gx + gw * 0.52f, yy, gw * 0.48f, rowH, 1, mortar); }
			else { lg.roundRect(gx, yy, gw * 0.22f, rowH, 1, mortar); lg.roundRect(gx + gw * 0.26f, yy, gw * 0.48f, rowH, 1, mortar); lg.roundRect(gx + gw * 0.78f, yy, gw * 0.22f, rowH, 1, mortar); }
		}
		lg.stroke(lx, ly, ls, ls, 7, 1, 0x40FFFFFF);
		lg.end(g);
		Fonts.drawBoldScaled(g, "BRICK", (int) (sx + 44), (int) (sy + 12), 0xFFFFFFFF, 1.35f);
		Fonts.drawScaled(g, "C L I E N T", (int) (sx + 45), (int) (sy + 27), Mesh.lerp(DIM, Theme.c1(), 0.35f), 0.7f);
		if (GeneralSettings.SHOW_BETA.value) {
			float bx = sx + sw - 34, by = sy + 14;
			Mesh b = Mesh.begin(g);
			b.roundRect(bx, by, 26, 11, 5.5f, Mesh.alpha(Theme.c1(), 0.16f));
			b.stroke(bx, by, 26, 11, 5.5f, 1, Mesh.alpha(Theme.c1(), 0.55f));
			b.end(g);
			Fonts.drawScaled(g, "BETA", (int) (bx + 4.5f), (int) (by + 2.5f), Mesh.lerp(Theme.c1(), 0xFFFFFFFF, 0.3f), 0.7f);
		}
		Mesh.begin(g).gradH(sx + 10, sy + 45, (sw - 20) / 2, 1, 0x00FFFFFF, 0x1EFFFFFF).gradH(sx + sw / 2, sy + 45, (sw - 20) / 2, 1, 0x1EFFFFFF, 0x00FFFFFF).end(g);

		// tabs
		float y = sy + 53;
		String group = "";
		float selY = -1;
		List<float[]> tabYs = new ArrayList<>();
		for (Page p : Page.values()) {
			if (!p.group.equals(group)) {
				group = p.group;
				if (!p.group.equals("MODULES")) y += 6;
				Fonts.drawScaled(g, group, (int) (sx + 12), (int) y, MUTED, 0.7f);
				y += 11;
			}
			tabYs.add(new float[]{y});
			if (p == page) selY = y;
			y += 21;
		}
		float th = 19, tx = sx + 5, tw = sw - 10;
		if (indY < 0) indY = selY;
		indY += (selY - indY) * (1 - (float) Math.exp(-dt * 16));
		// sliding selection pill
		Mesh.additive(g).glow(tx, indY, tw, th, 8, 8, Theme.c1(), 0.16f).end(g);
		Mesh sel = Mesh.begin(g);
		sel.roundRect(tx, indY, tw, th, 8, (x, yy) -> Mesh.lerp(Mesh.alpha(Theme.c1(), 0.26f), Mesh.alpha(Theme.c2(), 0.04f), (x - tx) / tw));
		sel.stroke(tx, indY, tw, th, 8, 1, (x, yy) -> Mesh.lerp(Mesh.alpha(Theme.c1(), 0.55f), Mesh.alpha(Theme.c1(), 0.05f), (x - tx) / tw));
		sel.roundRect(tx + 1, indY + 5, 2.5f, th - 10, 1.25f, Theme.c1());
		sel.end(g);
		Mesh.additive(g).radial(tx + 2, indY + th / 2, 12, Mesh.alpha(Theme.c1(), 0.5f)).end(g);

		int i = 0;
		for (Page p : Page.values()) {
			float ty = tabYs.get(i++)[0];
			boolean isSel = p == page;
			float hv = anim("tab:" + p.name(), over(tx, ty, tw, th), 18);
			float sa = anim("tabsel:" + p.name(), isSel, 14);
			if (hv > 0.01f && !isSel) Mesh.begin(g).roundRect(tx, ty, tw, th, 8, Mesh.alpha(0xFFFFFFFF, 0.045f * hv)).end(g);
			float nudge = hv * 1.5f * (1 - sa);
			int ic = Mesh.lerp(Mesh.lerp(0xFF6F6A65, 0xFFD8D3CE, hv), Theme.c1(), sa);
			Icons.draw(g, p.ordinal(), (int) (tx + 9 + nudge), (int) (ty + 5.5f), ic);
			Fonts.draw(g, p.label, (int) (tx + 25 + nudge), (int) (ty + 5.5f), Mesh.lerp(Mesh.lerp(0xFFB0ABA5, 0xFFFFFFFF, hv), 0xFFFFFFFF, sa));
			if (p.cat != null) {
				int n = enabledIn(p.cat);
				if (n > 0) {
					String s = String.valueOf(n);
					float bw = Math.max(15, Fonts.width(s) + 8), bx = tx + tw - bw - 4;
					Mesh b = Mesh.begin(g);
					b.roundRect(bx, ty + 4, bw, 11, 5.5f, Mesh.alpha(Theme.c1(), 0.14f + 0.1f * sa));
					b.stroke(bx, ty + 4, bw, 11, 5.5f, 1, Mesh.alpha(Theme.c1(), 0.4f));
					b.end(g);
					Fonts.center(g, s, (int) (bx + bw / 2), (int) (ty + 5.5f), Mesh.lerp(Theme.c1(), 0xFFFFFFFF, 0.45f));
				}
			}
			final Page target = p;
			hit(tx, ty, tw, th, (b, x, yy) -> {
				if (page != target) click(1.25f);
				page = target; lastPage = target; popup = null; listening = null; scrollAnim = scrollTarget[target.ordinal()];
			});
		}

		// profile card with the player's face
		var mc = Minecraft.getInstance();
		var pl = mc.player;
		String name = pl == null ? "Player" : pl.getName().getString();
		float ay = sy + sh - 42, ax = sx + 6, aw = sw - 12;
		Mesh pc = Mesh.begin(g);
		pc.roundRectV(ax, ay, aw, 36, 10, 0xFF141417, 0xFF101013);
		pc.stroke(ax, ay, aw, 36, 10, 1, LINE);
		pc.roundRect(ax + 7, ay + 7, 22, 22, 6, 0xFF1E1E22);
		pc.end(g);
		try {
			var skin = pl != null && mc.getConnection() != null && mc.getConnection().getPlayerInfo(pl.getUUID()) != null
				? mc.getConnection().getPlayerInfo(pl.getUUID()).getSkin()
				: DefaultPlayerSkin.get(pl != null ? pl.getUUID() : java.util.UUID.randomUUID());
			PlayerFaceRenderer.draw(g, skin, (int) (ax + 9), (int) (ay + 9), 18);
		} catch (Exception ignored) {}
		Mesh.additive(g).radial(ax + 28, ay + 28, 7, Mesh.alpha(0xFF3DDC84, 0.5f)).end(g);
		Mesh.begin(g).circle(ax + 28, ay + 28, 3.4f, 0xFF0E0E10).circle(ax + 28, ay + 28, 2.4f, 0xFF3DDC84).end(g);
		Fonts.draw(g, Fonts.trim(name, (int) aw - 48), (int) (ax + 36), (int) (ay + 8), 0xFFFFFFFF);
		Fonts.drawScaled(g, GeneralSettings.SHOW_BETA.value ? "Beta build" : "Online", (int) (ax + 36), (int) (ay + 21), DIM, 0.78f);
	}

	// ------------------------------------------------------------------ header
	private void drawHeader(GuiGraphics g, float cx, float cw) {
		float hy = py + 10, hh = 34;
		Mesh m = Mesh.begin(g);
		m.roundRectV(cx, hy, cw, hh, 11, 0xC0131316, 0xC00E0E11);
		m.stroke(cx, hy, cw, hh, 11, 1, LINE);
		m.end(g);
		var pl = Minecraft.getInstance().player;
		String hello = "Hello, " + (pl == null ? "Player" : pl.getName().getString());
		Fonts.drawBold(g, page.label, (int) (cx + 13), (int) (hy + 7), 0xFFFFFFFF);
		Fonts.drawScaled(g, page.cat != null ? hello + "  •  " + page.sub : page.sub, (int) (cx + 13), (int) (hy + 20), DIM, 0.78f);

		float sw = Math.min(160, cw / 3), sx = cx + cw - sw - 7, sy = hy + 6, shh = 22;
		float fh = anim("search:focus", searchFocus, 14), hv = anim("search:hover", over(sx, sy, sw, shh), 16);
		if (fh > 0.01f) Mesh.additive(g).glow(sx, sy, sw, shh, 11, 9, Theme.c1(), 0.3f * fh).end(g);
		Mesh s = Mesh.begin(g);
		s.roundRect(sx, sy, sw, shh, 11, Mesh.lerp(0xFF0B0B0D, 0xFF0F0F12, hv));
		s.stroke(sx, sy, sw, shh, 11, 1, Mesh.lerp(Mesh.lerp(0x18FFFFFF, 0x30FFFFFF, hv), Mesh.alpha(Theme.c1(), 0.85f), fh));
		// magnifier
		float mx0 = sx + 12, my0 = sy + 10.5f;
		s.stroke(mx0 - 3.6f, my0 - 3.6f, 7.2f, 7.2f, 3.6f, 1.2f, Mesh.lerp(0xFF8E8984, Theme.c1(), fh));
		s.line(mx0 + 2.4f, my0 + 2.4f, mx0 + 5, my0 + 5, 1.4f, Mesh.lerp(0xFF8E8984, Theme.c1(), fh));
		s.end(g);
		boolean caret = searchFocus && (System.currentTimeMillis() / 500) % 2 == 0;
		String shown = search.isEmpty() && !searchFocus ? "Search modules..." : Fonts.trim(search, (int) sw - 34) + (caret ? "|" : "");
		Fonts.draw(g, shown, (int) (sx + 22), (int) (sy + 7), search.isEmpty() && !searchFocus ? MUTED : TEXT);
		hit(sx, sy, sw, shh, (b, x, yy) -> searchFocus = true);

		String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
		float cwid = Fonts.width(clock) + 16, ccx = sx - cwid - 8;
		Mesh c = Mesh.begin(g);
		c.roundRect(ccx, sy, cwid, shh, 11, Mesh.alpha(Theme.c1(), 0.10f));
		c.stroke(ccx, sy, cwid, shh, 11, 1, Mesh.alpha(Theme.c1(), 0.35f));
		c.end(g);
		Fonts.draw(g, clock, (int) (ccx + 8), (int) (sy + 7), Mesh.lerp(Theme.c1(), 0xFFFFFFFF, 0.25f));

		Mesh line = Mesh.begin(g);
		line.gradH(cx + 12, hy + hh + 5, (cw - 24) / 2, 1, 0x00000000, Mesh.alpha(Theme.c1(), 0.45f));
		line.gradH(cx + cw / 2, hy + hh + 5, (cw - 24) / 2, 1, Mesh.alpha(Theme.c1(), 0.45f), 0x00000000);
		line.end(g);
	}

	// ------------------------------------------------------------------ content
	private void drawContent(GuiGraphics g) {
		float cx = px + SIDE + 4, cw = pw - SIDE - 14;
		boolean searching = !search.isEmpty() && page.cat != null;
		List<Module> shownMods = new ArrayList<>();
		if (searching) { String q = search.toLowerCase(); for (Module m : ModuleManager.ALL) if (m.name.toLowerCase().contains(q)) shownMods.add(m); }
		else if (page.cat != null) shownMods = ModuleManager.of(page.cat);
		drawHeader(g, cx, cw);

		float vy = py + 56, vh = ph - 56 - 10, vw = cw - 12;
		if (page == Page.BOTS && !searching) {
			drawBots(g, cx, vy, cw, vh);
		} else {
			clip = new float[]{cx - 6, vy, cx + cw, vy + vh};
			g.enableScissor((int) clip[0], (int) clip[1], (int) clip[2], (int) clip[3]);
			float top = vy + 2 - scrollAnim;
			float y;
			if (page.cat == null) {
				y = switch (page) {
					case SETTINGS -> drawSettingsPage(g, cx, top, vw);
					case THEMES -> drawThemes(g, cx, top, vw);
					case SOCIAL -> drawSocial(g, cx, top, vw);
					default -> drawConfigs(g, cx, top, vw);
				};
			} else y = drawGrid(g, cx, top, vw, shownMods);
			g.disableScissor();
			// soft fade at the top/bottom edges of the scroll area
			Mesh f = Mesh.begin(g);
			f.gradV(cx - 6, vy, cw + 6, 8, Mesh.alpha(BG_TOP, 0.9f), 0);
			f.gradV(cx - 6, vy + vh - 10, cw + 6, 10, 0, Mesh.alpha(BG_BOT, 0.95f));
			f.end(g);
			clip = null;
			float contentH = y - top;
			maxScroll = Math.max(0, contentH - vh);
			int pi = page.ordinal();
			scrollTarget[pi] = Math.max(0, Math.min(maxScroll, scrollTarget[pi]));
			scrollAnim += (scrollTarget[pi] - scrollAnim) * (1 - (float) Math.exp(-dt * 18));
			if (maxScroll > 0) scrollbar(g, cx + cw - 4, vy + 2, vh - 4, contentH);
		}
	}

	private void scrollbar(GuiGraphics g, float tx, float vy, float vh, float contentH) {
		float thumbH = Math.max(24, vh * (vh / contentH));
		float thumbY = vy + (vh - thumbH) * (scrollAnim / Math.max(1, maxScroll));
		float hv = anim("scroll:" + tx, over(tx - 5, vy, 12, vh) || (active != null && active.drag != null && active.w == 12), 14);
		float w = 3 + hv;
		Mesh m = Mesh.begin(g);
		m.roundRect(tx, vy, w, vh, w / 2, 0x0EFFFFFF);
		m.roundRectV(tx, thumbY, w, thumbH, w / 2, Theme.c1(), Theme.c2());
		m.end(g);
		if (hv > 0.02f) Mesh.additive(g).glow(tx, thumbY, w, thumbH, w / 2, 6, Theme.c1(), 0.3f * hv).end(g);
		final float fvy = vy, fvh = vh, fth = thumbH;
		Hit h = hit(tx - 5, vy, 12, vh, null);
		Drag d = (mx2, my2) -> {
			float f = (float) ((my2 - fvy - fth / 2.0) / Math.max(1, fvh - fth));
			scrollTarget[page.ordinal()] = Math.max(0, Math.min(maxScroll, f * maxScroll));
			scrollAnim = scrollTarget[page.ordinal()];
		};
		h.click = (b, x, yy) -> d.on(x, yy);
		h.drag = d;
	}

	/** Shared card look: shadow, gradient body, rim that warms up to the accent on hover/active. */
	private void card(GuiGraphics g, float x, float y, float w, float h, float r, float hov, float act) {
		if (act > 0.02f) Mesh.additive(g).glow(x, y, w, h, r, 13, Theme.c1(), 0.20f * act).end(g);
		else if (hov > 0.02f) Mesh.additive(g).glow(x, y, w, h, r, 9, Theme.c1(), 0.09f * hov).end(g);
		Mesh m = Mesh.begin(g);
		m.roundRectV(x, y, w, h, r, Mesh.lerp(CARD_TOP, 0xFF1A1A1E, hov * 0.8f), Mesh.lerp(CARD_BOT, 0xFF141417, hov * 0.8f));
		m.stroke(x, y, w, h, r, 1, Mesh.lerp(Mesh.lerp(0x16FFFFFF, 0x2CFFFFFF, hov), Mesh.alpha(Theme.c1(), 0.8f), Math.max(act * 0.95f, hov * 0.35f)));
		m.stroke(x + 1, y + 1, w - 2, h - 2, r - 1, 1, (sx, sy) -> Mesh.alpha(0xFFFFFFFF, Math.max(0, 1 - (sy - y) / (h * 0.5f)) * 0.04f));
		m.end(g);
		if (act > 0.02f) {
			Mesh.additive(g).roundRect(x, y, w, h, r, (sx, sy) -> Mesh.alpha(Theme.c1(), 0.09f * act * Math.max(0, 1 - (sx - x) / (w * 0.7f)))).end(g);
		}
	}

	// ------------------------------------------------------------------ module grid
	private float drawGrid(GuiGraphics g, float x, float y, float w, List<Module> list) {
		if (list.isEmpty()) { Fonts.draw(g, search.isEmpty() ? "Nothing here." : "No modules match \"" + search + "\".", (int) x + 2, (int) y + 8, DIM); return y + 24; }
		int cols = w >= 380 ? 2 : 1;
		float gap = 8, cardW = (w - gap * (cols - 1)) / cols, h = 44;
		int i = 0;
		for (Module m : list) {
			float cxp = x + (i % cols) * (cardW + gap), cyp = y + (i / cols) * (h + gap);
			i++;
			m.anim += ((m.enabled ? 1 : 0) - m.anim) * (1 - (float) Math.exp(-dt * 14));
			boolean overCard = over(cxp, cyp, cardW, h) && inClip();
			float hov = anim("mod:" + m.name, overCard, 16), e = m.anim;
			float lift = hov * 1.2f;
			float yy = cyp - lift;
			card(g, cxp, yy, cardW, h, 10, hov, e);

			if (e > 0.02f) {
				Mesh.additive(g).radial(cxp + 13, yy + 13.5f, 7, Mesh.alpha(Theme.c1(), 0.6f * e)).end(g);
			}
			Mesh.begin(g).circle(cxp + 13, yy + 13.5f, 2.6f, Mesh.lerp(0xFF3A3A40, Theme.c1(), e)).end(g);
			String nm = Fonts.trim(m.name, (int) cardW - 110);
			Fonts.draw(g, nm, (int) (cxp + 21), (int) (yy + 9), Mesh.lerp(0xFFE6E2DD, 0xFFFFFFFF, Math.max(hov, e)));
			float ix = cxp + 21 + Fonts.width(nm) + 6;
			boolean overInfo = Draw.in(lmx, lmy, ix, yy + 8, 10, 10) && popup == null;
			float ih = anim("info:" + m.name, overInfo, 18);
			Mesh inf = Mesh.begin(g);
			inf.stroke(ix, yy + 8, 10, 10, 5, 1, Mesh.lerp(0xFF6A6560, Theme.c1(), ih));
			inf.rect(ix + 4.4f, yy + 10.2f, 1.2f, 1.2f, Mesh.lerp(0xFF8E8984, 0xFFFFFFFF, ih));
			inf.rect(ix + 4.4f, yy + 12.2f, 1.2f, 3.8f, Mesh.lerp(0xFF8E8984, 0xFFFFFFFF, ih));
			if (RISKY.contains(m.name)) {
				float dx = ix + 17, dy = yy + 13;
				inf.quad(dx, dy - 3.5f, 0xFFFF4A3D, dx - 3.5f, dy, 0xFFE2241B, dx, dy + 3.5f, 0xFFB81D16, dx + 3.5f, dy, 0xFFFF4A3D);
			}
			inf.end(g);
			if (overInfo) { tipText = m.desc; tipX = lmx; tipY = lmy; }

			// keybind chip + description
			String kb = m.bind < 0 ? "NONE" : Keys.name(m.bind);
			float kw = Fonts.width(kb) * 0.72f + 10;
			Mesh kc = Mesh.begin(g);
			kc.roundRect(cxp + 11, yy + 25, kw, 11, 4, m.bind < 0 ? 0xFF1B1B1F : Mesh.alpha(Theme.c1(), 0.16f));
			kc.stroke(cxp + 11, yy + 25, kw, 11, 4, 1, m.bind < 0 ? 0x14FFFFFF : Mesh.alpha(Theme.c1(), 0.5f));
			kc.end(g);
			Fonts.drawScaled(g, kb, (int) (cxp + 16), (int) (yy + 27.5f), m.bind < 0 ? MUTED : Mesh.lerp(Theme.c1(), 0xFFFFFFFF, 0.3f), 0.72f);
			String desc = m.desc == null ? "" : m.desc;
			int room = (int) ((cardW - 60 - kw - 12) / 0.72f);
			if (room > 30) Fonts.drawScaled(g, Fonts.trim(desc, room), (int) (cxp + 16 + kw), (int) (yy + 27.5f), Mesh.lerp(MUTED, DIM, hov), 0.72f);

			Draw.toggleL(g, cxp + cardW - 42, yy + 14, e);
			hit(cxp, cyp, cardW, h, (b, cx2, cy2) -> {
				if (b == 0) { m.toggle(); click(m.enabled ? 1.4f : 1.0f); }
				else if (b == 1 && !m.settings.isEmpty()) { popup = m; popX = (float) cx2; popY = (float) cy2; popScroll = 0; popOpen = 0; click(1.6f); }
			});
		}
		int rows = (list.size() + cols - 1) / cols;
		return y + rows * (h + gap);
	}

	private boolean inClip() { return clip == null || Draw.in(lmx, lmy, clip[0], clip[1], clip[2] - clip[0], clip[3] - clip[1]); }

	// ------------------------------------------------------------------ bots page (list | preview | settings)
	private void drawBots(GuiGraphics g, float x, float y, float w, float h) {
		List<Module> bots = ModuleManager.of(Category.BOTS);
		if (bots.isEmpty()) { Fonts.draw(g, "No bots.", (int) x, (int) y + 6, DIM); return; }
		botSel = Math.max(0, Math.min(bots.size() - 1, botSel));
		Module bot = bots.get(botSel);

		float listW = 40;
		for (int i = 0; i < bots.size(); i++) {
			Module m = bots.get(i);
			float by = y + i * 46;
			boolean sel = i == botSel;
			float hv = anim("bot:" + i, over(x, by, listW, listW), 16), sa = anim("botsel:" + i, sel, 14);
			card(g, x, by, listW, listW, 11, hv, sa);
			Fonts.drawBoldScaled(g, m.name.substring(0, 1), (int) (x + 13), (int) (by + 11), Mesh.lerp(0xFF6F6A65, Theme.c1(), Math.max(sa, hv * 0.5f)), 1.6f);
			if (m.enabled) Mesh.begin(g).circle(x + listW - 7, by + 7, 2.5f, 0xFF3DDC84).end(g);
			final int idx = i;
			hit(x, by, listW, listW, (b, cx, cy) -> { botSel = idx; click(1.3f); });
		}

		float pvx = x + listW + 10, pvw = Math.max(90, Math.min(170, (w - listW) * 38 / 100));
		card(g, pvx, y, pvw, h, 12, 0, 0);
		Fonts.drawScaled(g, "BOT-0" + (botSel + 1), (int) (pvx + 10), (int) (y + 10), DIM, 0.75f);
		String st = bot.enabled ? "ACTIVE" : "OFFLINE";
		float sw = Fonts.width(st) * 0.75f;
		Mesh.begin(g).circle(pvx + pvw - sw - 17, y + 13, 2.5f, bot.enabled ? 0xFF3DDC84 : 0xFF5E5A56).end(g);
		Fonts.drawScaled(g, st, (int) (pvx + pvw - sw - 10), (int) (y + 10), bot.enabled ? 0xFF3DDC84 : DIM, 0.75f);
		float ccx = pvx + pvw / 2, ccy = y + h / 2 - 8;
		bot.anim += ((bot.enabled ? 1 : 0) - bot.anim) * (1 - (float) Math.exp(-dt * 12));
		float pulse = 0.85f + 0.15f * (float) Math.sin(time * 3);
		Mesh ring = Mesh.additive(g);
		ring.radial(ccx, ccy, 46, Mesh.alpha(Theme.c1(), (0.18f + 0.3f * bot.anim) * pulse));
		ring.end(g);
		Mesh core = Mesh.begin(g);
		core.circle(ccx, ccy, 27, Mesh.alpha(Theme.c1(), 0.2f + 0.2f * bot.anim));
		core.circle(ccx, ccy, 24, 0xFF0D0D10);
		core.stroke(ccx - 24, ccy - 24, 48, 48, 24, 1.2f, Mesh.alpha(Theme.c1(), 0.5f + 0.4f * bot.anim));
		core.end(g);
		g.pose().pushMatrix(); g.pose().translate(ccx - 12, ccy - 12); g.pose().scale(3f, 3f);
		Icons.draw(g, 6, 0, 0, Theme.c1());
		g.pose().popMatrix();
		Fonts.center(g, Fonts.trim(bot.name, (int) pvw - 12), (int) ccx, (int) (y + h - 34), 0xFFFFFFFF);
		Fonts.drawScaled(g, "settings on the right", (int) (pvx + 10), (int) (y + h - 16), MUTED, 0.7f);

		float dx = pvx + pvw + 10, dw = x + w - dx;
		card(g, dx, y, dw, h, 12, 0, 0);
		Fonts.drawScaled(g, bot.name.contains("Builder") ? "BUILDER BOT" : "PVP BOT", (int) (dx + 14), (int) (y + 11), Theme.c1(), 0.75f);
		Fonts.drawBoldScaled(g, bot.name, (int) (dx + 14), (int) (y + 22), 0xFFFFFFFF, 1.15f);
		Draw.toggle(g, dx + dw - 40, y + 14, bot.anim);
		hit(dx + dw - 44, y + 10, 36, 22, (b, cx, cy) -> { bot.toggle(); click(bot.enabled ? 1.4f : 1f); });
		Fonts.draw(g, Fonts.trim(bot.desc, (int) dw - 28), (int) (dx + 14), (int) (y + 42), DIM);
		Mesh.begin(g).rect(dx + 14, y + 58, dw - 28, 1, LINE).end(g);

		float sy = y + 64, shh = h - 70;
		List<Setting> rows = bot.settings;
		float contentH = rowsHeight(rows) + 6;
		maxScroll = Math.max(0, contentH - shh);
		int pi = page.ordinal();
		scrollTarget[pi] = Math.max(0, Math.min(maxScroll, scrollTarget[pi]));
		scrollAnim += (scrollTarget[pi] - scrollAnim) * (1 - (float) Math.exp(-dt * 18));
		clip = new float[]{dx + 4, sy, dx + dw - 4, sy + shh};
		g.enableScissor((int) clip[0], (int) clip[1], (int) clip[2], (int) clip[3]);
		float ry = sy - scrollAnim;
		for (Setting s : rows) ry += drawSetting(g, s, dx + 14, ry, dw - 28 - (maxScroll > 0 ? 8 : 0));
		g.disableScissor();
		clip = null;
		if (maxScroll > 0) scrollbar(g, dx + dw - 12, sy, shh, contentH);
	}

	// ----------------------------------------------------------------- pages
	private float drawSettingsPage(GuiGraphics g, float x, float y, float w) {
		y += 4;
		sectionLabel(g, "GENERAL", x, y);
		y += 13;
		float hh = rowsHeight(GeneralSettings.LIST) + 12;
		card(g, x, y, w, hh, 11, 0, 0);
		float ry = y + 6;
		for (Setting s : GeneralSettings.LIST) ry += drawSetting(g, s, x + 12, ry, w - 24);
		return y + hh + 6;
	}

	private float drawThemes(GuiGraphics g, float x, float y, float w) {
		y += 4;
		sectionLabel(g, "ACCENT", x, y);
		y += 13;
		for (int i = 0; i < Theme.ALL.length; i++) {
			Theme.T t = Theme.ALL[i];
			float h = 38;
			boolean sel = i == Math.floorMod(BrickConfig.theme, Theme.ALL.length);
			float hov = anim("theme:" + i, over(x, y, w, h) && inClip(), 16), sa = anim("themesel:" + i, sel, 12);
			card(g, x, y, w, h, 11, hov, 0);
			if (sa > 0.02f) {
				Mesh.additive(g).glow(x, y, w, h, 11, 12, t.a(), 0.22f * sa).end(g);
				Mesh.begin(g).stroke(x, y, w, h, 11, 1.2f, Mesh.alpha(t.a(), 0.85f * sa)).end(g);
			}
			Mesh sw = Mesh.begin(g);
			sw.circle(x + 20, y + h / 2, 9, t.a());
			sw.circle(x + 32, y + h / 2, 9, 0xFF0E0E10);
			sw.circle(x + 32, y + h / 2, 8, t.b());
			sw.end(g);
			Fonts.draw(g, t.name(), (int) (x + 52), (int) (y + 15), TEXT);
			if (sel) Fonts.draw(g, "Selected", (int) (x + w - 14 - Fonts.width("Selected")), (int) (y + 15), t.a());
			final int idx = i;
			hit(x, y, w, h, (b, cx, cy) -> { BrickConfig.theme = idx; BrickConfig.save(); click(1.3f); });
			y += h + 6;
		}
		return y;
	}

	private void sectionLabel(GuiGraphics g, String t, float x, float y) {
		Fonts.drawScaled(g, t, (int) x + 2, (int) y, MUTED, 0.75f);
	}

	private float drawSocial(GuiGraphics g, float x, float y, float w) {
		Minecraft mc = Minecraft.getInstance();
		sectionLabel(g, "FRIENDS  •  combat modules never hit friends", x, y);
		y += 14;
		var friends = Friends.all();
		if (friends.isEmpty()) { Fonts.draw(g, "No friends yet. Add someone nearby below, or middle-click a player.", (int) x + 2, (int) y + 2, DIM); y += 20; }
		for (String f : friends) {
			float h = 28;
			float hov = anim("fr:" + f, over(x, y, w, h) && inClip(), 16);
			card(g, x, y, w, h, 9, hov, 0);
			Mesh.begin(g).circle(x + 16, y + 14, 8, Mesh.alpha(Theme.c1(), 0.75f)).end(g);
			Fonts.center(g, f.substring(0, 1).toUpperCase(), (int) (x + 16), (int) (y + 10), 0xFFFFFFFF);
			Fonts.draw(g, f, (int) (x + 32), (int) (y + 10), TEXT);
			String lbl = hov > 0.5f ? "Click to remove" : "FRIEND";
			Fonts.draw(g, lbl, (int) (x + w - 12 - Fonts.width(lbl)), (int) (y + 10), Mesh.lerp(Theme.c1(), 0xFFFF6B5E, hov));
			hit(x, y, w, h, (b, cx, cy) -> Friends.remove(f));
			y += h + 5;
		}
		y += 6;
		sectionLabel(g, "NEARBY PLAYERS", x, y);
		y += 14;
		int shown = 0;
		if (mc.level != null) {
			for (var pl : mc.level.players()) {
				String n = pl.getName().getString();
				if (pl == mc.player || Friends.is(n) || shown >= 8) continue;
				float h = 28;
				float hov = anim("np:" + n, over(x, y, w, h) && inClip(), 16);
				card(g, x, y, w, h, 9, hov, 0);
				Fonts.draw(g, n, (int) (x + 12), (int) (y + 10), TEXT);
				Fonts.draw(g, "+ ADD", (int) (x + w - 12 - Fonts.width("+ ADD")), (int) (y + 10), Theme.c1());
				hit(x, y, w, h, (b, cx, cy) -> { Friends.add(n); click(1.4f); });
				y += h + 5; shown++;
			}
		}
		if (shown == 0) { Fonts.draw(g, "Nobody else is around.", (int) x + 2, (int) y + 2, DIM); y += 20; }

		y += 8;
		sectionLabel(g, "HOST WORLD  •  share your singleplayer world on your network", x, y);
		y += 14;
		float hh = rowsHeight(HostWorld.LIST) + 12;
		card(g, x, y, w, hh, 11, 0, 0);
		float ry = y + 6;
		for (Setting s : HostWorld.LIST) ry += drawSetting(g, s, x + 12, ry, w - 24);
		y += hh + 12;

		sectionLabel(g, "LINKS  •  edit them in config/brickclient.json", x, y);
		y += 14;
		for (Map.Entry<String, String> e : BrickConfig.social.entrySet()) {
			float h = 36;
			String v = e.getValue();
			boolean set = !v.isEmpty();
			float hov = anim("ln:" + e.getKey(), set && over(x, y, w, h) && inClip(), 16);
			card(g, x, y, w, h, 10, hov, 0);
			Fonts.draw(g, e.getKey(), (int) (x + 12), (int) (y + 7), TEXT);
			Fonts.draw(g, set ? Fonts.trim(v, (int) w - 110) : "not set", (int) (x + 12), (int) (y + 20), set ? Theme.c1() : MUTED);
			if (set) {
				String lbl = System.currentTimeMillis() - flashAt < 1200 && flash.equals(e.getKey()) ? "Copied!" : "Click to copy";
				Fonts.draw(g, lbl, (int) (x + w - 12 - Fonts.width(lbl)), (int) (y + 13), Mesh.lerp(DIM, 0xFFFFFFFF, hov));
				final String key = e.getKey();
				hit(x, y, w, h, (b, cx, cy) -> { mc.keyboardHandler.setClipboard(v); flash = key; flashAt = System.currentTimeMillis(); click(1.5f); });
			}
			y += h + 5;
		}
		return y;
	}

	private float drawConfigs(GuiGraphics g, float x, float y, float w) {
		y = button(g, "Save Current Setup As New Config", x, y, w, 30, () -> BrickConfig.saveProfile(BrickConfig.nextProfileName())) + 8;
		sectionLabel(g, "SAVED  •  click to load, right-click to delete", x, y);
		y += 14;
		var list = BrickConfig.profiles();
		if (list.isEmpty()) { Fonts.draw(g, "No saved configs yet.", (int) x + 2, (int) y + 2, DIM); y += 20; }
		for (String n : list) {
			float h = 32;
			float hv = anim("cfg:" + n, over(x, y, w, h) && inClip(), 16);
			card(g, x, y, w, h, 10, hv, 0);
			Fonts.draw(g, n, (int) (x + 12), (int) (y + 12), TEXT);
			Fonts.draw(g, "LOAD", (int) (x + w - 12 - Fonts.width("LOAD")), (int) (y + 12), Mesh.lerp(Theme.c1(), 0xFFFFFFFF, hv * 0.4f));
			hit(x, y, w, h, (b, cx, cy) -> { if (b == 0) { BrickConfig.loadProfile(n); click(1.3f); } else if (b == 1) BrickConfig.deleteProfile(n); });
			y += h + 5;
		}
		return y;
	}

	/** Accent gradient button with hover bloom. Returns the y below it. */
	private float button(GuiGraphics g, String label, float x, float y, float w, float h, Runnable run) {
		boolean ov = over(x, y, w, h) && inClip();
		float hv = anim("btn:" + label, ov, 16);
		boolean pressed = ov && GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), 0) == GLFW.GLFW_PRESS;
		float pr = anim("btnp:" + label, pressed, 30);
		float s = 1 - pr * 0.02f;
		float bx = x + w * (1 - s) / 2, by = y + h * (1 - s) / 2, bw = w * s, bh = h * s;
		Mesh.additive(g).glow(bx, by, bw, bh, h / 2.6f, 12, Theme.c1(), 0.12f + 0.22f * hv).end(g);
		Mesh m = Mesh.begin(g);
		m.roundRect(bx, by, bw, bh, h / 2.6f, (px0, py0) -> Mesh.lerp(Mesh.alpha(Theme.c1(), 0.55f + 0.25f * hv), Mesh.alpha(Theme.c2(), 0.45f + 0.25f * hv), (px0 - bx) / bw));
		m.stroke(bx, by, bw, bh, h / 2.6f, 1, Mesh.alpha(0xFFFFD2A8, 0.35f + 0.3f * hv));
		m.stroke(bx + 1, by + 1, bw - 2, bh - 2, h / 2.6f - 1, 1, (px0, py0) -> Mesh.alpha(0xFFFFFFFF, Math.max(0, 1 - (py0 - by) / (bh * 0.5f)) * 0.18f));
		m.end(g);
		Fonts.center(g, label, (int) (x + w / 2), (int) (y + h / 2 - 4), 0xFFFFFFFF);
		hit(x, y, w, h, (b, cx, cy) -> { if (b == 0) { run.run(); click(1.2f); } });
		return y + h;
	}

	// ------------------------------------------------------------ setting rows
	private int settingH(Setting s) {
		if (!s.isVisible()) return 0;
		if (s instanceof Num) return 34;
		if (s instanceof Setting.Key) return 26;
		if (s instanceof Action) return 30;
		if (s instanceof Info) return 18;
		return 26;
	}

	private int rowsHeight(List<Setting> list) {
		int h = 0;
		for (Setting s : list) h += settingH(s);
		return h;
	}

	private float drawSetting(GuiGraphics g, Setting s, float x, float y, float w) {
		int rh = settingH(s);
		if (rh == 0) return 0;
		String key = "set:" + System.identityHashCode(s);
		boolean rowOver = over(x - 6, y, w + 12, rh) && inClip();
		float hv = anim(key, rowOver, 16);
		if (hv > 0.01f && !(s instanceof Action) && !(s instanceof Info)) Mesh.begin(g).roundRect(x - 6, y + 1, w + 12, rh - 2, 7, Mesh.alpha(0xFFFFFFFF, 0.03f * hv)).end(g);
		if (s instanceof Bool b) {
			b.anim += ((b.value ? 1 : 0) - b.anim) * (1 - (float) Math.exp(-dt * 16));
			Fonts.draw(g, b.name, (int) x, (int) (y + 9), Mesh.lerp(0xFFD8D3CE, 0xFFFFFFFF, hv));
			Draw.toggle(g, x + w - 26, y + 6, b.anim);
			hit(x, y, w, rh, (bt, cx, cy) -> { if (bt == 0) { b.set(!b.value); click(b.value ? 1.4f : 1f); } });
		} else if (s instanceof Setting.Key k) {
			Fonts.draw(g, "Keybind", (int) x, (int) (y + 9), TEXT);
			boolean listen = listening == k.owner;
			String cur = listen ? "press a key..." : Keys.name(k.owner.bind);
			float la = anim(key + ":l", listen, 14);
			float bw = Fonts.width(cur) + 18, bx = x + w - bw;
			if (la > 0.02f) Mesh.additive(g).glow(bx, y + 4, bw, 18, 9, 8, Theme.c1(), 0.3f * la * (0.7f + 0.3f * (float) Math.sin(time * 8))).end(g);
			Mesh m = Mesh.begin(g);
			m.roundRect(bx, y + 4, bw, 18, 9, Mesh.lerp(0xFF17171B, Mesh.alpha(Theme.c1(), 0.3f), la));
			m.stroke(bx, y + 4, bw, 18, 9, 1, Mesh.lerp(0x20FFFFFF, Theme.c1(), Math.max(la, hv * 0.4f)));
			m.end(g);
			Fonts.center(g, cur, (int) (x + w - bw / 2), (int) (y + 9), 0xFFFFFFFF);
			hit(x, y, w, rh, (bt, cx, cy) -> { if (bt == 0) listening = listen ? null : k.owner; else if (bt == 1) { k.owner.bind = -1; listening = null; BrickConfig.save(); } });
		} else if (s instanceof Num n) {
			Fonts.draw(g, n.name, (int) x, (int) (y + 4), Mesh.lerp(0xFFD8D3CE, 0xFFFFFFFF, hv));
			String v = n.format();
			float vw = Fonts.width(v) + 10;
			Mesh vc = Mesh.begin(g);
			vc.roundRect(x + w - vw, y + 1, vw, 14, 7, Mesh.alpha(Theme.c1(), 0.12f + 0.08f * hv));
			vc.end(g);
			Fonts.draw(g, v, (int) (x + w - vw + 5), (int) (y + 4), Mesh.lerp(Theme.c1(), 0xFFFFFFFF, 0.3f));
			float tx = x + 4, tw = w - 8, ty = y + 23;
			float f = (float) n.fraction();
			float kx = tx + tw * f;
			boolean dragging = active != null && active.drag != null && active.y == y + 15 && active.x == x;
			float ka = anim(key + ":k", rowOver || dragging, 18);
			Mesh m = Mesh.begin(g);
			m.roundRect(x, ty - 1.5f, w, 3, 1.5f, 0xFF222226);
			m.roundRect(x, ty - 1.5f, Math.max(3, kx - x), 3, 1.5f, (px0, py0) -> Mesh.lerp(Theme.c2(), Theme.c1(), (px0 - x) / Math.max(1, kx - x)));
			m.end(g);
			Mesh.additive(g).radial(kx, ty, 10 + 4 * ka, Mesh.alpha(Theme.c1(), 0.35f + 0.25f * ka)).end(g);
			float kr = 3.8f + 1.2f * ka;
			Mesh.begin(g).circle(kx, ty + 0.6f, kr + 0.6f, 0x60000000).circle(kx, ty, kr, 0xFFFFFFFF).circle(kx, ty, kr - 2.2f, Mesh.lerp(0xFFFFFFFF, Theme.c1(), ka)).end(g);
			Drag d = (cx, cy) -> n.setFraction((cx - tx) / (double) tw);
			Hit h = hit(x, y + 15, w, 18, (bt, cx, cy) -> { if (bt == 0) d.on(cx, cy); });
			h.drag = d;
		} else if (s instanceof Mode m) {
			Fonts.draw(g, m.name, (int) x, (int) (y + 9), Mesh.lerp(0xFFD8D3CE, 0xFFFFFFFF, hv));
			String cur = m.get();
			float bw = Math.max(92, Fonts.width(cur) + 44), bx = x + w - bw;
			boolean l = over(bx, y + 4, bw / 2, 18), r = over(bx + bw / 2, y + 4, bw / 2, 18);
			float la = anim(key + ":ml", l, 18), ra = anim(key + ":mr", r, 18);
			Mesh mm = Mesh.begin(g);
			mm.roundRect(bx, y + 4, bw, 18, 9, 0xFF17171B);
			mm.stroke(bx, y + 4, bw, 18, 9, 1, Mesh.lerp(0x20FFFFFF, Mesh.alpha(Theme.c1(), 0.6f), hv * 0.6f));
			chevron(mm, bx + 11 - la, y + 13, -1, Mesh.lerp(0xFF6F6A65, Theme.c1(), la));
			chevron(mm, bx + bw - 11 + ra, y + 13, 1, Mesh.lerp(0xFF6F6A65, Theme.c1(), ra));
			mm.end(g);
			Fonts.center(g, cur, (int) (bx + bw / 2), (int) (y + 9), 0xFFFFFFFF);
			hit(x, y, w, rh, (bt, cx, cy) -> { m.next(bt == 1 ? -1 : (cx < bx + bw / 2.0 ? -1 : 1)); click(1.3f); });
		} else if (s instanceof Action a) {
			button(g, a.name, x, y + 3, w, 23, a.run);
		} else if (s instanceof Info i) {
			String t = i.name + ": " + i.text.get();
			Fonts.draw(g, Fonts.trim(t, (int) w), (int) x, (int) (y + 5), DIM);
		}
		return rh;
	}

	private static void chevron(Mesh m, float x, float y, int dir, int c) {
		m.line(x + dir * 1.6f, y - 3, x - dir * 1.6f, y, 1.3f, c);
		m.line(x - dir * 1.6f, y, x + dir * 1.6f, y + 3, 1.3f, c);
	}

	// ------------------------------------------------------------------ popup
	private void drawPopup(GuiGraphics g) {
		popOpen = Math.min(1, popOpen + dt / 0.18f);
		float e = Draw.ease(popOpen);
		float w = 260;
		float bodyH = rowsHeight(popup.settings);
		float maxBody = Math.max(60, Math.min(bodyH, Math.min(280, height - 80)));
		float h = maxBody + 50;
		float x = Math.max(8, Math.min(popX, px + pw - w - 8)), y = Math.max(8, Math.min(popY, py + ph - h - 8));
		popRect[0] = x; popRect[1] = y; popRect[2] = w; popRect[3] = h;

		g.pose().pushMatrix();
		float ccx = x + w / 2, ccy = y + h / 2, sc = 0.94f + 0.06f * e;
		g.pose().translate(ccx, ccy + (1 - e) * 6); g.pose().scale(sc, sc); g.pose().translate(-ccx, -ccy);

		Mesh.begin(g).glow(x, y + 5, w, h, 14, 22, 0xFF000000, 0.6f * e).end(g);
		Mesh.additive(g).glow(x, y, w, h, 14, 24, Theme.c1(), 0.22f * e).end(g);
		Mesh m = Mesh.begin(g);
		m.roundRectV(x, y, w, h, 14, Mesh.alpha(0xFF131316, e), Mesh.alpha(0xFF0A0A0C, e));
		m.stroke(x, y, w, h, 14, 1.2f, (sx, sy) -> Mesh.alpha(Mesh.lerp(Theme.c1(), Theme.c2(), (sx - x) / w), 0.9f * e));
		m.end(g);
		hit(x, y, w, h, (b, cx, cy) -> {}); // absorbs clicks on the panel itself

		Fonts.drawBoldScaled(g, popup.name, (int) (x + 14), (int) (y + 12), 0xFFFFFFFF, 1.15f);
		Fonts.draw(g, "Options", (int) (x + w - 14 - Fonts.width("Options")), (int) (y + 14), DIM);
		Mesh.begin(g).gradH(x + 14, y + 33, 40, 1.2f, Theme.c1(), Mesh.alpha(Theme.c2(), 0.1f)).rect(x + 54, y + 33, w - 68, 1, LINE).end(g);

		float bx = x + 14, by = y + 42, bw = w - 28 - (bodyH > maxBody ? 8 : 0);
		popScroll = Math.max(0, Math.min(Math.max(0, bodyH - maxBody), popScroll));
		clip = new float[]{x + 6, by, x + w - 6, by + maxBody};
		g.enableScissor((int) clip[0], (int) clip[1], (int) clip[2], (int) clip[3]);
		float ry = by - popScroll;
		for (Setting s : popup.settings) ry += drawSetting(g, s, bx, ry, bw);
		g.disableScissor();
		clip = null;

		if (bodyH > maxBody) {
			float th = Math.max(20, maxBody * maxBody / bodyH);
			float ty = by + (maxBody - th) * (popScroll / (bodyH - maxBody));
			Mesh sb = Mesh.begin(g);
			sb.roundRect(x + w - 11, by, 3, maxBody, 1.5f, 0x12FFFFFF);
			sb.roundRectV(x + w - 11, ty, 3, th, 1.5f, Theme.c1(), Theme.c2());
			sb.end(g);
		}
		g.pose().popMatrix();
	}

	private void drawTip(GuiGraphics g) {
		if (tipText == null || tipText.isEmpty()) return;
		float tw = Fonts.width(tipText) + 16;
		float tx = Math.min(tipX + 4, px + pw - tw - 6), ty = tipY + 14;
		float a = anim("tip:" + tipText, true, 20);
		Mesh.begin(g).glow(tx, ty + 2, tw, 18, 8, 10, 0xFF000000, 0.5f).end(g);
		Mesh.additive(g).glow(tx, ty, tw, 18, 8, 8, Theme.c1(), 0.15f).end(g);
		Mesh m = Mesh.begin(g);
		m.roundRect(tx, ty, tw, 18, 8, Mesh.alpha(0xFF111114, 0.97f * a));
		m.stroke(tx, ty, tw, 18, 8, 1, Mesh.alpha(Theme.c1(), 0.6f * a));
		m.end(g);
		Fonts.draw(g, tipText, (int) (tx + 8), (int) (ty + 5), TEXT);
	}

	// ------------------------------------------------------------------ input
	private double tmx(double mx) { float cx = px + pw / 2; return (mx - cx - sox) / (scale * fit) + cx; }
	private double tmy(double my) { float cy = py + ph / 2; return (my - cy - soy) / (scale * fit) + cy; }

	private boolean introBlocking() { return intro != null && !intro.isBound(); }

	@Override
	public boolean mouseClicked(MouseButtonEvent ev, boolean dbl) {
		if (introBlocking()) { intro.skip(); return true; }
		double mx = tmx(ev.x()), my = tmy(ev.y());
		int b = ev.button();
		searchFocus = false;
		if (popup != null && !Draw.in(mx, my, popRect[0], popRect[1], popRect[2], popRect[3])) {
			popup = null;
			return true;
		}
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (!h.contains(mx, my)) continue;
			if (h.click != null) h.click.on(b, mx, my);
			if (h.drag != null && b == 0) active = h;
			return true;
		}
		return super.mouseClicked(ev, dbl);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent ev, double dx, double dy) {
		if (active != null && active.drag != null) { active.drag.on(tmx(ev.x()), tmy(ev.y())); return true; }
		return super.mouseDragged(ev, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent ev) {
		if (active != null) { active = null; BrickConfig.save(); }
		return super.mouseReleased(ev);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (introBlocking()) return true;
		mx = tmx(mx); my = tmy(my);
		if (popup != null && Draw.in(mx, my, popRect[0], popRect[1], popRect[2], popRect[3])) {
			popScroll -= (float) (sy * 24);
			return true;
		}
		scrollTarget[page.ordinal()] -= (float) (sy * 30);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent ev) {
		if (introBlocking()) { intro.skip(); return true; }
		if (listening != null) {
			int k = ev.key();
			listening.bind = (k == GLFW.GLFW_KEY_ESCAPE || k == GLFW.GLFW_KEY_BACKSPACE) ? -1 : k;
			listening = null; BrickConfig.save();
			return true;
		}
		if (ev.key() == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			if (System.currentTimeMillis() - openedAt > 500) onClose();
			return true;
		}
		if (searchFocus) {
			int k = ev.key();
			if (k == GLFW.GLFW_KEY_BACKSPACE) { if (!search.isEmpty()) search = search.substring(0, search.length() - 1); }
			else if (k == GLFW.GLFW_KEY_ESCAPE) { search = ""; searchFocus = false; }
			else if (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER) searchFocus = false;
			return true;
		}
		if (ev.key() == GLFW.GLFW_KEY_ESCAPE && popup != null) { popup = null; return true; }
		if (ev.key() == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
		return super.keyPressed(ev);
	}

	@Override
	public boolean charTyped(CharacterEvent ev) {
		if (searchFocus && ev.codepoint() >= 32 && search.length() < 24) { search += new String(Character.toChars(ev.codepoint())); return true; }
		return super.charTyped(ev);
	}

	@Override
	public void onClose() {
		BrickConfig.save();
		if (introBlocking()) { BrickIntro.played = true; super.onClose(); return; }
		if (closeT < 0) closeT = 0;
	}
}
