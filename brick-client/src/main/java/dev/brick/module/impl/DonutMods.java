package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DonutSMP helpers. Anything that depends on a server's chat text or menu layout (Auto Tpa, Auction Sniper,
 * Auto Spawner Sell) is written from general knowledge and has NOT been tested against the live server.
 */
public final class DonutMods {
	private DonutMods() {}

	static boolean isStorage(net.minecraft.world.level.block.entity.BlockEntity be) {
		return be instanceof RandomizableContainerBlockEntity || be instanceof EnderChestBlockEntity;
	}

	static boolean inventoryFull() {
		for (int i = 0; i < 36; i++) if (Inv.stack(i).isEmpty()) return false;
		return true;
	}

	static String title(Minecraft mc) { return mc.screen == null ? "" : mc.screen.getTitle().getString().toLowerCase(Locale.ROOT); }

	// ------------------------------------------------------------ Chunk Finder
	public static class ChunkFinder extends Module {
		final Num threshold = add(new Num("Containers Per Chunk", 2, 30, 1, 5, ""));
		final Num radius = add(new Num("Chunk Radius", 2, 16, 1, 8, ""));
		private final Set<Long> seen = new HashSet<>();
		private List<BlockPos> hot = new ArrayList<>(); private int t;

		public ChunkFinder() { super("Chunk Finder", "Finds loaded chunks packed with storage blocks", Category.DONUT); }

		@Override public void onEnable() { seen.clear(); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null) return;
			if (t++ % 40 == 0) {
				Map<Long, List<BlockPos>> by = new HashMap<>();
				for (BlockPos p : BlockScanner.blockEntities(mc, radius.i(), DonutMods::isStorage))
					by.computeIfAbsent(((long) (p.getX() >> 4) << 32) | ((p.getZ() >> 4) & 0xFFFFFFFFL), k -> new ArrayList<>()).add(p);
				hot = new ArrayList<>();
				for (var e : by.entrySet()) {
					if (e.getValue().size() < threshold.i()) continue;
					BlockPos first = e.getValue().get(0);
					hot.add(first);
					if (seen.add(e.getKey())) Notify.chat("Busy chunk: " + e.getValue().size() + " containers near " + first.getX() + " " + first.getY() + " " + first.getZ());
				}
			}
			if (t % 4 == 0) for (BlockPos p : hot) mc.level.addParticle(ParticleTypes.FLAME, p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 0, 0.04, 0);
		}

