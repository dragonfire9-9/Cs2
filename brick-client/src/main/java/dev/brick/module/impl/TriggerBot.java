package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.Friends;
import dev.brick.util.Targets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

import java.util.concurrent.ThreadLocalRandom;

public class TriggerBot extends Module {
	final Num charge = add(new Num("Min Charge", 0, 1, 0.05, 0.9, ""));
	final Num delay = add(new Num("Reaction Delay", 0, 500, 10, 60, "ms"));
	final Bool randomize = add(new Bool("Randomize Delay", true));
	final Num jitter = add(new Num("Jitter", 0, 200, 10, 40, "ms")).showIf(() -> randomize.value);
	final Bool players = add(new Bool("Players", true));
	final Bool hostile = add(new Bool("Hostile Mobs", true));
	final Bool passive = add(new Bool("Passive Mobs", false));
	final Bool invisible = add(new Bool("Invisible Targets", false));
	final Bool weaponsOnly = add(new Bool("Weapons Only", false));
	final Bool critsOnly = add(new Bool("Crits Only", false));
	final Bool pauseUse = add(new Bool("Pause While Using Item", true));

	private Entity last;
	private long nextAt;

	public TriggerBot() { super("Trigger Bot", "Attacks when your crosshair is over a valid target", Category.COMBAT); }

	@Override public void onDisable() { last = null; }

	@Override public void onTick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
		if (!(mc.hitResult instanceof EntityHitResult hit)) { last = null; return; }
		Entity e = hit.getEntity();
		if (!valid(p, e)) { last = null; return; }

		long now = System.currentTimeMillis();
		if (e != last) {
			last = e;
			nextAt = now + roll();
		}
		if (now < nextAt) return;
		if (pauseUse.value && p.isUsingItem()) return;
		if (p.getAttackStrengthScale(0f) < charge.f()) return;
		if (weaponsOnly.value) {
			ItemStack s = p.getMainHandItem();
			if (!(s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES))) return;
		}
		if (critsOnly.value && !(p.fallDistance > 0 && !p.onGround() && !p.isInWater() && !p.onClimbable())) return;

		mc.gameMode.attack(p, e);
		p.swing(InteractionHand.MAIN_HAND);
		nextAt = now + (randomize.value ? ThreadLocalRandom.current().nextInt(0, jitter.i() + 1) : 0);
	}

	private long roll() {
		long d = delay.i();
		if (randomize.value && jitter.i() > 0) d += ThreadLocalRandom.current().nextInt(0, jitter.i() + 1);
		return d;
	}

	private boolean valid(LocalPlayer self, Entity e) {
		if (!(e instanceof LivingEntity le) || e == self || !le.isAlive() || e.isSpectator()) return false;
		if (le.isInvisible() && !invisible.value) return false;
		if (e instanceof Player pl) return players.value && !Friends.is(pl.getName().getString()) && !Targets.isBot(pl);
		if (e instanceof Enemy) return hostile.value;
		return passive.value;
	}
}
