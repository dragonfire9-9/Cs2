package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import net.minecraft.client.Minecraft;

public class Zoom extends Module {
	final Num fov = add(new Num("Zoom FOV", 30, 90, 1, 40, ""));
	private int original = -1;

	public Zoom() { super("Zoom", "Narrows your field of view", Category.VISUALS); }

	@Override public void onTick(Minecraft mc) {
		if (original < 0) original = mc.options.fov().get();
		if (mc.options.fov().get() != fov.i()) mc.options.fov().set(fov.i());
	}

	@Override public void onDisable() {
		if (original >= 0) mc().options.fov().set(original);
		original = -1;
	}
}
