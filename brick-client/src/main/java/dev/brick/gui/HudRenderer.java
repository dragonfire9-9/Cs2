package dev.brick.gui;

import dev.brick.module.Module;
import dev.brick.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;

public final class HudRenderer {
	private HudRenderer() {}

	public static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui || mc.player == null) return;
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		for (Module m : new ArrayList<>(ModuleManager.ALL)) {
			if (!m.enabled) continue;
			try { m.renderHud(g, w, h); } catch (Exception ex) { System.err.println("[BrickClient] hud " + m.name + ": " + ex); }
		}
	}
}
