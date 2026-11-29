package dev.brick.module.impl;

import dev.brick.module.ActionModule;
import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public final class CombatMods {
	private CombatMods() {}

	// ------------------------------------------------------------ Kill Aura
	public static class KillAura extends Module {
		final Num range = add(new Num("Range", 2, 6, 0.1, 3.4, ""));
		final Bool cooldown = add(new Bool("Respect Cooldown", true));
		final Num cps = add(new Num("CPS", 1, 20, 1, 10, "")).showIf(() -> !cooldown.value);
		final Num fov = add(new Num("FOV", 30, 360, 5, 180, "\u00b0"));
		final Mode rotation = add(new Mode("Rotation", "Smooth", "Smooth", "Snap", "None"));
		final Num speed = add(new Num("Turn Speed", 5, 90, 5, 35, "\u00b0")).showIf(() -> rotation.get().equals("Smooth"));
		final Mode priority = add(new Mode("Priority", "Closest", "Closest", "Lowest Health"));
		final Bool players = add(new Bool("Players", true));
		final Bool hostile = add(new Bool("Hostile Mobs", true));
		final Bool passive = add(new Bool("Passive Mobs", false));
		final Bool invisible = add(new Bool("Invisible Targets", false));
		final Bool walls = add(new Bool("Through Walls", false));
		private long next;

		public KillAura() { super("Kill Aura", "Attacks nearby targets automatically", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null || mc.screen != null) return;
			LivingEntity t = Targets.best(range.value, fov.f(), walls.value, priority.get().equals("Lowest Health"),
				players.value, hostile.value, passive.value, invisible.value);
			if (t == null) return;
			Vec3 aim = t.getBoundingBox().getCenter();
			switch (rotation.get()) {
				case "Snap" -> Rot.snap(p, aim);
				case "Smooth" -> Rot.smooth(p, aim, speed.f(), true);
				default -> {}
			}
			if (!rotation.get().equals("None") && Math.abs(Rot.yawDiff(p, aim)) > 25f) return;
			long now = System.currentTimeMillis();
			if (cooldown.value) { if (p.getAttackStrengthScale(0f) < 0.95f) return; }
			else { if (now < next) return; next = now + (long) (1000.0 / cps.value) + ThreadLocalRandom.current().nextInt(0, 40); }
			mc.gameMode.attack(p, t);
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	// ------------------------------------------------------------ Aim Assist
	public static class AimAssist extends Module {
		final Num range = add(new Num("Range", 2, 8, 0.5, 5, ""));
		final Num fov = add(new Num("FOV", 20, 180, 5, 70, "\u00b0"));
		final Num speed = add(new Num("Speed", 1, 30, 1, 8, "\u00b0"));
		final Bool vertical = add(new Bool("Vertical", true));
		final Bool onlyAttacking = add(new Bool("Only While Attacking", true));
		final Bool players = add(new Bool("Players", true));
		final Bool hostile = add(new Bool("Hostile Mobs", false));
		final Bool walls = add(new Bool("Through Walls", false));

		public AimAssist() { super("Aim Assist", "Smoothly helps your aim onto nearby targets", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			if (onlyAttacking.value && !mc.options.keyAttack.isDown()) return;
			LivingEntity t = Targets.best(range.value, fov.f() * 2, walls.value, false, players.value, hostile.value, false, false);
			if (t == null) return;
			Rot.smooth(p, t.getBoundingBox().getCenter(), speed.f() * (0.6f + ThreadLocalRandom.current().nextFloat() * 0.8f), vertical.value);
		}
	}

	// ------------------------------------------------------------ Auto Clicker
	public static class AutoClicker extends Module {
		final Num min = add(new Num("Min CPS", 1, 20, 1, 8, ""));
		final Num max = add(new Num("Max CPS", 1, 20, 1, 12, ""));
		final Bool cooldown = add(new Bool("Respect Cooldown", false));
		private long next;

		public AutoClicker() { super("Auto Clicker", "Clicks for you while you hold attack", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null || mc.screen != null || !mc.options.keyAttack.isDown()) return;
			if (!(mc.hitResult instanceof EntityHitResult hit)) return;
			long now = System.currentTimeMillis();
			if (now < next) return;
			if (cooldown.value && p.getAttackStrengthScale(0f) < 0.9f) return;
			int lo = Math.min(min.i(), max.i()), hi = Math.max(min.i(), max.i());
			double cps = ThreadLocalRandom.current().nextDouble(lo, hi + 0.99);
			next = now + (long) (1000.0 / cps);
			mc.gameMode.attack(p, hit.getEntity());
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	// ------------------------------------------------------------ Criticals
	public static class Criticals extends Module {
		final Mode mode = add(new Mode("Mode", "Packet", "Packet", "Mini Jump"));

		public Criticals() { super("Criticals", "Turns your hits into critical hits", Category.COMBAT); }

		@Override public void onAttack(Entity target) {
			LocalPlayer p = mc().player;
			if (p == null || !p.onGround() || p.isInWater() || p.onClimbable()) return;
			if (mode.get().equals("Packet")) {
				Packets.pos(p.getX(), p.getY() + 0.0625, p.getZ(), false);
				Packets.pos(p.getX(), p.getY(), p.getZ(), false);
			} else {
				Vec3 v = p.getDeltaMovement();
				p.setDeltaMovement(v.x, 0.1, v.z);
			}
		}
	}

	// ------------------------------------------------------------ Velocity
	public static class Velocity extends Module {
		final Num horizontal = add(new Num("Horizontal", 0, 100, 5, 0, "%"));
		final Num vertical = add(new Num("Vertical", 0, 100, 5, 100, "%"));
		private int lastHurt;

		public Velocity() { super("Velocity", "Reduces the knockback you take", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null) return;
			if (p.hurtTime > 0 && lastHurt == 0) {
				Vec3 v = p.getDeltaMovement();
				p.setDeltaMovement(v.x * horizontal.value / 100.0, v.y * vertical.value / 100.0, v.z * horizontal.value / 100.0);
			}
			lastHurt = p.hurtTime;
		}
	}

	// ------------------------------------------------------------ Auto W Tap
	public static class AutoWTap extends Module {
		final Num delay = add(new Num("Re-sprint Delay", 1, 4, 1, 1, " ticks"));
		private int resprint;

		public AutoWTap() { super("Auto W Tap", "Resets sprint on hit for extra knockback", Category.COMBAT); }

		@Override public void onAttack(Entity target) {
			LocalPlayer p = mc().player;
			if (p != null && p.isSprinting()) { p.setSprinting(false); resprint = delay.i(); }
		}

		@Override public void onTick(Minecraft mc) {
			if (resprint > 0 && --resprint == 0 && mc.player != null && mc.options.keyUp.isDown()) mc.player.setSprinting(true);
		}
	}

	// ------------------------------------------------------------ HitBox / Static HitBoxes
	public static class HitBox extends Module {
		final Num expand = add(new Num("Expand", 0, 1.0, 0.05, 0.3, ""));
		final Bool playersOnly = add(new Bool("Players Only", true));

		public HitBox() { super("HitBox", "Enlarges enemy hitboxes (client-side targeting)", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null || mc.player == null) return;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e == mc.player || !(e instanceof LivingEntity)) continue;
				if (playersOnly.value && !(e instanceof Player)) continue;
				e.setBoundingBox(e.getDimensions(e.getPose()).makeBoundingBox(e.position()).inflate(expand.value, 0, expand.value));
			}
		}

		@Override public void onDisable() { reset(mc()); }

		static void reset(Minecraft mc) {
			if (mc.level == null) return;
			for (Entity e : mc.level.entitiesForRendering())
				if (e != mc.player) e.setBoundingBox(e.getDimensions(e.getPose()).makeBoundingBox(e.position()));
		}
	}

	public static class StaticHitBoxes extends Module {
		public StaticHitBoxes() { super("Static HitBoxes", "Keeps hitboxes full size even when players sneak or crawl", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null || mc.player == null) return;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e == mc.player || !(e instanceof Player)) continue;
				e.setBoundingBox(e.getDimensions(Pose.STANDING).makeBoundingBox(e.position()));
			}
		}

		@Override public void onDisable() { HitBox.reset(mc()); }
	}

	// ------------------------------------------------------------ Mace Swap
	public static class MaceSwap extends Module {
		final Num minFall = add(new Num("Min Fall Distance", 1, 10, 0.5, 2.5, " blocks"));
		final Bool swapBack = add(new Bool("Swap Back", true));
		private int back = -1, wait;

		public MaceSwap() { super("Mace Swap", "Swaps to your mace when you attack while falling", Category.COMBAT); }

		@Override public void onAttack(Entity target) {
			LocalPlayer p = mc().player;
			if (p == null || p.fallDistance < minFall.value) return;
			int s = Inv.findHotbar(st -> st.is(Items.MACE));
			if (s < 0 || s == Inv.selected()) return;
			if (swapBack.value) { back = Inv.selected(); wait = 2; }
			Inv.select(s);
		}

		@Override public void onTick(Minecraft mc) {
			if (back >= 0 && --wait <= 0) { Inv.select(back); back = -1; }
		}
	}

	// ------------------------------------------------------------ Elytra Swap
	public static class ElytraSwap extends ActionModule {
		public ElytraSwap() { super("Elytra Swap", "Swaps between your chestplate and elytra", Category.COMBAT); }

		@Override protected void run(Minecraft mc) {
			LocalPlayer p = mc.player;
			boolean wearingElytra = p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
			int idx = Inv.findInv(s -> wearingElytra ? (Inv.equipSlot(s) == EquipmentSlot.CHEST && !s.is(Items.ELYTRA)) : s.is(Items.ELYTRA));
			if (idx < 0) { Notify.chat(wearingElytra ? "No chestplate found." : "No elytra found."); return; }
			Inv.swapOwn(Inv.menuSlot(idx), 6);
		}
	}

	// ------------------------------------------------------------ Auto Gapple
	public static class AutoGapple extends Module {
		final Num health = add(new Num("Health Below", 2, 19, 1, 10, " HP"));
		final Num cooldown = add(new Num("Cooldown", 0, 60, 1, 20, " ticks"));
		private int prev = -1, ticks, cool;

		public AutoGapple() { super("Auto Gapple", "Eats golden apples when you're low", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			if (cool > 0) cool--;
			if (prev >= 0) {
				mc.options.keyUse.setDown(true);
				if (++ticks > 45 || (ticks > 3 && !p.isUsingItem())) { mc.options.keyUse.setDown(false); Inv.select(prev); prev = -1; cool = cooldown.i(); }
				return;
			}
			if (cool == 0 && p.getHealth() <= health.value) {
				int s = Inv.findHotbar(st -> st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE));
				if (s >= 0) { prev = Inv.selected(); Inv.select(s); ticks = 0; }
			}
		}

		@Override public void onDisable() { if (prev >= 0) { mc().options.keyUse.setDown(false); Inv.select(prev); prev = -1; } }
	}

	// ------------------------------------------------------------ Auto Pot
	public static class AutoPot extends Module {
		final Num health = add(new Num("Health Below", 2, 19, 1, 8, " HP"));
		final Num cooldown = add(new Num("Cooldown", 5, 80, 1, 25, " ticks"));
		private int step = -1, prev, cool; private float oldPitch;

		public AutoPot() { super("Auto Pot", "Throws healing potions at your feet when low", Category.COMBAT); }

		static boolean healing(ItemStack s) {
			if (!s.is(Items.SPLASH_POTION)) return false;
			PotionContents c = s.get(DataComponents.POTION_CONTENTS);
			return c != null && (c.is(Potions.HEALING) || c.is(Potions.STRONG_HEALING));
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null || mc.gameMode == null) return;
			if (cool > 0) cool--;
			if (step == 0) { step = 1; return; }
			if (step == 1) {
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				step = 2; return;
			}
			if (step == 2) { p.setXRot(oldPitch); Inv.select(prev); step = -1; cool = cooldown.i(); return; }
			if (cool == 0 && p.getHealth() <= health.value) {
				int s = Inv.findHotbar(AutoPot::healing);
				if (s < 0) return;
				prev = Inv.selected(); Inv.select(s);
				oldPitch = p.getXRot(); p.setXRot(90f);
				step = 0;
			}
		}
	}

	// ------------------------------------------------------------ Auto Shield
	public static class AutoShield extends Module {
		final Num range = add(new Num("Trigger Range", 2, 8, 0.5, 4, " blocks"));
		final Bool players = add(new Bool("Players", true));
		final Bool hostile = add(new Bool("Hostile Mobs", true));
		private boolean held;

		public AutoShield() { super("Auto Shield", "Blocks with your shield when enemies are close", Category.COMBAT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			boolean has = p.getOffhandItem().is(Items.SHIELD) || p.getMainHandItem().is(Items.SHIELD);
			boolean near = has && Targets.best(range.value, 360f, true, false, players.value, hostile.value, false, false) != null;
			if (near) { mc.options.keyUse.setDown(true); held = true; }
			else if (held) { mc.options.keyUse.setDown(false); held = false; }
		}

		@Override public void onDisable() { if (held) { mc().options.keyUse.setDown(false); held = false; } }
	}

	// ------------------------------------------------------------ Auto Hit Crystal
	public static class AutoHitCrystal extends Module {
		final Num delay = add(new Num("Step Delay", 0, 6, 1, 1, " ticks"));
		final Bool swapBack = add(new Bool("Swap Back", true));
		private int step = -1, wait, prev; private BlockPos obsidian;

		public AutoHitCrystal() { super("Auto Hit Crystal", "Right-click obsidian: places a crystal on it and hits it", Category.COMBAT); }

		@Override public void onUseBlock(BlockHitResult hit) {
			LocalPlayer p = mc().player;
			if (p == null || step >= 0 || !p.getMainHandItem().is(Items.OBSIDIAN)) return;
			if (Inv.findHotbar(s -> s.is(Items.END_CRYSTAL)) < 0) return;
			obsidian = hit.getBlockPos().relative(hit.getDirection());
			prev = Inv.selected(); step = 0; wait = Math.max(1, delay.i());
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null || mc.level == null || step < 0) return;
			if (--wait > 0) return;
			if (step == 0) {
				int s = Inv.findHotbar(st -> st.is(Items.END_CRYSTAL));
				if (s < 0) { step = -1; return; }
				Inv.select(s);
				BlockHitResult h = new BlockHitResult(Vec3.atCenterOf(obsidian).add(0, 0.5, 0), Direction.UP, obsidian, false);
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
				step = 1; wait = Math.max(1, delay.i());
			} else if (step == 1) {
				Entity c = null; double bd = 16;
				for (Entity e : mc.level.entitiesForRendering()) {
					if (e.getType() != EntityType.END_CRYSTAL) continue;
					double d = e.distanceToSqr(Vec3.atCenterOf(obsidian.above()));
					if (d < bd) { bd = d; c = e; }
				}
				if (c != null && p.distanceTo(c) < 5.5) { mc.gameMode.attack(p, c); p.swing(InteractionHand.MAIN_HAND); }
				if (swapBack.value) Inv.select(prev);
				step = -1;
			}
		}
	}

	// ------------------------------------------------------------ Anchor Macro
	public static class AnchorMacro extends Module {
		final Num charges = add(new Num("Charges", 1, 4, 1, 1, ""));
		final Bool totem = add(new Bool("Detonate With Totem", true));
		final Bool swapBack = add(new Bool("Swap Back", true));
		final Num delay = add(new Num("Step Delay", 0, 6, 1, 1, " ticks"));
		private int step = -1, wait, done, prev; private BlockPos anchor;

		public AnchorMacro() { super("Anchor Macro", "Right-click an anchor: charges and detonates it for you", Category.COMBAT); }

		@Override public void onUseBlock(BlockHitResult hit) {
			LocalPlayer p = mc().player;
			if (p == null || step >= 0 || !p.getMainHandItem().is(Items.RESPAWN_ANCHOR)) return;
			if (Inv.findHotbar(s -> s.is(Items.GLOWSTONE)) < 0) return;
			anchor = hit.getBlockPos().relative(hit.getDirection());
			prev = Inv.selected(); step = 0; done = 0; wait = Math.max(1, delay.i());
		}

		private void useOnAnchor(Minecraft mc, LocalPlayer p) {
			BlockHitResult h = new BlockHitResult(Vec3.atCenterOf(anchor).add(0, 0.5, 0), Direction.UP, anchor, false);
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null || step < 0) return;
			if (--wait > 0) return;
			wait = Math.max(1, delay.i());
			if (step == 0) {
				int g = Inv.findHotbar(s -> s.is(Items.GLOWSTONE));
				if (g < 0) { step = -1; return; }
				Inv.select(g); useOnAnchor(mc, p);
				if (++done >= charges.i()) step = 1;
			} else if (step == 1) {
				int t = totem.value ? Inv.findHotbar(s -> s.is(Items.TOTEM_OF_UNDYING)) : -1;
				if (t >= 0) Inv.select(t);
				else { int any = Inv.findHotbar(s -> !s.is(Items.GLOWSTONE)); if (any >= 0) Inv.select(any); }
				useOnAnchor(mc, p);
				step = 2;
			} else {
				if (swapBack.value) Inv.select(prev);
				step = -1;
			}
		}
	}

	// ------------------------------------------------------------ Attack Charge Bar (HUD)
	public static class AttackChargeBar extends Module {
		final Bool always = add(new Bool("Show When Full", false));

		public AttackChargeBar() { super("Attack Charge Bar", "A thin bar under the crosshair showing your attack charge", Category.COMBAT); }

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			LocalPlayer p = mc().player;
			if (p == null) return;
			float s = Math.min(1f, p.getAttackStrengthScale(0f));
			if (s >= 1f && !always.value) return;
			int bw = 40, x = w / 2 - bw / 2, y = h / 2 + 14;
			Draw.round(g, x, y, bw, 3, 1.5f, 0x80000000);
			Draw.round(g, x, y, Math.max(2, (int) (bw * s)), 3, 1.5f, Theme.c1());
		}
	}
}
