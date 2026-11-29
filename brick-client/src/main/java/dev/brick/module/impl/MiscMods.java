package dev.brick.module.impl;

import dev.brick.BrickConfig;
import dev.brick.module.ActionModule;
import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.setting.Setting.*;
import dev.brick.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MiscMods {
	private MiscMods() {}

	/** Selects an item, optionally changes pitch, uses it once, then restores slot and pitch. */
	static boolean throwItem(Minecraft mc, Predicate<ItemStack> what, Float pitch) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null) return false;
		int prev = Inv.selected();
		int s = Inv.toHotbar(what);
		if (s < 0) return false;
		float oldPitch = p.getXRot();
		Inv.select(s);
		if (pitch != null) p.setXRot(pitch);
		mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		p.swing(InteractionHand.MAIN_HAND);
		p.setXRot(oldPitch);
		Inv.select(prev);
		return true;
	}

	// ------------------------------------------------------------ Auto Firework
	public static class AutoFirework extends Module {
		final Num minSpeed = add(new Num("Boost Below Speed", 0.3, 2.0, 0.1, 1.0, " b/t"));
		final Num cooldown = add(new Num("Cooldown", 10, 120, 5, 40, " ticks"));
		private int cool;

		public AutoFirework() { super("Auto Firework", "Uses fireworks while gliding when you slow down", Category.MISC); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.gameMode == null) return;
			if (cool > 0) { cool--; return; }
			if (!p.isFallFlying()) return;
			Vec3 v = p.getDeltaMovement();
			if (Math.hypot(v.x, v.z) >= minSpeed.value) return;
			if (throwItem(mc, s -> s.is(Items.FIREWORK_ROCKET), null)) cool = cooldown.i();
		}
	}

	// ------------------------------------------------------------ Auto Mine
	public static class AutoMine extends Module {
		final Bool onlyBlocks = add(new Bool("Only When Looking At Blocks", true));
		private boolean held;

		public AutoMine() { super("Auto Mine", "Holds attack while you look at a block", Category.MISC); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.screen != null) return;
			boolean want = !onlyBlocks.value || mc.hitResult instanceof BlockHitResult;
			if (want) { mc.options.keyAttack.setDown(true); held = true; }
			else if (held) { mc.options.keyAttack.setDown(false); held = false; }
		}

		@Override public void onDisable() { if (held) { mc().options.keyAttack.setDown(false); held = false; } }
	}

	// ------------------------------------------------------------ Auto Tpa
	public static class AutoTpa extends Module {
		final Bool friendsOnly = add(new Bool("Friends Only", true));
		final Mode command = add(new Mode("Accept Command", "tpaccept", "tpaccept", "tpyes"));
		private static final Pattern P = Pattern.compile("(?i)^(?:\\[[^]]*]\\s*)?(\\w{3,16})\\s+(?:has requested to teleport to you|wants to teleport to you|has requested that you teleport to them)");

		public AutoTpa() { super("Auto Tpa", "Accepts teleport requests automatically", Category.MISC); }

		@Override public void onChat(String message) {
			Matcher m = P.matcher(message.trim());
			if (!m.find()) return;
			String name = m.group(1);
			if (friendsOnly.value && !Friends.is(name)) return;
			Notify.command(command.get() + (command.get().equals("tpaccept") ? " " + name : ""));
		}
	}

	// ------------------------------------------------------------ Cord Snapper
	public static class CordSnapper extends ActionModule {
		public CordSnapper() { super("Cord Snapper", "Saves your coordinates and dimension to the clipboard and chat", Category.MISC); }

		@Override protected void run(Minecraft mc) {
			LocalPlayer p = mc.player;
			String dim = mc.level.dimension().toString();
			dim = dim.substring(dim.lastIndexOf(' ') + 1).replace("]", "");
			String s = p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ() + " (" + dim + ")";
			mc.keyboardHandler.setClipboard(s);
			Notify.chat("Snapped " + s);
		}
	}

	// ------------------------------------------------------------ Elytra Glide
	public static class ElytraGlide extends Module {
		final Bool autoStart = add(new Bool("Auto Start When Falling", true));
		private int cool;

		public ElytraGlide() { super("Elytra Glide", "Starts gliding automatically when you fall with an elytra", Category.MISC); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			if (cool > 0) { cool--; return; }
			if (!autoStart.value || p.isFallFlying() || p.onGround() || p.isInWater() || p.getDeltaMovement().y > -0.1) return;
			if (!p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;
			if (p.tryToStartFallFlying()) Packets.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
			cool = 10;
		}
	}

	// ------------------------------------------------------------ Key Pearl / Pearl Boost
	public static class KeyPearl extends ActionModule {
		public KeyPearl() { super("Key Pearl", "Throws an ender pearl when you press its key", Category.MISC); }
		@Override protected void run(Minecraft mc) { if (!throwItem(mc, s -> s.is(Items.ENDER_PEARL), null)) Notify.chat("No ender pearl found."); }
	}

	public static class PearlBoost extends ActionModule {
		final Num pitch = add(new Num("Throw Pitch", -90, 90, 5, -45, "\u00b0"));

		public PearlBoost() { super("Pearl Boost", "Throws a pearl at a set pitch (default: up and forward)", Category.MISC); }
		@Override protected void run(Minecraft mc) { if (!throwItem(mc, s -> s.is(Items.ENDER_PEARL), pitch.f())) Notify.chat("No ender pearl found."); }
	}

	// ------------------------------------------------------------ Name Protect
	public static class NameProtect extends Module {
		final Mode alias = add(new Mode("Alias", "Player", "Player", "Brick", "Steve", "Hidden"));

		public NameProtect() { super("Name Protect", "Replaces your name in chat messages", Category.MISC); }

		@Override public Component modifyChat(Component c) {
			LocalPlayer p = mc().player;
			if (p == null) return c;
			String me = p.getName().getString(), s = c.getString();
			return s.contains(me) ? Component.literal(s.replace(me, alias.get())) : c;
		}
	}

	// ------------------------------------------------------------ Quick Macro
	public static class QuickMacro extends Module {
		private final Map<Integer, Boolean> was = new HashMap<>();

		public QuickMacro() { super("Quick Macro", "Runs commands from the macros list in config/brickclient.json", Category.MISC); }

		@Override public void onTick(Minecraft mc) {
			if (mc.player == null || mc.screen != null) return;
			for (String[] m : BrickConfig.macros) {
				int key = Keys.code(m[0]);
				if (key < 0) continue;
				boolean d = Keys.down(key);
				if (d && !was.getOrDefault(key, false)) {
					String cmd = m[1];
					if (cmd.startsWith("/")) Notify.command(cmd); else if (mc.getConnection() != null) mc.getConnection().sendChat(cmd);
				}
				was.put(key, d);
			}
		}
	}

	// ------------------------------------------------------------ Trident Boost
	public static class TridentBoost extends Module {
		final Num charge = add(new Num("Charge Time", 8, 30, 1, 12, " ticks"));
		private int held; private int cool;

		public TridentBoost() { super("Trident Boost", "Auto-charges a riptide trident in water or rain", Category.MISC); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.screen != null) return;
			if (cool > 0) cool--;
			boolean ok = p.getMainHandItem().is(Items.TRIDENT) && p.isInWaterOrRain() && cool == 0;
			if (held > 0) {
				mc.options.keyUse.setDown(true);
				if (++held > charge.i()) { mc.options.keyUse.setDown(false); held = 0; cool = 20; }
			} else if (ok) held = 1;
		}

		@Override public void onDisable() { if (held > 0) { mc().options.keyUse.setDown(false); held = 0; } }
	}
}
