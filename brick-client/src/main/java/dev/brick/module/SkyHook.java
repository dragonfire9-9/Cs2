package dev.brick.module;

import dev.brick.util.ImageManager;

import java.awt.Color;

/** Called by ClientLevelMixin. 'hits' lets the GUI report whether the hook actually fired on this game version. */
public final class SkyHook {
	public static volatile int hits;
	private SkyHook() {}

	public static Integer override(int original) {
		var sky = ModuleManager.CUSTOM_SKY;
		var img = ModuleManager.SKY_IMAGE;
		if (sky != null && sky.enabled) {
			int c = Color.HSBtoRGB(sky.hue.f() / 360f, sky.sat.f(), sky.bri.f());
			return mix(original, c, sky.blend.f());
		}
		if (img != null && img.enabled && img.tint.value && ImageManager.has())
			return mix(original, ImageManager.average(), 0.75f);
		return null;
	}

	private static int mix(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}
}
