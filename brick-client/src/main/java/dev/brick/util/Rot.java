package dev.brick.util;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class Rot {
	private Rot() {}

	public static float yawTo(Vec3 from, Vec3 to) { return (float) Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90f; }
	public static float pitchTo(Vec3 from, Vec3 to) {
		double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
		return (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
	}

	public static float yawDiff(LocalPlayer p, Vec3 to) { return Mth.wrapDegrees(yawTo(p.getEyePosition(), to) - p.getYRot()); }
	public static float pitchDiff(LocalPlayer p, Vec3 to) { return pitchTo(p.getEyePosition(), to) - p.getXRot(); }

	/** Rotates toward the target by at most 'speed' degrees per axis. */
	public static void smooth(LocalPlayer p, Vec3 to, float speed, boolean vertical) {
		float dy = yawDiff(p, to), dp = pitchDiff(p, to);
		p.setYRot(p.getYRot() + Math.max(-speed, Math.min(speed, dy)));
		if (vertical) p.setXRot(Mth.clamp(p.getXRot() + Math.max(-speed, Math.min(speed, dp)), -90f, 90f));
	}

	public static void snap(LocalPlayer p, Vec3 to) {
		p.setYRot(yawTo(p.getEyePosition(), to));
		p.setXRot(Mth.clamp(pitchTo(p.getEyePosition(), to), -90f, 90f));
	}
}