		@Override public String hudInfo() { return String.valueOf(hot.size()); }
	}

	// ------------------------------------------------------------ Netherite Finder
	public static class NetheriteFinder extends Module {
		final Num radius = add(new Num("Radius", 8, 64, 4, 32, " blocks"));
		private BlockScanner scanner; private int cr; private int known;

		public NetheriteFinder() { super("Netherite Finder", "Marks ancient debris in the chunks you have loaded", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			if (scanner == null || cr != radius.i()) { cr = radius.i(); scanner = new BlockScanner(s -> s.is(Blocks.ANCIENT_DEBRIS), cr, 40, 70); }
			scanner.tick(mc); scanner.mark(mc, ParticleTypes.END_ROD, 60);
			if (scanner.results.size() > known && mc.player != null) {
				BlockPos n = scanner.nearest(mc.player.blockPosition());
				if (n != null) Notify.chat("Ancient debris at " + n.getX() + " " + n.getY() + " " + n.getZ());
			}
			known = scanner.results.size();
		}

		@Override public String hudInfo() { return scanner == null ? null : String.valueOf(scanner.results.size()); }
	}

	// ------------------------------------------------------------ RTP base finders
	public static abstract class RtpFinder extends Module {
		final Num minContainers = add(new Num("Containers To Stop", 2, 30, 1, 4, ""));
		final Num wait = add(new Num("Load Wait", 2, 20, 1, 6, " s"));
		final Num between = add(new Num("Delay Between RTPs", 2, 60, 1, 8, " s"));
		private final String command; private int state, timer, tries;

		protected RtpFinder(String name, String desc, String command) { super(name, desc, Category.DONUT); this.command = command; }

		@Override public void onEnable() { state = 0; timer = 0; tries = 0; }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.level == null || mc.screen != null) return;
			if (timer > 0) { timer--; return; }
			if (state == 0) { Notify.command(command); tries++; state = 1; timer = wait.i() * 20; return; }
			List<BlockPos> found = BlockScanner.blockEntities(mc, 10, DonutMods::isStorage);
			if (found.size() >= minContainers.i()) {
				BlockPos b = found.get(0);
				String s = b.getX() + " " + b.getY() + " " + b.getZ();
				mc.keyboardHandler.setClipboard(s);
				Notify.chat("Possible base after " + tries + " RTPs: " + found.size() + " containers near " + s + " (copied)");
				setEnabled(false);
				return;
			}
			state = 0; timer = between.i() * 20;
		}

		@Override public String hudInfo() { return tries + " rtps"; }
	}

	public static class RtpBaseFinder extends RtpFinder {
		public RtpBaseFinder() { super("RTP Base Finder", "Repeats /rtp until it lands near storage blocks", "rtp"); }
	}

	public static class RtpEndBaseFinder extends RtpFinder {
		public RtpEndBaseFinder() { super("RTP End Base Finder", "Repeats /rtp end until it lands near storage blocks", "rtp end"); }
	}

	// ------------------------------------------------------------ Tunnel Base / Finder
	public static class TunnelBase extends Module {
		final Bool lockYaw = add(new Bool("Lock Direction", true));
		final Num stopHealth = add(new Num("Stop Below Health", 0, 19, 1, 8, " HP"));
		final Bool stopFull = add(new Bool("Stop When Inventory Full", true));
		private float yaw; private boolean held;

		public TunnelBase() { super("TunnelBase", "Digs a straight tunnel forward automatically", Category.DONUT); }

		@Override public void onEnable() { if (mc().player != null) yaw = Math.round(mc().player.getYRot() / 90f) * 90f; }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			if (p.getHealth() <= stopHealth.value || (stopFull.value && DonutMods.inventoryFull())) { Notify.chat("Tunnel stopped."); setEnabled(false); return; }
			if (lockYaw.value) p.setYRot(yaw);
			mc.options.keyUp.setDown(true); mc.options.keyAttack.setDown(true); held = true;
		}

		@Override public void onDisable() {
			if (held) { mc().options.keyUp.setDown(false); mc().options.keyAttack.setDown(false); held = false; }
		}
	}

	public static class TunnelBaseFinder extends Module {
		final Num minContainers = add(new Num("Containers To Alert", 1, 20, 1, 3, ""));
		private int t; private boolean alerted; private int count;

		public TunnelBaseFinder() { super("Tunnel Base Finder", "Alerts when storage blocks are loaded near your tunnel", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null || t++ % 40 != 0) return;
			List<BlockPos> f = BlockScanner.blockEntities(mc, 6, DonutMods::isStorage);
			count = f.size();
			if (count >= minContainers.i() && !alerted) {
				BlockPos b = f.get(0);
				Notify.chat("Storage nearby: " + count + " containers around " + b.getX() + " " + b.getY() + " " + b.getZ());
				alerted = true;
			} else if (count < minContainers.i()) alerted = false;
		}

		@Override public String hudInfo() { return String.valueOf(count); }
	}

	// ------------------------------------------------------------ Spawner Protection / Anti Trap
	public static class SpawnerProtection extends Module {
		final Num range = add(new Num("Alert Range", 8, 64, 2, 24, " blocks"));
		final Bool leave = add(new Bool("Disconnect", false));
		private boolean alerted;

		public SpawnerProtection() { super("Spawner Protection", "Warns (or disconnects) when a stranger gets close", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null) return;
			Player near = null;
			for (Entity e : mc.level.entitiesForRendering())
				if (e instanceof Player o && o != p && !Friends.is(o.getName().getString()) && !Targets.isBot(o) && p.distanceTo(o) <= range.value) { near = o; break; }
			if (near != null && !alerted) {
				Notify.chat("\u00a7cPlayer nearby: " + near.getName().getString());
				alerted = true;
				if (leave.value && mc.getConnection() != null) mc.getConnection().getConnection().disconnect(net.minecraft.network.chat.Component.literal("Brick Client: spawner protection"));
			} else if (near == null) alerted = false;
		}
	}

	public static class AntiTrap extends Module {
		final Bool command = add(new Bool("Run /spawn When Trapped", false));
		private int enclosed; private boolean alerted;

		public AntiTrap() { super("Anti Trap", "Warns when you are boxed in by solid blocks", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null) return;
			BlockPos f = p.blockPosition();
			boolean all = true;
			for (BlockPos q : new BlockPos[]{f.north(), f.south(), f.east(), f.west(), f.above(2), f.above().north(), f.above().south(), f.above().east(), f.above().west()})
				if (!mc.level.getBlockState(q).isSolid()) { all = false; break; }
			enclosed = all ? enclosed + 1 : 0;
			if (enclosed > 40 && !alerted) {
				alerted = true;
				Notify.chat("\u00a7cYou look boxed in.");
				if (command.value) Notify.command("spawn");
			} else if (enclosed == 0) alerted = false;
		}
	}

	// ------------------------------------------------------------ Droppers
	public static class BoneDropper extends Module {
		final Num delay = add(new Num("Delay", 1, 20, 1, 3, " ticks"));
		private int timer;

		public BoneDropper() { super("Bone Dropper", "Drops all bones from your inventory", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.gameMode == null || mc.screen != null || --timer > 0) return;
			for (int i = 0; i < 36; i++)
				if (Inv.stack(i).is(Items.BONE)) { Inv.clickOwn(Inv.menuSlot(i), 1, ClickType.THROW); timer = delay.i(); return; }
		}
	}

	public static class ShulkerDropper extends Module {
		final Num delay = add(new Num("Delay", 1, 20, 1, 3, " ticks"));
		private int timer;

		public ShulkerDropper() { super("Shulker Dropper", "Drops all shulker boxes from your inventory", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.gameMode == null || mc.screen != null || --timer > 0) return;
			for (int i = 0; i < 36; i++) {
				ItemStack s = Inv.stack(i);
				if (s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock) { Inv.clickOwn(Inv.menuSlot(i), 1, ClickType.THROW); timer = delay.i(); return; }
			}
		}
	}

	// ------------------------------------------------------------ Auto Sell / Auto Spawner Sell
	public static class AutoSell extends Module {
		final Mode command = add(new Mode("Command", "sell all", "sell all", "sellall", "sell hand"));
		final Num interval = add(new Num("Interval", 2, 120, 1, 15, " s"));
		final Bool onlyFull = add(new Bool("Only When Inventory Full", false));
		private int timer;

		public AutoSell() { super("Auto Sell", "Runs your sell command on a timer", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.screen != null) return;
			if (++timer < interval.i() * 20) return;
			timer = 0;
			if (onlyFull.value && !inventoryFull()) return;
			Notify.command(command.get());
		}
	}

	public static class AutoSpawnerSell extends Module {
		final Mode command = add(new Mode("Sell Command", "sell all", "sell all", "sellall"));
		final Num delay = add(new Num("Click Delay", 1, 10, 1, 2, " ticks"));
		private int timer, sellWait;

		public AutoSpawnerSell() { super("Auto Spawner Sell", "Empties spawner menus and sells when you are full", Category.DONUT); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null) return;
			if (sellWait > 0) { sellWait--; return; }
			if (p.containerMenu == p.inventoryMenu || !(p.containerMenu instanceof ChestMenu cm) || !title(mc).contains("spawner")) return;
			if (--timer > 0) return;
			if (inventoryFull()) { p.closeContainer(); Notify.command(command.get()); sellWait = 40; return; }
			int rows = cm.getRowCount() * 9;
			for (int i = 0; i < rows; i++)
				if (cm.getSlot(i).hasItem() && !cm.getSlot(i).getItem().is(Items.SPAWNER)) { Inv.click(i, 0, ClickType.QUICK_MOVE); timer = delay.i(); return; }
		}
	}

	// ------------------------------------------------------------ Auction Sniper
	public static class AuctionSniper extends Module {
		final Num maxPrice = add(new Num("Max Price", 10, 10000, 10, 500, "K"));
		final Mode item = add(new Mode("Item", "Any", "Any", "Spawner", "Elytra", "Netherite Ingot", "Shulker Box", "Totem"));
		final Num refresh = add(new Num("Refresh Every", 1, 10, 1, 3, " s"));
		private static final Pattern PRICE = Pattern.compile("\\$\\s*([\\d,.]+)\\s*([KkMmBb]?)");
		private int timer, scanWait;

		public AuctionSniper() { super("Auction Sniper", "Opens /ah and buys listings under your price", Category.DONUT); }

		private boolean matches(ItemStack s) {
			return switch (item.get()) {
				case "Spawner" -> s.is(Items.SPAWNER);
				case "Elytra" -> s.is(Items.ELYTRA);
				case "Netherite Ingot" -> s.is(Items.NETHERITE_INGOT);
				case "Shulker Box" -> s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
				case "Totem" -> s.is(Items.TOTEM_OF_UNDYING);
				default -> true;
			};
		}

		static double price(Minecraft mc, ItemStack s) {
			try {
				for (var line : s.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)) {
					Matcher m = PRICE.matcher(line.getString());
					if (!m.find()) continue;
					double v = Double.parseDouble(m.group(1).replace(",", ""));
					return switch (m.group(2).toLowerCase(Locale.ROOT)) { case "k" -> v * 1e3; case "m" -> v * 1e6; case "b" -> v * 1e9; default -> v; };
				}
			} catch (Exception ignored) {}
			return Double.MAX_VALUE;
		}

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null) return;
			if (timer > 0) timer--;
			if (p.containerMenu == p.inventoryMenu || !(p.containerMenu instanceof ChestMenu cm)) {
				if (timer == 0 && mc.screen == null) { Notify.command("ah"); timer = refresh.i() * 20; scanWait = 0; }
				return;
			}
			String t = title(mc);
			if (t.contains("confirm")) {
				for (int i = 0; i < cm.getRowCount() * 9; i++) {
					ItemStack s = cm.getSlot(i).getItem();
					if (s.is(Items.LIME_STAINED_GLASS_PANE) || s.is(Items.LIME_STAINED_GLASS) || s.is(Items.EMERALD_BLOCK)) { Inv.click(i, 0, ClickType.PICKUP); timer = 10; return; }
				}
				return;
			}
			if (++scanWait < 4 || timer > 0) return;
			int rows = cm.getRowCount() * 9, best = -1; double bp = maxPrice.value * 1000.0;
			for (int i = 0; i < rows; i++) {
				ItemStack s = cm.getSlot(i).getItem();
				if (s.isEmpty() || !matches(s)) continue;
				double pr = price(mc, s);
				if (pr <= bp) { bp = pr; best = i; }
			}
			if (best >= 0) { Inv.click(best, 0, ClickType.PICKUP); timer = 12; scanWait = 0; }
			else if (scanWait > 12) { p.closeContainer(); timer = refresh.i() * 20; scanWait = 0; }
		}
	}
}
