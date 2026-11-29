package dev.brick.util;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public final class Friends {
	private static final Set<String> NAMES = Collections.synchronizedSet(new TreeSet<>());
	private Friends() {}
	public static boolean is(String name) { return name != null && NAMES.contains(name.toLowerCase(Locale.ROOT)); }
	public static void add(String name) { NAMES.add(name.toLowerCase(Locale.ROOT)); dev.brick.BrickConfig.save(); }
	public static void remove(String name) { NAMES.remove(name.toLowerCase(Locale.ROOT)); dev.brick.BrickConfig.save(); }
	public static void toggle(String name) { if (is(name)) remove(name); else add(name); }
	public static Set<String> all() { synchronized (NAMES) { return new TreeSet<>(NAMES); } }
	public static void setAll(Iterable<String> names) { NAMES.clear(); for (String n : names) NAMES.add(n.toLowerCase(Locale.ROOT)); }
}
