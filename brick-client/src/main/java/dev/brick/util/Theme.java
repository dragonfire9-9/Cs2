package dev.brick.util;

import dev.brick.BrickConfig;

public final class Theme {
	public record T(String name, int a, int b) {}
	public static final T[] ALL = {
		new T("Brick Ember", 0xFFFF8A1F, 0xFFFF5A0A),
		new T("Corz Purple", 0xFFE02BF5, 0xFF8B3DFF),
		new T("Corz Cyan", 0xFF22D3EE, 0xFF3B82F6),
		new T("Brick Red", 0xFFE0573A, 0xFFF59E5B),
		new T("Violet", 0xFF8B5CF6, 0xFFEC4899),
		new T("Ocean", 0xFF38BDF8, 0xFF6366F1),
		new T("Mint", 0xFF34D399, 0xFF22D3EE),
		new T("Amber", 0xFFFBBF24, 0xFFF97316),
		new T("Rose", 0xFFFB7185, 0xFFF43F5E),
		new T("Mono", 0xFFE5E7EB, 0xFF9CA3AF)
	};
	public static T cur() { return ALL[Math.floorMod(BrickConfig.theme, ALL.length)]; }
	public static int c1() { return cur().a(); }
	public static int c2() { return cur().b(); }
	private Theme() {}
}
