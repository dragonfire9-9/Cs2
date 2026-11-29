package dev.brick.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class Notify {
	private Notify() {}
	public static void chat(String s) {
		var p = Minecraft.getInstance().player;
		if (p != null) p.displayClientMessage(Component.literal("\u00a76[Brick] \u00a7f" + s), false);
	}
	public static void command(String cmd) {
		var con = Minecraft.getInstance().getConnection();
		if (con != null) con.sendCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd);
	}
}
