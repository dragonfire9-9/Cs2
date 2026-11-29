package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

import java.util.concurrent.ThreadLocalRandom;

public class AmbientParticles extends Module {
	final Mode type = add(new Mode("Particle", "End Rod",
		"End Rod", "Snowflake", "Cherry Leaves", "Glow", "Happy Villager", "Soul Fire", "Ash", "Flame"));
	final Num density = add(new Num("Density", 1, 20, 1, 4, "/tick"));
	final Num radius = add(new Num("Radius", 4, 32, 1, 14, " blocks"));
	final Num height = add(new Num("Height", 2, 16, 1, 7, " blocks"));
	final Num drift = add(new Num("Drift Speed", 0, 0.2, 0.01, 0.03, ""));
	final Bool rise = add(new Bool("Rise Instead Of Fall", false));

	public AmbientParticles() { super("Ambient Particles", "Floating particles around you", Category.VISUALS); }

	private ParticleOptions pick() {
		return switch (type.get()) {
			case "Snowflake" -> ParticleTypes.SNOWFLAKE;
			case "Cherry Leaves" -> ParticleTypes.CHERRY_LEAVES;
			case "Glow" -> ParticleTypes.GLOW;
			case "Happy Villager" -> ParticleTypes.HAPPY_VILLAGER;
			case "Soul Fire" -> ParticleTypes.SOUL_FIRE_FLAME;
			case "Ash" -> ParticleTypes.ASH;
			case "Flame" -> ParticleTypes.FLAME;
			default -> ParticleTypes.END_ROD;
		};
	}

	@Override public void onTick(Minecraft mc) {
		if (mc.level == null || mc.player == null) return;
		ThreadLocalRandom r = ThreadLocalRandom.current();
		ParticleOptions p = pick();
		double rad = radius.value, d = drift.value;
		for (int i = 0; i < density.i(); i++) {
			double x = mc.player.getX() + r.nextDouble(-rad, rad);
			double z = mc.player.getZ() + r.nextDouble(-rad, rad);
			double y = mc.player.getY() + r.nextDouble(-2, height.value);
			double vy = (rise.value ? d : -d) * r.nextDouble(0.3, 1);
			mc.level.addParticle(p, x, y, z, r.nextDouble(-d, d), vy, r.nextDouble(-d, d));
		}
	}
}
