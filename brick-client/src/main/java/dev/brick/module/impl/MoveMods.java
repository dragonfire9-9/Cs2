package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import net.minecraft.client.Minecraft;

public final class MoveMods {
	private MoveMods() {}

	public static class AutoSprint extends Module {
		final Bool notSneaking = add(new Bool("Not While Sneaking", true));
		final Bool notUsing = add(new Bool("Not While Using Item", true));

		public AutoSprint() { super("Auto Sprint", "Holds sprint while you walk forward", Category.MOVEMENT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.screen != null) return;
			boolean go = mc.options.keyUp.isDown()
				&& !(notSneaking.value && mc.player.isShiftKeyDown())
				&& !(notUsing.value && mc.player.isUsingItem());
			if (go) mc.options.keySprint.setDown(true);
		}
	}

	public static class AutoJumpReset extends Module {
		private int release;

		public AutoJumpReset() { super("Auto Jump Reset", "Jumps when you get hit to reduce knockback", Category.MOVEMENT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null) return;
			if (release > 0 && --release == 0) mc.options.keyJump.setDown(false);
			if (mc.player.hurtTime == 9 && mc.player.onGround()) { mc.options.keyJump.setDown(true); release = 2; }
		}
	}
}
