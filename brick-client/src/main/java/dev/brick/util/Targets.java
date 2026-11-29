package dev.brick.util;

import dev.brick.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

public final class Targets {
	private Targets() {}

	public static boolean isBot(Player p) {
		var ab = ModuleManager.ANTI_BOT;
		if (ab == null || !ab.enabled) return false;
		var con = Minecraft.getInstance().getConnection();
		return con != null && con.getPlayerInfo(p.getUUID()) == null;
	}

	public static boolean valid(LocalPlayer self, Entity e, boolean players, boolean hostile, boolean passive, boolean invisible) {
		if (!(e instanceof LivingEntity le) || e == self || !le.isAlive() || e.isSpectator()) return false;
		if (le.isInvisible() && !invisible) return false;
		if (e instanceof Player pl) {
			if (!players || Friends.is(pl.getName().getString()) || isBot(pl)) return false;
			return true;
		}
		if (e instanceof Enemy) return hostile;
		return passive;
	}

	public static LivingEntity best(double range, float fov, boolean walls, boolean lowestHealth,
	                                boolean players, boolean hostile, boolean passive, boolean invisible) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return null;
		LivingEntity best = null; double bestScore = Double.MAX_VALUE;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!valid(p, e, players, hostile, passive, invisible)) continue;
			double d = p.distanceTo(e);
			if (d > range) continue;
			if (!walls && !p.hasLineOfSight(e)) continue;
			if (fov < 360f && Math.abs(Rot.yawDiff(p, e.getBoundingBox().getCenter())) > fov / 2f) continue;
			LivingEntity le = (LivingEntity) e;
			double score = lowestHealth ? le.getHealth() : d;
			if (score < bestScore) { bestScore = score; best = le; }
		}
		return best;
	}
}
