package dev.brick.util;

import net.minecraft.client.gui.GuiGraphics;

/** Tiny 8x8 pixel glyphs for the sidebar (no texture files needed). */
public final class Icons {
	private Icons() {}

	public static final String[][] SHAPES = {
		// combat
		{"#......#", ".#....#.", "..#..#..", "...##...", "...##...", "..#..#..", ".#....#.", "#......#"},
		// movement
		{"...#....", "....#...", ".....#..", "########", ".....#..", "....#...", "...#....", "........"},
		// donut
		{"..####..", ".#....#.", "#......#", "#......#", "#......#", "#......#", ".#....#.", "..####.."},
		// visuals (eye)
		{"........", "..####..", ".#....#.", "#..##..#", "#..##..#", ".#....#.", "..####..", "........"},
		// util (gear)
		{"...##...", ".#.##.#.", "..####..", "##.##.##", "##.##.##", "..####..", ".#.##.#.", "...##..."},
		// misc (grid)
		{"###..###", "#.#..#.#", "###..###", "........", "###..###", "#.#..#.#", "###..###", "........"},
		// bots (robot)
		{"...##...", "...##...", ".######.", "#.#..#.#", "########", "#......#", ".######.", "..#..#.."},
		// settings (sliders)
		{"........", "######..", "..##....", "........", "..######", "....##..", "........", "........"},
		// configs (document)
		{".#####..", ".#...##.", ".#...###", ".#....#.", ".#.##.#.", ".#....#.", ".#....#.", ".######."},
		// theme (palette)
		{"..####..", ".#....#.", "#.#..#.#", "#......#", "#..#...#", "#.....##", ".#..##.#", "..####.."},
		// socials (people)
		{"..##....", ".####...", "..##.##.", "...####.", ".######.", ".######.", "........", "........"}
	};

	public static void draw(GuiGraphics g, int id, int x, int y, int color) {
		String[] s = SHAPES[Math.floorMod(id, SHAPES.length)];
		for (int r = 0; r < 8; r++)
			for (int c = 0; c < 8; c++)
				if (s[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
	}

	private static final String[] DIAMOND = {"...#...", "..###..", ".#####.", "#######", ".#####.", "..###..", "...#..."};

	public static void diamond(GuiGraphics g, int x, int y, int color) {
		for (int r = 0; r < 7; r++) for (int c = 0; c < 7; c++) if (DIAMOND[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
	}

	/** Round "i" info icon. */
	public static void info(GuiGraphics g, int x, int y, int ring, int bg) {
		Draw.round(g, x, y, 10, 10, 5, ring);
		Draw.round(g, x + 1, y + 1, 8, 8, 4, bg);
		g.fill(x + 4, y + 2, x + 6, y + 3, ring);
		g.fill(x + 4, y + 4, x + 6, y + 8, ring);
	}

	/** Small keyboard glyph shown when a module has no key bound. */
	public static void keybox(GuiGraphics g, int x, int y, int color, int bg) {
		Draw.round(g, x, y, 10, 8, 2, color);
		Draw.round(g, x + 1, y + 1, 8, 6, 1.5f, bg);
		g.fill(x + 3, y + 3, x + 7, y + 5, color);
	}
}
