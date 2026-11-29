package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.module.SkyHook;
import dev.brick.setting.Setting.*;

public class CustomSky extends Module {
	public final Num hue = add(new Num("Hue", 0, 360, 1, 270, "\u00b0"));
	public final Num sat = add(new Num("Saturation", 0, 1, 0.05, 0.6, ""));
	public final Num bri = add(new Num("Brightness", 0, 1, 0.05, 0.9, ""));
	public final Num blend = add(new Num("Strength", 0, 1, 0.05, 0.85, ""));
	final Info status = add(new Info("Hook",
		() -> SkyHook.hits > 0 ? "Sky hook: active" : "Sky hook: not seen yet (join a world; if it stays idle, 1.21.11 moved this method)"));

	public CustomSky() { super("Custom Sky", "Recolors the sky", Category.VISUALS); }
}
