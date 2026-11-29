package dev.brick.gui;

import dev.brick.setting.Setting;
import dev.brick.setting.Setting.*;
import dev.brick.util.Notify;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.GameType;

import java.net.InetAddress;
import java.util.List;
import java.util.Locale;

/** Opens the current singleplayer world to other players on your network (LAN). */
public final class HostWorld {
	public static final Mode MODE = new Mode("Guests Play In", "Survival", "Survival", "Creative", "Adventure", "Spectator");
	public static final Bool CHEATS = new Bool("Allow Cheats", false);
	public static final Num PORT = new Num("Port", 1024, 65535, 1, 25565, "");
	public static final Action OPEN = new Action("Open World", HostWorld::open);
	public static final Info STATUS = new Info("Status", HostWorld::status);
	public static final Info ADDRESS = new Info("Same Network", HostWorld::address);
	public static final Action COPY = new Action("Copy Address", () -> { Minecraft.getInstance().keyboardHandler.setClipboard(address()); Notify.chat("Copied " + address()); });
	public static final List<Setting> LIST = List.of(STATUS, MODE, CHEATS, PORT, OPEN, ADDRESS, COPY);

	private HostWorld() {}

	static boolean live() {
		var s = Minecraft.getInstance().getSingleplayerServer();
		return s != null && s.isPublished();
	}

	static String status() {
		var mc = Minecraft.getInstance();
		return live() ? "LIVE" : mc.getSingleplayerServer() == null ? "Offline (open a singleplayer world)" : "Not shared yet";
	}

	static String address() {
		try { return InetAddress.getLocalHost().getHostAddress() + ":" + PORT.i(); } catch (Exception e) { return "unknown:" + PORT.i(); }
	}

	static void open() {
		var srv = Minecraft.getInstance().getSingleplayerServer();
		if (srv == null) { Notify.chat("Open a singleplayer world first."); return; }
		try {
			GameType gt = GameType.byName(MODE.get().toLowerCase(Locale.ROOT), GameType.SURVIVAL);
			boolean ok = srv.publishServer(gt, CHEATS.value, PORT.i());
			Notify.chat(ok ? "Hosting on " + address() : "Could not open the world (port in use?)");
		} catch (Throwable t) { Notify.chat("Could not open the world: " + t.getClass().getSimpleName()); }
	}
}
