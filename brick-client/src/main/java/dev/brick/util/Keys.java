package dev.brick.util;

import org.lwjgl.glfw.GLFW;

public final class Keys {
	private Keys() {}

	/** "R" -> GLFW_KEY_R, "F6" -> GLFW_KEY_F6, "KP_1" -> GLFW_KEY_KP_1. Returns -1 if unknown. */
	public static int code(String name) {
		if (name == null || name.isEmpty()) return -1;
		try { return GLFW.class.getField("GLFW_KEY_" + name.trim().toUpperCase().replace(' ', '_')).getInt(null); }
		catch (Exception e) { return -1; }
	}

	public static String name(int key) {
		if (key < 0) return "None";
		for (var f : GLFW.class.getFields()) {
			if (!f.getName().startsWith("GLFW_KEY_")) continue;
			try { if (f.getInt(null) == key && key != GLFW.GLFW_KEY_UNKNOWN) return f.getName().substring(9).replace('_', ' '); } catch (Exception ignored) {}
		}
		return "Key " + key;
	}

	public static boolean down(int key) {
		long w = GLFW.glfwGetCurrentContext();
		return key >= 0 && w != 0 && GLFW.glfwGetKey(w, key) == GLFW.GLFW_PRESS;
	}
}
