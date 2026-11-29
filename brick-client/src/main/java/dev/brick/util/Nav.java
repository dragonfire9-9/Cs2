package dev.brick.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Very small walking helper for the bots: turns toward a point, holds forward, jumps over 1-block steps. No pathfinding. */
public final class Nav {
	private Nav() {}

	public static void walkTo(LocalPlayer p, Vec3 target, boolean sprint) {
		Minecraft mc = Minecraft.getInstance();
		float want = Rot.yawTo(p.position(), target);
		float diff = Mth.wrapDegrees(want - p.getYRot());
		p.setYRot(p.getYRot() + Mth.clamp(diff, -40f, 40f));
		mc.options.keyUp.setDown(true);
		mc.options.keyDown.setDown(false);
		mc.options.keySprint.setDown(sprint);
		mc.options.keyJump.setDown((p.horizontalCollision && p.onGround()) || (target.y - p.getY() > 0.6 && p.onGround()));
	}

	public static void stop() {
		Minecraft mc = Minecraft.getInstance();
		mc.options.keyUp.setDown(false); mc.options.keyDown.setDown(false);
		mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false);
		mc.options.keyJump.setDown(false); mc.options.keySprint.setDown(false);
	}
}
