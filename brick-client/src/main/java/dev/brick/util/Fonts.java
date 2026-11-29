package dev.brick.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * All custom-font access lives here. If a Mojang rename breaks the build,
 * the Style / FontDescription / Identifier lines are the only place to fix.
 */
public final class Fonts {
	private static final Style STYLE = Style.EMPTY.withFont(
		new FontDescription.Resource(Identifier.fromNamespaceAndPath("brickclient", "brick")));

	private static final Style BOLD = Style.EMPTY.withFont(
		new FontDescription.Resource(Identifier.fromNamespaceAndPath("brickclient", "brick_bold")));

	private Fonts() {}

	public static Component b(String s) { return Component.literal(s).withStyle(BOLD); }
	public static int widthBold(String s) { return Minecraft.getInstance().font.width(b(s)); }

	public static void drawBold(GuiGraphics g, String s, int x, int y, int color) {
		g.drawString(Minecraft.getInstance().font, b(s), x, y, color, false);
	}

	public static void drawBoldScaled(GuiGraphics g, String s, int x, int y, int color, float scale) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		drawBold(g, s, 0, 0, color);
		g.pose().popMatrix();
	}

	public static Component c(String s) { return Component.literal(s).withStyle(STYLE); }
	public static int width(String s) { return Minecraft.getInstance().font.width(c(s)); }

	public static void draw(GuiGraphics g, String s, int x, int y, int color) {
		g.drawString(Minecraft.getInstance().font, c(s), x, y, color, false);
	}

	public static void center(GuiGraphics g, String s, int cx, int y, int color) {
		draw(g, s, cx - width(s) / 2, y, color);
	}

	public static void drawScaled(GuiGraphics g, String s, int x, int y, int color, float scale) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		draw(g, s, 0, 0, color);
		g.pose().popMatrix();
	}

	public static String trim(String s, int maxW) {
		if (width(s) <= maxW) return s;
		while (s.length() > 1 && width(s + "...") > maxW) s = s.substring(0, s.length() - 1);
		return s + "...";
	}
}
