package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Autonomous bots: they walk, aim and act on their own while enabled. Press Right Shift and toggle them off to take control back. */
public final class BotMods {
	private BotMods() {}

	// ------------------------------------------------------------ shared helpers
	static void autoTotem(LocalPlayer p) {
		if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
		int i = Inv.findInv(s -> s.is(Items.TOTEM_OF_UNDYING));
		if (i >= 0) Inv.clickOwn(Inv.menuSlot(i), 40, ClickType.SWAP);
	}

	/** Eats a golden apple from the hotbar when health is low. tick() returns true while it is busy eating. */
	static final class Eater {
		int prev = -1, ticks;
		boolean tick(Minecraft mc, double healthBelow) {
			LocalPlayer p = mc.player;
			if (prev >= 0) {
				mc.options.keyUse.setDown(true);
				if (++ticks > 45 || (ticks > 3 && !p.isUsingItem())) { mc.options.keyUse.setDown(false); Inv.select(prev); prev = -1; }
				return true;
			}
			if (healthBelow > 0 && p.getHealth() <= healthBelow && !p.isUsingItem()) {
				int s = Inv.findHotbar(st -> st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE));
				if (s >= 0) { prev = Inv.selected(); Inv.select(s); ticks = 0; return true; }
			}
			return false;
		}
		void reset() { if (prev >= 0) { Minecraft.getInstance().options.keyUse.setDown(false); Inv.select(prev); prev = -1; } }
	}

	static double swordScore(ItemStack s) {
		if (!s.is(ItemTags.SWORDS)) return -1;
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		return id.startsWith("netherite") ? 5 : id.startsWith("diamond") ? 4 : id.startsWith("iron") ? 3 : id.startsWith("stone") ? 2 : id.startsWith("golden") ? 1.5 : 1;
	}

	static LivingEntity keepOrFind(LivingEntity cur, double range, boolean players, boolean hostile) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (cur != null && Targets.valid(p, cur, players, hostile, false, false) && p.distanceTo(cur) <= range * 1.4) return cur;
		return Targets.best(range, 360f, true, false, players, hostile, false, false);
	}

	// ------------------------------------------------------------ Mace PvP Bot
	public static class MacePvpBot extends Module {
		final Num range = add(new Num("Search Range", 8, 64, 2, 32, " blocks"));
		final Bool players = add(new Bool("Target Players", true));
		final Bool hostile = add(new Bool("Target Hostile Mobs", false));
		final Num reach = add(new Num("Attack Reach", 2.5, 4.5, 0.1, 3.0, " blocks"));
		final Bool wind = add(new Bool("Launch With Wind Charges", true));
		final Num minFall = add(new Num("Min Fall Distance", 1.5, 12, 0.5, 3.0, " blocks"));
		final Bool jumpFallback = add(new Bool("Jump If No Wind Charge", true));
		final Bool totem = add(new Bool("Auto Totem", true));
		final Num eatBelow = add(new Num("Eat Gapple Below", 0, 19, 1, 8, " HP"));
		private LivingEntity target; private int cool, launching, tt; private final Eater eater = new Eater();

		public MacePvpBot() { super("Mace PvP Bot", "Hunts a target and smashes it with a mace, no keyboard needed", Category.BOTS); }

		@Override public void onDisable() { Nav.stop(); eater.reset(); target = null; }

		private void smash(Minecraft mc, LocalPlayer p, LivingEntity t) {
			int m = Inv.toHotbar(s -> s.is(Items.MACE));
			if (m >= 0) Inv.select(m);
			if (p.getAttackStrengthScale(0f) < 0.9f) return;
			mc.gameMode.attack(p, t);
			p.swing(InteractionHand.MAIN_HAND);
			cool = Math.max(cool, 12);
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null) return;
			if (mc.screen != null) { Nav.stop(); return; }
			if (cool > 0) cool--;
			if (totem.value && ++tt % 10 == 0) autoTotem(p);
			if (eater.tick(mc, eatBelow.value)) { Nav.stop(); return; }

			target = keepOrFind(target, range.value, players.value, hostile.value);
			if (target == null) { Nav.stop(); return; }
			Vec3 aim = target.getBoundingBox().getCenter();
			double dist = p.distanceTo(target);
			double horiz = Math.hypot(target.getX() - p.getX(), target.getZ() - p.getZ());

			if (!p.onGround() && !p.isInWater()) {
				Rot.smooth(p, aim, 60f, true);
				mc.options.keyUp.setDown(horiz > 1.0);
				if (launching > 0 && --launching == 0) {
					mc.options.keyJump.setDown(false);
					MiscMods.throwItem(mc, s -> s.is(Items.WIND_CHARGE), 90f);
				}
				if (p.getDeltaMovement().y < 0 && p.fallDistance >= minFall.value && dist <= reach.value) smash(mc, p, target);
				return;
			}

			mc.options.keyJump.setDown(false);
			if (horiz > reach.value + 1.0) { Nav.walkTo(p, target.position(), true); return; }
			mc.options.keyUp.setDown(false); mc.options.keySprint.setDown(false);
			Rot.smooth(p, aim, 60f, true);
			boolean hasWind = wind.value && Inv.findInv(s -> s.is(Items.WIND_CHARGE)) >= 0;
			if (cool == 0 && hasWind) { mc.options.keyJump.setDown(true); launching = 3; cool = 40; return; }
			if (cool == 0 && jumpFallback.value && !hasWind) { mc.options.keyJump.setDown(true); cool = 20; }
			if (dist <= reach.value) smash(mc, p, target);
		}
	}

	// ------------------------------------------------------------ Sword PvP Bot
	public static class SwordPvpBot extends Module {
		final Num range = add(new Num("Search Range", 8, 64, 2, 32, " blocks"));
		final Bool players = add(new Bool("Target Players", true));
		final Bool hostile = add(new Bool("Target Hostile Mobs", false));
		final Num reach = add(new Num("Attack Reach", 2.5, 3.5, 0.1, 3.0, " blocks"));
		final Bool crits = add(new Bool("Jump Crits", true));
		final Bool strafe = add(new Bool("Strafe", true));
		final Bool totem = add(new Bool("Auto Totem", true));
		final Num eatBelow = add(new Num("Eat Gapple Below", 0, 19, 1, 8, " HP"));
		private LivingEntity target; private int strafeTimer, strafeDir = 1, tt; private final Eater eater = new Eater();

		public SwordPvpBot() { super("Sword PvP Bot", "Chases a target and fights it with your best sword", Category.BOTS); }

		@Override public void onDisable() { Nav.stop(); eater.reset(); target = null; }

		private void holdBestSword() {
			if (swordScore(Minecraft.getInstance().player.getMainHandItem()) >= 0) {
				int cur = Inv.selected(); int best = -1; double bs = swordScore(Inv.stack(cur));
				for (int i = 0; i < 9; i++) { double sc = swordScore(Inv.stack(i)); if (sc > bs) { bs = sc; best = i; } }
				if (best >= 0) Inv.select(best);
				return;
			}
			int h = Inv.findHotbar(s -> swordScore(s) >= 0);
			if (h >= 0) { Inv.select(h); return; }
			double bs = -1; int bi = -1;
			for (int i = 9; i < 36; i++) { double sc = swordScore(Inv.stack(i)); if (sc > bs) { bs = sc; bi = i; } }
			if (bi >= 0) Inv.clickOwn(Inv.menuSlot(bi), Inv.selected(), ClickType.SWAP);
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null) return;
			if (mc.screen != null) { Nav.stop(); return; }
			if (totem.value && ++tt % 10 == 0) autoTotem(p);
			if (eater.tick(mc, eatBelow.value)) { mc.options.keyUp.setDown(false); mc.options.keySprint.setDown(false); return; }

			target = keepOrFind(target, range.value, players.value, hostile.value);
			if (target == null) { Nav.stop(); return; }
			holdBestSword();
			Vec3 aim = target.getBoundingBox().getCenter();
			Rot.smooth(p, aim, 45f, true);
			double dist = p.distanceTo(target);

			mc.options.keyUp.setDown(dist > reach.value - 0.4);
			mc.options.keyDown.setDown(dist < 1.4);
			mc.options.keySprint.setDown(dist > reach.value);
			if (strafe.value && dist < reach.value + 2.5) {
				if (--strafeTimer <= 0) { strafeDir = ThreadLocalRandom.current().nextBoolean() ? 1 : -1; strafeTimer = ThreadLocalRandom.current().nextInt(15, 40); }
				mc.options.keyLeft.setDown(strafeDir < 0); mc.options.keyRight.setDown(strafeDir > 0);
			} else { mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false); }
			mc.options.keyJump.setDown(p.horizontalCollision && p.onGround());

			if (dist > reach.value || p.getAttackStrengthScale(0f) < 0.92f) return;
			if (crits.value) {
				if (p.onGround()) { mc.options.keyJump.setDown(true); return; }
				if (!(p.getDeltaMovement().y < 0 && p.fallDistance > 0)) return;
			}
			mc.gameMode.attack(p, target);
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	// ------------------------------------------------------------ Schematic Builder Bot
	public static class SchematicBuilderBot extends Module {
		final Action load = add(new Action("Load Schematic...", SchematicManager::pick));
		final Info file = add(new Info("Schematic", () -> SchematicManager.status));
		final Mode origin = add(new Mode("Build At", "In Front Of Me", "In Front Of Me", "Crosshair Block"));
		final Mode rotation = add(new Mode("Rotation", "0", "0", "90", "180", "270"));
		final Num delay = add(new Num("Place Delay", 1, 10, 1, 2, " ticks"));
		final Num reach = add(new Num("Reach", 2.5, 4.5, 0.1, 4.0, " blocks"));
		final Bool walk = add(new Bool("Walk To Blocks", true));
		final Bool creative = add(new Bool("Auto-Give In Creative", true));
		final Bool skipWrong = add(new Bool("Skip Wrong Blocks", true));
		final Info progress = add(new Info("Progress", () -> this.total == 0 ? "-" : this.done + " / " + this.total + "  (skipped " + this.skipped + ")"));
		final Action clear = add(new Action("Clear Schematic", SchematicManager::clear));

		private record Target(BlockPos pos, BlockState state) {}
		private static final Direction[] ORDER = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};
		private List<Target> todo; private final List<Target> deferred = new ArrayList<>();
		private int idx, done, skipped, total, cool, phase, attempts, stuck, progressMark;
		private final Map<Item, Integer> missing = new LinkedHashMap<>();

		public SchematicBuilderBot() { super("Schematic Builder Bot", "Builds a loaded schematic for you, block by block", Category.BOTS); }

		@Override public void onEnable() {
			Minecraft mc = mc();
			todo = null; deferred.clear(); missing.clear(); idx = done = skipped = total = cool = phase = attempts = stuck = 0;
			if (SchematicManager.loaded == null) { Notify.chat("Load a schematic first (open this module's options)."); enabled = false; return; }
			if (mc.player == null) { enabled = false; return; }
			BlockPos base;
			if (origin.get().equals("Crosshair Block") && mc.hitResult instanceof BlockHitResult b) base = b.getBlockPos().above();
			else base = mc.player.blockPosition().relative(mc.player.getDirection(), 2);
			Rotation rot = switch (rotation.get()) { case "90" -> Rotation.CLOCKWISE_90; case "180" -> Rotation.CLOCKWISE_180; case "270" -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
			todo = new ArrayList<>();
			for (var e : SchematicManager.loaded.blocks) {
				int x = e.x(), z = e.z();
				int rx = switch (rot) { case CLOCKWISE_90 -> -z; case CLOCKWISE_180 -> -x; case COUNTERCLOCKWISE_90 -> z; default -> x; };
				int rz = switch (rot) { case CLOCKWISE_90 -> x; case CLOCKWISE_180 -> -z; case COUNTERCLOCKWISE_90 -> -x; default -> z; };
				todo.add(new Target(base.offset(rx, e.y(), rz), e.state().rotate(rot)));
			}
			todo.sort(Comparator.<Target>comparingInt(t -> t.pos().getY()).thenComparingDouble(t -> t.pos().distSqr(base)));
			total = todo.size();
			Notify.chat("Building " + total + " blocks at " + base.getX() + " " + base.getY() + " " + base.getZ());
		}

		@Override public void onDisable() { Nav.stop(); }

		private void finish(String msg) {
			Nav.stop();
			StringBuilder sb = new StringBuilder(msg);
			if (!missing.isEmpty()) {
				sb.append("  Missing:");
				int n = 0;
				for (var e : missing.entrySet()) { if (n++ >= 6) { sb.append(" ..."); break; } sb.append(' ').append(BuiltInRegistries.ITEM.getKey(e.getKey()).getPath()).append(" x").append(e.getValue()); }
			}
			Notify.chat(sb.toString());
			setEnabled(false);
		}

		private int hotbarFor(Minecraft mc, LocalPlayer p, Item item) {
			if (creative.value && p.getAbilities().instabuild) {
				mc.gameMode.handleCreativeModeItemAdd(new ItemStack(item, 64), 36 + 8);
				return 8;
			}
			return Inv.toHotbar(s -> s.is(item));
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null || todo == null) return;
			if (mc.screen != null) { Nav.stop(); return; }
			if (cool > 0) { cool--; return; }

			while (idx < todo.size()) {
				Target t = todo.get(idx);
				BlockState cur = mc.level.getBlockState(t.pos());
				if (cur.getBlock() == t.state().getBlock()) { idx++; done++; attempts = 0; phase = 0; continue; }
				if (!cur.isAir() && !cur.canBeReplaced()) { idx++; skipped++; attempts = 0; phase = 0; continue; }
				break;
			}
			if (idx >= todo.size()) {
				if (!deferred.isEmpty() && done > progressMark) { progressMark = done; todo = new ArrayList<>(deferred); deferred.clear(); idx = 0; return; }
				finish(deferred.isEmpty() ? "Build finished." : "Stopped: " + deferred.size() + " blocks had nothing to attach to.");
				return;
			}

			Target t = todo.get(idx);
			Vec3 center = Vec3.atCenterOf(t.pos());
			if (p.getEyePosition().distanceTo(center) > reach.value) {
				if (!walk.value) { idx++; skipped++; return; }
				Nav.walkTo(p, center, false);
				if (++stuck > 200) { idx++; skipped++; stuck = 0; }
				return;
			}
			stuck = 0;
			AABB box = new AABB(t.pos());
			if (p.getBoundingBox().intersects(box)) {
				Vec3 away = p.position().subtract(center).multiply(1, 0, 1);
				Nav.walkTo(p, p.position().add(away.lengthSqr() < 0.01 ? new Vec3(2, 0, 0) : away.normalize().scale(3)), false);
				return;
			}
			Nav.stop();

			Item item = t.state().getBlock().asItem();
			if (item == Items.AIR) { idx++; skipped++; return; }
			if (phase == 0) {
				int slot = hotbarFor(mc, p, item);
				if (slot < 0) { missing.merge(item, 1, Integer::sum); idx++; skipped++; return; }
				Inv.select(slot);
				Direction face = null;
				for (Direction d : ORDER) {
					BlockPos n = t.pos().relative(d);
					BlockState ns = mc.level.getBlockState(n);
					if (!ns.isAir() && !ns.canBeReplaced() && ns.getFluidState().isEmpty()) { face = d; break; }
				}
				if (face == null) { deferred.add(t); idx++; return; }
				Direction op = face.getOpposite();
				BlockPos n = t.pos().relative(face);
				Vec3 hv = Vec3.atCenterOf(n).add(0.5 * op.getStepX(), 0.5 * op.getStepY(), 0.5 * op.getStepZ());
				Rot.snap(p, hv);
				faceHit = new BlockHitResult(hv, op, n, false);
				phase = 1;
				return;
			}
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, faceHit);
			p.swing(InteractionHand.MAIN_HAND);
			phase = 0;
			if (++attempts >= 3) { idx++; skipped++; attempts = 0; }
			cool = delay.i();
		}

		private BlockHitResult faceHit;

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			if (total == 0) return;
			int bw = 140, x = w / 2 - bw / 2, y = 40;
			Draw.glow(g, x, y, bw, 22, 8, Theme.c1(), 3, 0.5f);
			Draw.round(g, x, y, bw, 22, 8, 0xD0101018);
			Fonts.center(g, "Building " + done + " / " + total, w / 2, y + 3, 0xFFFFFFFF);
			Draw.round(g, x + 8, y + 15, bw - 16, 4, 2, 0xFF2C2C38);
			Draw.round(g, x + 8, y + 15, Math.max(3, (int) ((bw - 16) * Math.min(1f, done / (float) total))), 4, 2, Theme.c1());
		}
	}
}
