package dev.brick.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.brick.BrickConfig;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

public abstract class Setting {
	public final String name;
	public Supplier<Boolean> visible = () -> true;
	public Runnable onChange = () -> {};

	protected Setting(String name) { this.name = name; }
	public boolean isVisible() { return visible.get(); }

	@SuppressWarnings("unchecked")
	public <T extends Setting> T showIf(Supplier<Boolean> s) { visible = s; return (T) this; }
	@SuppressWarnings("unchecked")
	public <T extends Setting> T then(Runnable r) { onChange = r; return (T) this; }

	protected void changed() { onChange.run(); BrickConfig.save(); }
	public JsonElement save() { return null; }
	public void load(JsonElement e) {}

	public static class Bool extends Setting {
		public boolean value; public float anim;
		public Bool(String n, boolean def) { super(n); value = def; anim = def ? 1 : 0; }
		public void set(boolean v) { value = v; changed(); }
		@Override public JsonElement save() { return new JsonPrimitive(value); }
		@Override public void load(JsonElement e) { value = e.getAsBoolean(); anim = value ? 1 : 0; }
	}

	public static class Num extends Setting {
		public double value, min, max, step; public String suffix;
		public Num(String n, double min, double max, double step, double def, String suffix) {
			super(n); this.min = min; this.max = max; this.step = step; this.value = def; this.suffix = suffix;
		}
		public void setFraction(double f) {
			f = Math.max(0, Math.min(1, f));
			double v = Math.round((min + (max - min) * f) / step) * step;
			value = Math.max(min, Math.min(max, v));
			changed();
		}
		public float fraction() { return (float) ((value - min) / (max - min)); }
		public String format() {
			return (step >= 1 ? String.valueOf((int) Math.round(value)) : String.format(Locale.ROOT, "%.2f", value)) + suffix;
		}
		public float f() { return (float) value; }
		public int i() { return (int) Math.round(value); }
		@Override public JsonElement save() { return new JsonPrimitive(value); }
		@Override public void load(JsonElement e) { value = Math.max(min, Math.min(max, e.getAsDouble())); }
	}

	public static class Mode extends Setting {
		public final List<String> modes; public int index;
		public Mode(String n, String def, String... modes) { super(n); this.modes = List.of(modes); index = Math.max(0, this.modes.indexOf(def)); }
		public String get() { return modes.get(index); }
		public void next(int dir) { index = Math.floorMod(index + dir, modes.size()); changed(); }
		@Override public JsonElement save() { return new JsonPrimitive(get()); }
		@Override public void load(JsonElement e) { int i = modes.indexOf(e.getAsString()); if (i >= 0) index = i; }
	}

	public static class Action extends Setting {
		public final Runnable run;
		public Action(String label, Runnable run) { super(label); this.run = run; }
	}

	/** Keybind row. The key itself is stored on the module and saved with it. */
	public static class Key extends Setting {
		public final dev.brick.module.Module owner;
		public Key(dev.brick.module.Module owner) { super("Keybind"); this.owner = owner; }
	}

	public static class Info extends Setting {
		public final Supplier<String> text;
		public Info(String n, Supplier<String> text) { super(n); this.text = text; }
	}
}
