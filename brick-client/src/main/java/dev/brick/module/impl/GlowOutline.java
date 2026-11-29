package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class GlowOutline extends Module {
	final Bool players = add(new Bool("Players", true));
	final Bool mobs = add(new Bool("Mobs", false));
	final Num range = add(new Num("Range", 8, 128, 4, 64, " blocks"));

	public GlowOutline() { super("Glow Outline", "Draws the glow outline on entities", Category.VISUALS); }

	@Override public void onTick(Minecraft mc) {
		if (mc.level == null || mc.player == null) return;
		double r2 = range.value * range.value;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e == mc.player || !(e instanceof LivingEntity)) continue;
			boolean want = (e instanceof Player ? players.value : mobs.value) && e.distanceToSqr(mc.player) <= r2;
			e.setGlowingTag(want);
		}
	}

	@Override public void onDisable() {
		Minecraft mc = mc();
		if (mc.level == null) return;
		for (Entity e : mc.level.entitiesForRendering()) e.setGlowingTag(false);
	}
}
