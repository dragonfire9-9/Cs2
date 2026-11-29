package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public class Fullbright extends Module {
	private boolean added;

	public Fullbright() { super("Fullbright", "Client-side night vision", Category.VISUALS); }

	@Override public void onTick(Minecraft mc) {
		if (mc.player == null) return;
		if (!mc.player.hasEffect(MobEffects.NIGHT_VISION)) {
			mc.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1_000_000, 0, false, false, false));
			added = true;
		}
	}

	@Override public void onDisable() {
		Minecraft mc = mc();
		if (added && mc.player != null) mc.player.removeEffect(MobEffects.NIGHT_VISION);
		added = false;
	}
}
