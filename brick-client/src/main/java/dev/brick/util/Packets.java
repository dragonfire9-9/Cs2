package dev.brick.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import java.lang.reflect.Constructor;

/** Position packets are built by reflection because the constructor signature changed between versions. */
public final class Packets {
	private static Constructor<?> posCtor;
	private Packets() {}

	public static void pos(double x, double y, double z, boolean ground) {
		try {
			if (posCtor == null) {
				for (Constructor<?> c : ServerboundMovePlayerPacket.Pos.class.getConstructors()) {
					Class<?>[] t = c.getParameterTypes();
					if (t.length >= 4 && t[0] == double.class && t[3] == boolean.class) { posCtor = c; break; }
				}
			}
			if (posCtor == null) return;
			Object[] args = posCtor.getParameterCount() == 5 ? new Object[]{x, y, z, ground, false} : new Object[]{x, y, z, ground};
			send((Packet<?>) posCtor.newInstance(args));
		} catch (Throwable t) { System.err.println("[BrickClient] pos packet failed: " + t); }
	}

	public static void send(Packet<?> p) {
		var con = Minecraft.getInstance().getConnection();
		if (con != null) con.send(p);
	}
}
