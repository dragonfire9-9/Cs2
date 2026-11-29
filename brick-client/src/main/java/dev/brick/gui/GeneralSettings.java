package dev.brick.gui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.brick.module.ModuleManager;
import dev.brick.setting.Setting;
import dev.brick.setting.Setting.*;

import java.util.List;

public final class GeneralSettings {
	public static final Bool REPLACE_TITLE = new Bool("Replace Title Screen", true);
	public static final Bool INTRO = new Bool("Opening Animation", true);
	public static final Action REPLAY = new Action("Replay Opening Animation", () -> {
		dev.brick.gui.intro.BrickIntro.played = false;
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.level != null) mc.setScreen(new ClickGui());
	});
	public static final Bool SHOW_BETA = new Bool("Show Beta Tag", true);
	public static final Num OPACITY = new Num("Menu Opacity", 0.5, 1, 0.02, 0.92, "");
	public static final Info KEY = new Info("Menu Key", () -> "Right Shift");
	public static final Action RESET = new Action("Disable All Modules", ModuleManager::disableAll);
	public static final List<Setting> LIST = List.of(INTRO, REPLAY, REPLACE_TITLE, SHOW_BETA, OPACITY, KEY, RESET);

	private GeneralSettings() {}

	public static JsonObject save() {
		JsonObject o = new JsonObject();
		for (Setting s : LIST) { JsonElement e = s.save(); if (e != null) o.add(s.name, e); }
		return o;
	}

	public static void load(JsonObject o) {
		for (Setting s : LIST) if (o.has(s.name)) { try { s.load(o.get(s.name)); } catch (Exception ignored) {} }
	}
}
