package dev.brick.module.impl;

import dev.brick.module.ActionModule;
import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class UtilMods {
	private UtilMods() {}

	// ------------------------------------------------------------ Anti Bot (used by combat targeting)
	public static class AntiBot extends Module {
		public AntiBot() { super("Anti Bot", "Ignores fake players that are not in the tab list", Category.COMBAT); }
	}

	// ------------------------------------------------------------ AFK Timer (HUD)
	public static class AfkTimer extends Module {
		private double lx, lz; private float lyaw; private long lastMove = System.currentTimeMillis();

		public AfkTimer() { super("AFK Timer", "Shows how long you have been idle", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null) return;
			if (Math.abs(p.getX() - lx) > 0.01 || Math.abs(p.getZ() - lz) > 0.01 || Math.abs(p.getYRot() - lyaw) > 0.5f) lastMove = System.currentTimeMillis();
			lx = p.getX(); lz = p.getZ(); lyaw = p.getYRot();
		}

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			long s = (System.currentTimeMillis() - lastMove) / 1000;
			if (s < 5) return;
			String t = String.format("AFK %02d:%02d", s / 60, s % 60);
			Draw.round(g, w / 2 - Fonts.width(t) / 2 - 6, 20, Fonts.width(t) + 12, 14, 7, 0xB0101018);
			Fonts.center(g, t, w / 2, 23, Theme.c1());
		}
	}

	// ------------------------------------------------------------ Anti AFK
	public static class AntiAfk extends Module {
		final Num interval = add(new Num("Interval", 5, 120, 5, 30, " s"));
		final Bool jump = add(new Bool("Jump", true));
		final Bool swing = add(new Bool("Swing", true));
		final Bool look = add(new Bool("Look Around", true));
		private int timer, release;

		public AntiAfk() { super("Anti AFK", "Stops servers kicking you for being idle", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null) return;
			if (release > 0 && --release == 0) mc.options.keyJump.setDown(false);
			if (++timer < interval.i() * 20) return;
			timer = 0;
			ThreadLocalRandom r = ThreadLocalRandom.current();
			if (jump.value) { mc.options.keyJump.setDown(true); release = 2; }
			if (swing.value) p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
			if (look.value) p.setYRot(p.getYRot() + r.nextFloat(-20f, 20f));
		}
	}

	// ------------------------------------------------------------ Auto Armor
	public static class AutoArmor extends Module {
		final Num delay = add(new Num("Delay", 1, 20, 1, 4, " ticks"));
		final Bool replaceElytra = add(new Bool("Replace Elytra", false));
		private int timer;

		public AutoArmor() { super("Auto Armor", "Equips the best armor you have", Category.UTIL); }

		static double score(ItemStack s) {
			if (s.isEmpty()) return -1;
			String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
			double base = id.startsWith("netherite") ? 5 : id.startsWith("diamond") ? 4 : id.startsWith("iron") ? 3
				: id.startsWith("chainmail") ? 2.5 : id.startsWith("golden") ? 2 : id.startsWith("turtle") ? 1.5 : id.startsWith("leather") ? 1 : 0.5;
			if (s.getMaxDamage() > 0) base += 0.4 * (1.0 - (double) s.getDamageValue() / s.getMaxDamage());
			return base;
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null || mc.gameMode == null) return;
			if (--timer > 0) return;
			EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
			for (int k = 0; k < 4; k++) {
				EquipmentSlot es = slots[k];
				ItemStack cur = p.getItemBySlot(es);
				if (es == EquipmentSlot.CHEST && cur.is(Items.ELYTRA) && !replaceElytra.value) continue;
				double best = score(cur); int bi = -1;
				for (int i = 0; i < 36; i++) {
					ItemStack c = Inv.stack(i);
					if (c.isEmpty() || c.is(Items.ELYTRA) || Inv.equipSlot(c) != es) continue;
					double sc = score(c);
					if (sc > best) { best = sc; bi = i; }
				}
				if (bi >= 0) {
					if (cur.isEmpty()) Inv.clickOwn(Inv.menuSlot(bi), 0, ClickType.QUICK_MOVE);
					else Inv.swapOwn(Inv.menuSlot(bi), 5 + k);
					timer = delay.i();
					return;
				}
			}
		}
	}

	// ------------------------------------------------------------ Auto Eat
	public static class AutoEat extends Module {
		final Num hunger = add(new Num("Eat At Hunger", 1, 19, 1, 14, ""));
		final Bool gapples = add(new Bool("Allow Golden Apples", false));
		private int prev = -1, ticks;

		public AutoEat() { super("Auto Eat", "Eats food from your hotbar when hungry", Category.UTIL); }

		private boolean good(ItemStack s) {
			if (!s.has(DataComponents.FOOD)) return false;
			if (s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO) || s.is(Items.PUFFERFISH)
				|| s.is(Items.SUSPICIOUS_STEW) || s.is(Items.CHORUS_FRUIT)) return false;
			if (!gapples.value && (s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE))) return false;
			return true;
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			if (prev >= 0) {
				mc.options.keyUse.setDown(true);
				if (++ticks > 45 || (ticks > 3 && !p.isUsingItem())) { mc.options.keyUse.setDown(false); Inv.select(prev); prev = -1; }
				return;
			}
			if (p.getFoodData().getFoodLevel() <= hunger.i() && !p.isUsingItem()) {
				int s = Inv.findHotbar(this::good);
				if (s >= 0) { prev = Inv.selected(); Inv.select(s); ticks = 0; }
			}
		}

		@Override public void onDisable() { if (prev >= 0) { mc().options.keyUse.setDown(false); Inv.select(prev); prev = -1; } }
	}

	// ------------------------------------------------------------ Auto Log
	public static class AutoLog extends Module {
		final Num health = add(new Num("Health Below", 1, 19, 1, 6, " HP"));
		final Bool playerNear = add(new Bool("Disconnect If Player Near", false));
		final Num range = add(new Num("Player Range", 5, 64, 1, 20, " blocks")).showIf(() -> playerNear.value);

		public AutoLog() { super("Auto Log", "Disconnects when you are low or a player is close", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null || mc.getConnection() == null) return;
			String why = null;
			if (p.getHealth() <= health.value) why = "Brick Client: health low";
			else if (playerNear.value) {
				for (Entity e : mc.level.entitiesForRendering())
					if (e instanceof Player o && o != p && !Friends.is(o.getName().getString()) && !Targets.isBot(o) && p.distanceTo(o) <= range.value) { why = "Brick Client: player nearby"; break; }
			}
			if (why != null) { setEnabled(false); mc.getConnection().getConnection().disconnect(Component.literal(why)); }
		}
	}

	// ------------------------------------------------------------ Auto Reconnect
	public static class AutoReconnect extends Module {
		final Num delay = add(new Num("Delay", 1, 30, 1, 5, " s"));
		private ServerData last; private int timer = -1;

		public AutoReconnect() { super("Auto Reconnect", "Rejoins the server after a disconnect", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			if (mc.getCurrentServer() != null) last = mc.getCurrentServer();
			if (!(mc.screen instanceof DisconnectedScreen) || last == null) { timer = -1; return; }
			if (timer < 0) timer = delay.i() * 20;
			if (--timer > 0) return;
			timer = -1;
			try {
				ServerAddress addr = ServerAddress.parseString(last.ip);
				for (Method m : net.minecraft.client.gui.screens.ConnectScreen.class.getDeclaredMethods()) {
					if (!m.getName().equals("startConnecting") || !Modifier.isStatic(m.getModifiers())) continue;
					Class<?>[] t = m.getParameterTypes();
					Object[] a = new Object[t.length];
					a[0] = mc.screen; a[1] = mc; a[2] = addr; a[3] = last;
					for (int i = 4; i < t.length; i++) a[i] = t[i] == boolean.class ? (Object) false : null;
					m.setAccessible(true);
					m.invoke(null, a);
					return;
				}
			} catch (Throwable ex) { System.err.println("[BrickClient] reconnect failed: " + ex); }
		}
	}

	// ------------------------------------------------------------ Auto Tool
	public static class AutoTool extends Module {
		final Bool weapon = add(new Bool("Sword On Entities", true));
		final Bool restore = add(new Bool("Restore Slot", true));
		private int prev = -1;

		public AutoTool() { super("Auto Tool", "Picks the best tool for what you are hitting", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null || mc.screen != null) return;
			boolean attacking = mc.options.keyAttack.isDown();
			int best = -1;
			if (attacking && mc.hitResult instanceof BlockHitResult b) {
				var state = mc.level.getBlockState(b.getBlockPos());
				float bs = p.getMainHandItem().getDestroySpeed(state);
				for (int i = 0; i < 9; i++) { float sp = Inv.stack(i).getDestroySpeed(state); if (sp > bs + 0.01f) { bs = sp; best = i; } }
			} else if (attacking && weapon.value && mc.hitResult instanceof EntityHitResult) {
				best = Inv.findHotbar(s -> s.is(ItemTags.SWORDS));
				if (best == Inv.selected()) best = -1;
			}
			if (best >= 0) { if (prev < 0) prev = Inv.selected(); Inv.select(best); }
			else if (!attacking && prev >= 0) { if (restore.value) Inv.select(prev); prev = -1; }
		}
	}

	// ------------------------------------------------------------ Block Counter (HUD)
	public static class BlockCounter extends Module {
		private int placed, broken; private boolean was; private BlockPos lastBreaking;

		public BlockCounter() { super("Block Counter", "Counts blocks you place and break", Category.UTIL); }

		@Override public void onUseBlock(BlockHitResult hit) {
			LocalPlayer p = mc().player;
			if (p != null && p.getMainHandItem().getItem() instanceof BlockItem) placed++;
		}

		@Override public void onTick(Minecraft mc) {
			if (mc.gameMode == null || mc.level == null) return;
			boolean d = mc.gameMode.isDestroying();
			if (d && mc.hitResult instanceof BlockHitResult b) lastBreaking = b.getBlockPos();
			if (was && !d && lastBreaking != null && mc.level.getBlockState(lastBreaking).isAir()) broken++;
			was = d;
		}

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			Fonts.draw(g, "Placed " + placed + "  \u2022  Broken " + broken, 6, h - 62, 0xFFFFFFFF);
		}
	}

	// ------------------------------------------------------------ Chest Stealer
	public static class ChestStealer extends Module {
		final Num delay = add(new Num("Delay", 0, 10, 1, 2, " ticks"));
		final Bool autoClose = add(new Bool("Auto Close", true));
		private int timer;

		public ChestStealer() { super("Chest Stealer", "Takes everything out of chests", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null) return;
			if (p.containerMenu == p.inventoryMenu || !(p.containerMenu instanceof ChestMenu cm)) { timer = 0; return; }
			if (--timer > 0) return;
			int rows = cm.getRowCount() * 9;
			for (int i = 0; i < rows; i++) {
				if (cm.getSlot(i).hasItem()) { Inv.click(i, 0, ClickType.QUICK_MOVE); timer = delay.i(); return; }
			}
			if (autoClose.value) p.closeContainer();
		}
	}

	// ------------------------------------------------------------ Copy Coordinates
	public static class CopyCoordinates extends ActionModule {
		public CopyCoordinates() { super("Copy Coordinates", "Copies your coordinates to the clipboard", Category.UTIL); }

		@Override protected void run(Minecraft mc) {
			LocalPlayer p = mc.player;
			String s = p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ();
			mc.keyboardHandler.setClipboard(s);
			Notify.chat("Copied " + s);
		}
	}

	// ------------------------------------------------------------ Fast Place
	public static class FastPlace extends Module {
		final Bool blocksOnly = add(new Bool("Blocks Only", false));

		public FastPlace() { super("Fast Place", "Place blocks and use items faster", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null) return;
			if (blocksOnly.value && !(mc.player.getMainHandItem().getItem() instanceof BlockItem)) return;
			((dev.brick.mixin.MinecraftAccessor) mc).brick$setRightClickDelay(0);
		}
	}

	// ------------------------------------------------------------ Hotbar Refill
	public static class HotbarRefill extends Module {
		final Num below = add(new Num("Refill Below", 1, 32, 1, 8, " items"));
		final Num delay = add(new Num("Delay", 1, 20, 1, 5, " ticks"));
		private int timer;

		public HotbarRefill() { super("Hotbar Refill", "Refills hotbar stacks from your inventory", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null || mc.screen != null || --timer > 0) return;
			for (int i = 0; i < 9; i++) {
				ItemStack s = Inv.stack(i);
				if (s.isEmpty() || s.getMaxStackSize() <= 1 || s.getCount() > below.i() || s.getCount() >= s.getMaxStackSize()) continue;
				for (int j = 9; j < 36; j++) {
					if (ItemStack.isSameItemSameComponents(s, Inv.stack(j))) {
						Inv.clickOwn(Inv.menuSlot(j), 0, ClickType.QUICK_MOVE);
						timer = delay.i();
						return;
					}
				}
			}
		}
	}

	// ------------------------------------------------------------ Inventory Cleaner
	public static class InventoryCleaner extends Module {
		final Bool flesh = add(new Bool("Rotten Flesh & Spider Eyes", true));
		final Bool blocks = add(new Bool("Dirt, Cobblestone & Gravel", false));
		final Bool nether = add(new Bool("Netherrack & Basalt", false));
		final Num delay = add(new Num("Delay", 1, 20, 1, 4, " ticks"));
		private int timer;

		public InventoryCleaner() { super("Inventory Cleaner", "Drops junk items automatically", Category.UTIL); }

		private boolean junk(ItemStack s) {
			if (flesh.value && (s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO))) return true;
			if (blocks.value && (s.is(Items.DIRT) || s.is(Items.COBBLESTONE) || s.is(Items.GRAVEL) || s.is(Items.COBBLED_DEEPSLATE))) return true;
			return nether.value && (s.is(Items.NETHERRACK) || s.is(Items.BASALT) || s.is(Items.BLACKSTONE));
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null || mc.screen != null || --timer > 0) return;
			for (int i = 0; i < 36; i++) {
				if (junk(Inv.stack(i))) { Inv.clickOwn(Inv.menuSlot(i), 1, ClickType.THROW); timer = delay.i(); return; }
			}
		}
	}

	// ------------------------------------------------------------ Click Friend
	public static class ClickFriend extends Module {
		private boolean was;

		public ClickFriend() { super("Click Friend", "Middle-click a player to toggle your friends list", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			long w = GLFW.glfwGetCurrentContext();
			if (w == 0 || mc.screen != null) return;
			boolean down = GLFW.glfwGetMouseButton(w, GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
			if (down && !was && mc.hitResult instanceof EntityHitResult h && h.getEntity() instanceof Player pl) {
				String n = pl.getName().getString();
				Friends.toggle(n);
				Notify.chat(n + (Friends.is(n) ? " added to friends" : " removed from friends"));
			}
			was = down;
		}
	}

	// ------------------------------------------------------------ Auto Respawn
	public static class AutoRespawn extends Module {
		final Num delay = add(new Num("Delay", 0, 40, 1, 10, " ticks"));
		private int dead;

		public AutoRespawn() { super("Auto Respawn", "Respawns automatically when you die", Category.UTIL); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null) { dead = 0; return; }
			if (mc.player.isDeadOrDying()) { if (++dead >= delay.i()) { mc.player.respawn(); dead = 0; } }
			else dead = 0;
		}
	}
}
