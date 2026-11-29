package dev.brick.gui;

import dev.brick.module.ModuleManager;
import dev.brick.util.Draw;
import dev.brick.util.Fonts;
import dev.brick.util.ImageManager;
import dev.brick.util.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

public class BrickTitleScreen extends Screen {
	private record Btn(String label, Runnable run) {}
	private List<Btn> buttons = List.of();
	private static final int BW = 220, BH = 24, GAP = 8;

	public BrickTitleScreen() { super(Component.literal("Brick Client")); }

	@Override public boolean shouldCloseOnEsc() { return false; }
	@Override public boolean isPauseScreen() { return false; }

	@Override
	protected void init() {
		Minecraft mc = Minecraft.getInstance();
		buttons = List.of(
			new Btn("Singleplayer", () -> mc.setScreen(new SelectWorldScreen(this))),
			new Btn("Multiplayer", () -> mc.setScreen(new JoinMultiplayerScreen(this))),
			new Btn("Options", () -> mc.setScreen(new OptionsScreen(this, mc.options))),
			new Btn("Quit", mc::stop));
	}

	private float titleScale() { return height < 300 ? 2.6f : 4f; }

	/** Top of the button stack; adapts so title, buttons and footer never overlap on short windows. */
	private int top() {
		int stack = buttons.size() * (BH + GAP);
		int t = height < 300 ? Math.max(height / 2 - 24, 64) : Math.max(height / 2 - 6, 110);
		return Math.max(10 + (int) (11 * titleScale()) + 22, Math.min(t, height - 24 - stack));
	}

	private final java.util.Map<String, float[]> hov = new java.util.HashMap<>();
	private long last;
	private float time;
	private final dev.brick.gui.fx.Fx embers = new dev.brick.gui.fx.Fx();

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		long now = System.nanoTime();
		float dt = last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1e9f);
		last = now; time += dt;
		var sky = ModuleManager.SKY_IMAGE;
		boolean useImg = sky != null && sky.enabled && sky.title.value && ImageManager.has();
		if (useImg) {
			ImageManager.drawCover(g, width, height);
			g.fill(0, 0, width, height, Draw.alpha(0x000000, (int) (sky.dim.value * 255)));
		} else {
			dev.brick.gui.render.Mesh.begin(g).gradV(0, 0, width, height, 0xFF0B0B0D, 0xFF050506).end(g);
			var glow = dev.brick.gui.render.Mesh.additive(g);
			glow.radial(width / 2f, height * 0.28f, width * 0.55f, Draw.alpha(Theme.c1(), (int) (0x30 * (0.85f + 0.15f * Math.sin(time * 1.3f)))));
			glow.radial(width / 2f, height * 1.05f, width * 0.6f, Draw.alpha(Theme.c2(), 0x22));
			glow.end(g);
		}
		if (Math.random() < dt * 12)
			embers.add(dev.brick.gui.fx.Fx.Kind.EMBER, false, Math.random() * width, height + 4, 0, (Math.random() - 0.5) * 10,
				-20 - Math.random() * 30, 0, 4 + (float) Math.random() * 4, 1 + (float) Math.random(), Math.random() < 0.5 ? Theme.c1() : Theme.c2());
		embers.tick(dt);
		embers.render(g, null, 0, 0);

		float scale = titleScale();
		String title = "BRICK CLIENT";
		int tw = (int) (Fonts.widthBold(title) * scale);
		int tx = (width - tw) / 2, ty = Math.max(8, top() - (int) (11 * scale) - (height < 300 ? 22 : 48));
		dev.brick.gui.render.Mesh.additive(g).radial(width / 2f, ty + 18, tw * 0.7f, Draw.alpha(Theme.c1(), 0x40)).end(g);
		Fonts.drawBoldScaled(g, title, tx + 2, ty + 3, 0x80000000, scale);
		Fonts.drawBoldScaled(g, title, tx, ty, 0xFFFFFFFF, scale);
		float lw = tw * 0.5f, lx = width / 2f - lw / 2, ly = ty + 11 * scale + 8;
		var line = dev.brick.gui.render.Mesh.begin(g);
		line.gradH(lx, ly, lw / 2, 2, 0x00000000, Theme.c1()).gradH(lx + lw / 2, ly, lw / 2, 2, Theme.c1(), 0x00000000);
		line.end(g);
		dev.brick.gui.render.Mesh.additive(g).radial(width / 2f, ly + 1, lw * 0.35f, Draw.alpha(Theme.c1(), 0x50)).end(g);

		if (GeneralSettings.SHOW_BETA.value) {
			int bw = Fonts.width("BETA") + 12, bx = tx + tw + 8;
			Draw.glow(g, bx, ty + 2, bw, 15, 7.5f, Theme.c1(), 6, 0.8f);
			Draw.round(g, bx, ty + 2, bw, 15, 7.5f, Draw.alpha(Theme.c1(), 0xE0));
			Fonts.draw(g, "BETA", bx + 6, ty + 5, 0xFFFFFFFF);
		}

		int x = (width - BW) / 2, y = top();
		for (Btn b : buttons) {
			boolean over = Draw.in(mx, my, x, y, BW, BH);
			float[] a = hov.computeIfAbsent(b.label, k -> new float[1]);
			a[0] += ((over ? 1 : 0) - a[0]) * (1 - (float) Math.exp(-dt * 16));
			float h = a[0], lift = h * 1.5f;
			if (h > 0.01f) Draw.glow(g, x, y - lift, BW, BH, BH / 2f, Theme.c1(), 8, 0.8f * h);
			var m = dev.brick.gui.render.Mesh.begin(g);
			m.roundRectV(x, y - lift, BW, BH, BH / 2f, Draw.lerp(0xE0141417, Draw.alpha(Theme.c1(), 0xD0), h), Draw.lerp(0xE00E0E10, Draw.alpha(Theme.c2(), 0xC0), h));
			m.stroke(x, y - lift, BW, BH, BH / 2f, 1.2f, Draw.lerp(Draw.alpha(Theme.c1(), 0x70), 0xA0FFE0C0, h));
			m.end(g);
			Fonts.center(g, b.label, width / 2, (int) (y - lift + 8), 0xFFFFFFFF);
			y += BH + GAP;
		}

		Fonts.draw(g, "Brick Client Beta  \u2022  Minecraft 1.21.11", 8, height - 14, 0x99FFFFFF);
		String hint = "Right Shift opens the menu in-game";
		Fonts.draw(g, hint, width - 8 - Fonts.width(hint), height - 14, 0x99FFFFFF);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent ev, boolean dbl) {
		if (ev.button() == 0) {
			int x = (width - BW) / 2, y = top();
			for (Btn b : buttons) {
				if (Draw.in(ev.x(), ev.y(), x, y, BW, BH)) { b.run.run(); return true; }
				y += BH + GAP;
			}
		}
		return super.mouseClicked(ev, dbl);
	}
}
