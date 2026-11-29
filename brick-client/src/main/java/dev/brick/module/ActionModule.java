package dev.brick.module;

import net.minecraft.client.Minecraft;

/** A module that performs one action each time it is toggled or its key is pressed. */
public abstract class ActionModule extends Module {
	protected ActionModule(String name, String desc, Category c) { super(name, desc, c); }
	protected abstract void run(Minecraft mc);
	@Override public void toggle() {
		Minecraft m = mc();
		if (m.player == null) return;
		try { run(m); } catch (Exception ex) { System.err.println("[BrickClient] " + name + ": " + ex); }
	}
	@Override public void setEnabled(boolean e) { if (e) toggle(); }
}
