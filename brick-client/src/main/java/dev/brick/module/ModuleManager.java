package dev.brick.module;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.brick.module.impl.*;
import dev.brick.setting.Setting;
import dev.brick.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ModuleManager {
	public static final List<Module> ALL = new ArrayList<>();
	public static CustomSky CUSTOM_SKY;
	public static SkyImage SKY_IMAGE;
	public static Module ANTI_BOT;
	private static boolean inited;
	private static final Map<Module, Boolean> keyState = new HashMap<>();

	private ModuleManager() {}

	public static void init() {
		if (inited) return;
		inited = true;
		CUSTOM_SKY = new CustomSky();
		SKY_IMAGE = new SkyImage();
		ANTI_BOT = new UtilMods.AntiBot();

		// Combat
		ALL.add(new CombatMods.KillAura());
		ALL.add(new CombatMods.AimAssist());
		ALL.add(new TriggerBot());
		ALL.add(new CombatMods.AutoClicker());
		ALL.add(new CombatMods.Criticals());
		ALL.add(new CombatMods.Velocity());
		ALL.add(new CombatMods.AutoWTap());
		ALL.add(new CombatMods.HitBox());
		ALL.add(new CombatMods.StaticHitBoxes());
		ALL.add(new CombatMods.MaceSwap());
		ALL.add(new CombatMods.ElytraSwap());
		ALL.add(new CombatMods.AutoGapple());
		ALL.add(new CombatMods.AutoPot());
		ALL.add(new CombatMods.AutoShield());
		ALL.add(new CombatMods.AutoHitCrystal());
		ALL.add(new CombatMods.AnchorMacro());
		ALL.add(new CombatMods.AttackChargeBar());
		ALL.add(ANTI_BOT);
		// Movement
		ALL.add(new MoveMods.AutoSprint());
		ALL.add(new MoveMods.AutoJumpReset());
		// Visuals
		ALL.add(new VisualMods.Hud());
		ALL.add(new AmbientParticles());
		ALL.add(CUSTOM_SKY);
		ALL.add(SKY_IMAGE);
		ALL.add(new Fullbright());
		ALL.add(new Zoom());
		ALL.add(new GlowOutline());
		ALL.add(new VisualMods.PlayerESP());
		ALL.add(new VisualMods.TridentESP());
		ALL.add(new VisualMods.StorageESP());
		ALL.add(new VisualMods.BlockESP());
		ALL.add(new VisualMods.SuspiciousESP());
		ALL.add(new VisualMods.KelpESP());
		ALL.add(new VisualMods.LightDebug());
		ALL.add(new VisualMods.SwingSpeed());
		ALL.add(new VisualMods.TargetHUD());
		ALL.add(new VisualMods.ChunkChecker());
		ALL.add(new VisualMods.NoRender());
		ALL.add(new VisualMods.WeatherModifier());
		// Util
		ALL.add(new UtilMods.AfkTimer());
		ALL.add(new UtilMods.AntiAfk());
		ALL.add(new UtilMods.AutoArmor());
		ALL.add(new UtilMods.AutoEat());
		ALL.add(new UtilMods.AutoLog());
		ALL.add(new UtilMods.AutoReconnect());
		ALL.add(new UtilMods.AutoRespawn());
		ALL.add(new UtilMods.AutoTool());
		ALL.add(new UtilMods.BlockCounter());
		ALL.add(new UtilMods.ChestStealer());
		ALL.add(new UtilMods.CopyCoordinates());
		ALL.add(new UtilMods.FastPlace());
		ALL.add(new UtilMods.HotbarRefill());
		ALL.add(new UtilMods.InventoryCleaner());
		ALL.add(new UtilMods.ClickFriend());
		// Misc
		ALL.add(new MiscMods.AutoFirework());
		ALL.add(new MiscMods.AutoMine());
		ALL.add(new MiscMods.AutoTpa());
		ALL.add(new MiscMods.CordSnapper());
		ALL.add(new MiscMods.ElytraGlide());
		ALL.add(new MiscMods.KeyPearl());
		ALL.add(new MiscMods.NameProtect());
		ALL.add(new MiscMods.PearlBoost());
		ALL.add(new MiscMods.QuickMacro());
		ALL.add(new MiscMods.TridentBoost());
		// Donut
		ALL.add(new DonutMods.ChunkFinder());
		ALL.add(new DonutMods.NetheriteFinder());
		ALL.add(new DonutMods.RtpBaseFinder());
		ALL.add(new DonutMods.RtpEndBaseFinder());
		ALL.add(new DonutMods.TunnelBase());
		ALL.add(new DonutMods.TunnelBaseFinder());
		ALL.add(new DonutMods.SpawnerProtection());
		ALL.add(new DonutMods.AntiTrap());
		ALL.add(new DonutMods.BoneDropper());
		ALL.add(new DonutMods.ShulkerDropper());
		ALL.add(new DonutMods.AutoSell());
		ALL.add(new DonutMods.AutoSpawnerSell());
		ALL.add(new DonutMods.AuctionSniper());

		// Bots
		ALL.add(new BotMods.MacePvpBot());
		ALL.add(new BotMods.SwordPvpBot());
		ALL.add(new BotMods.SchematicBuilderBot());

		for (Module m : ALL) m.settings.add(0, new Setting.Key(m));
	}

	public static List<Module> of(Category c) {
		List<Module> l = new ArrayList<>();
		for (Module m : ALL) if (m.category == c) l.add(m);
		l.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		return l;
	}

	public static void tick(Minecraft mc) {
		if (mc.screen == null && mc.player != null) {
			for (Module m : ALL) {
				if (m.bind < 0) continue;
				boolean d = Keys.down(m.bind);
				if (d && !keyState.getOrDefault(m, false)) m.toggle();
				keyState.put(m, d);
			}
		}
		for (Module m : new ArrayList<>(ALL)) {
			if (!m.enabled) continue;
			try { m.onTick(mc); } catch (Exception ex) { System.err.println("[BrickClient] " + m.name + " tick: " + ex); }
		}
	}

	public static void fireAttack(Entity e) {
		for (Module m : ALL) if (m.enabled) { try { m.onAttack(e); } catch (Exception ex) { System.err.println("[BrickClient] " + m.name + ": " + ex); } }
	}

	public static void fireUseBlock(BlockHitResult h) {
		for (Module m : ALL) if (m.enabled) { try { m.onUseBlock(h); } catch (Exception ex) { System.err.println("[BrickClient] " + m.name + ": " + ex); } }
	}

	public static void fireChat(String s) {
		for (Module m : ALL) if (m.enabled) { try { m.onChat(s); } catch (Exception ex) { System.err.println("[BrickClient] " + m.name + ": " + ex); } }
	}

	public static Component modifyChat(Component c) {
		for (Module m : ALL) if (m.enabled) { try { c = m.modifyChat(c); } catch (Exception ex) { System.err.println("[BrickClient] " + m.name + ": " + ex); } }
		return c;
	}

	public static void shutdown() { for (Module m : ALL) m.onShutdown(); }
	public static void disableAll() { for (Module m : ALL) m.setEnabled(false); }

	public static JsonObject save() {
		JsonObject root = new JsonObject();
		for (Module m : ALL) {
			JsonObject o = new JsonObject();
			o.addProperty("enabled", m.enabled && !(m instanceof ActionModule));
			o.addProperty("bind", m.bind);
			JsonObject s = new JsonObject();
			for (Setting st : m.settings) { JsonElement e = st.save(); if (e != null) s.add(st.name, e); }
			o.add("settings", s);
			root.add(m.name, o);
		}
		return root;
	}

	public static void load(JsonObject root) {
		for (Module m : ALL) {
			if (!root.has(m.name)) continue;
			JsonObject o = root.getAsJsonObject(m.name);
			if (o.has("enabled") && !(m instanceof ActionModule)) m.enabled = o.get("enabled").getAsBoolean(); // ticks apply state
			if (o.has("bind")) m.bind = o.get("bind").getAsInt();
			if (o.has("settings")) {
				JsonObject s = o.getAsJsonObject("settings");
				for (Setting st : m.settings) if (s.has(st.name)) { try { st.load(s.get(st.name)); } catch (Exception ignored) {} }
			}
		}
	}

	/** Loads a saved config at runtime: runs enable/disable hooks so modules start and stop cleanly. */
	public static void applyProfile(JsonObject root) {
		for (Module m : ALL) {
			if (!root.has(m.name)) continue;
			JsonObject o = root.getAsJsonObject(m.name);
			boolean want = o.has("enabled") && o.get("enabled").getAsBoolean() && !(m instanceof ActionModule);
			if (o.has("bind")) m.bind = o.get("bind").getAsInt();
			if (o.has("settings")) {
				JsonObject s = o.getAsJsonObject("settings");
				for (Setting st : m.settings) if (s.has(st.name)) { try { st.load(s.get(st.name)); } catch (Exception ignored) {} }
			}
			if (m.enabled && !want) m.setEnabled(false);
			else if (!m.enabled && want && !(m instanceof ActionModule)) m.setEnabled(true);
		}
	}
}
