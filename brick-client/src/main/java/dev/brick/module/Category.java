package dev.brick.module;

public enum Category {
	COMBAT("Combat"), MOVEMENT("Movement"), VISUALS("Visuals"), UTIL("Util"), MISC("Misc"), DONUT("Donut"), BOTS("Bots");
	public final String label;
	Category(String l) { label = l; }
}
