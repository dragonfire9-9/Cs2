package dev.brick;

import dev.brick.gui.ClickGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;

/**
 * Development-only screenshot driver. Does nothing unless the BRICK_AUTOTEST environment variable is set,
 * so it never runs for players. Creates a world, opens the GUI, and captures the opening animation.
 */
public final class DevAutoTest {
	private static final String MODE = System.getenv("BRICK_AUTOTEST");
	private static int ticks, state, shot, titleAt = -1;
	private static long t0;
	private static final int[] SHOTS_MS = {150, 500, 900, 1300, 1700, 2100, 2500, 2900, 3300, 3700, 4100, 4400, 4700, 5000, 5300, 5600, 5850, 6100, 6400, 6900, 7600};

	private DevAutoTest() {}

	public static void tick(Minecraft mc) {
		if (MODE == null) return;
		ticks++;
		try {
			switch (state) {
				case 0 -> {
					if (ticks == 5) { GLFW.glfwSetWindowSize(mc.getWindow().handle(), 1280, 720); mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE; }
					if (mc.level == null && mc.screen != null && mc.getOverlay() == null && titleAt < 0) { titleAt = ticks; }
					if (titleAt > 0 && ticks == titleAt + 5) mc.setScreen(new dev.brick.gui.BrickTitleScreen());
					if (titleAt > 0 && ticks == titleAt + 40) grab(mc, "title.png");
					if (MODE.equals("title") && titleAt > 0 && ticks == titleAt + 60) mc.stop();
					if (!MODE.equals("title") && mc.level == null && mc.screen != null && titleAt > 0 && ticks > titleAt + 45 && mc.getOverlay() == null) {
						LevelSettings ls = new LevelSettings("bricktest", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
							new GameRules(WorldDataConfiguration.DEFAULT.enabledFeatures()), WorldDataConfiguration.DEFAULT);
						mc.createWorldOpenFlows().createFreshLevel("bricktest" + System.currentTimeMillis(), ls, new WorldOptions(20261129L, false, false),
							WorldPresets::createNormalWorldDimensions, mc.screen);
						state = 1;
					}
				}
				case 1 -> { if (mc.player != null && mc.level != null && mc.screen == null) { state = 2; ticks = 0; } }
				case 2 -> {
					if (ticks == 2) { mc.player.connection.sendCommand("time set 1000"); mc.player.connection.sendCommand("weather clear"); }
					if (ticks > 5) { mc.player.setXRot(MODE.contains("level") ? 0 : 14); }
					if (ticks > 260) { mc.setScreen(new ClickGui()); t0 = System.currentTimeMillis(); state = 3; }
				}
				case 3 -> {
					long el = System.currentTimeMillis() - t0;
					if (shot < SHOTS_MS.length && el >= SHOTS_MS[shot]) { grab(mc, String.format("intro_%02d_%04dms.png", shot, el)); shot++; }
					if (shot >= SHOTS_MS.length) { state = 4; ticks = 0; }
				}
				case 4 -> { // hover a module card, then open a settings popup
					double gs = mc.getWindow().getGuiScale();
					int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
					float fit = Math.min(1.2f, Math.min((w - 36) / 720f, (h - 36) / 410f));
					double cardX = w / 2.0 + (-360 + 164 + 80) * fit, cardY = h / 2.0 + (-205 + 58 + 20) * fit;
					if (ticks == 2) GLFW.glfwSetCursorPos(mc.getWindow().handle(), cardX * gs, cardY * gs);
					if (ticks == 30) grab(mc, "gui_hover.png");
					if (ticks == 32 && mc.screen != null) mc.screen.mouseClicked(new MouseButtonEvent(cardX, cardY, new MouseButtonInfo(1, 0)), false);
					if (ticks == 60) grab(mc, "gui_popup.png");
					if (ticks == 62 && mc.screen != null) { mc.screen.keyPressed(new net.minecraft.client.input.KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0)); }
					if (ticks == 64 && mc.screen != null) { // click the first module card to toggle it on
						mc.screen.mouseClicked(new MouseButtonEvent(cardX, cardY, new MouseButtonInfo(0, 0)), false);
						mc.screen.mouseClicked(new MouseButtonEvent(cardX + 230 * fit, cardY + 52 * fit, new MouseButtonInfo(0, 0)), false);
					}
					if (ticks == 90) grab(mc, "gui_enabled.png");
					if (ticks == 92) { // open the Settings tab
						double tabX = w / 2.0 + (-360 + 60) * fit, tabY = h / 2.0 + (-205 + 10 + 64 + 7 * 21 + 6 + 11 + 9) * fit;
						mc.screen.mouseClicked(new MouseButtonEvent(tabX, tabY, new MouseButtonInfo(0, 0)), false);
						GLFW.glfwSetCursorPos(mc.getWindow().handle(), (w / 2.0 + 100 * fit) * gs, (h / 2.0 - 120 * fit) * gs);
					}
					if (ticks == 120) grab(mc, "gui_settings.png");
					if (ticks == 122) { // second open: no cinematic, just the spring-in
						mc.setScreen(null);
					}
					if (ticks == 140) mc.setScreen(new ClickGui());
					if (ticks == 143) grab(mc, "reopen_a.png");
					if (ticks == 150) grab(mc, "reopen_b.png");
					if (ticks == 175) { grab(mc, "reopen_c.png"); state = 5; ticks = 0; }
				}
				case 5 -> { if (ticks > 40) mc.stop(); }
			}
		} catch (Exception e) {
			System.err.println("[BrickAutoTest] " + e);
			e.printStackTrace();
		}
	}

	private static void grab(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), 1, c -> System.out.println("[BrickAutoTest] saved " + name));
	}
}
