package dev.brick.module;

import dev.brick.BrickConfig;
import dev.brick.setting.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;

public abstract class Module {
	public final String name, desc;
	public final Category category;
	public boolean enabled;
	public int bind = -1;
	public float anim;
	public final List<Setting> settings = new ArrayList<>();

	protected Module(String name, String desc, Category category) { this.name = name; this.desc = desc; this.category = category; }

	protected static Minecraft mc() { return Minecraft.getInstance(); }
	protected <T extends Setting> T add(T s) { settings.add(s); return s; }

	public void toggle() { setEnabled(!enabled); }
	public void setEnabled(boolean e) {
		if (e == enabled) return;
		enabled = e;
		try { if (e) onEnable(); else onDisable(); } catch (Exception ex) { System.err.println("[BrickClient] " + name + ": " + ex); }
		BrickConfig.save();
	}

	public void onEnable() {}
	public void onDisable() {}
	public void onTick(Minecraft mc) {}
	/** Called just before the local player attacks an entity. */
	public void onAttack(Entity target) {}
	/** Called when the local player right-clicks a block. */
	public void onUseBlock(BlockHitResult hit) {}
	/** Called for every game chat message received. */
	public void onChat(String message) {}
	/** May rewrite an incoming chat message. */
	public Component modifyChat(Component c) { return c; }
	/** Draw HUD content (only called while enabled). */
	public void renderHud(GuiGraphics g, int w, int h) {}
	/** Short text shown next to the name in the HUD module list. */
	public String hudInfo() { return null; }
	/** Called when the game closes, to undo anything that would otherwise be saved into vanilla options. */
	public void onShutdown() { if (enabled) onDisable(); }
}
