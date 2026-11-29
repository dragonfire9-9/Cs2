package dev.brick.util;

import dev.brick.BrickConfig;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;

public final class SchematicManager {
	public static Schematic loaded;
	public static String status = "No schematic loaded";
	private static boolean initial = true;

	private SchematicManager() {}

	public static void tick() {
		if (initial) { initial = false; if (!BrickConfig.schematicPath.isEmpty()) load(BrickConfig.schematicPath); }
	}

	public static void pick() {
		try (MemoryStack st = MemoryStack.stackPush()) {
			PointerBuffer f = st.mallocPointer(3);
			f.put(st.UTF8("*.schem")).put(st.UTF8("*.litematic")).put(st.UTF8("*.nbt")).flip();
			String r = TinyFileDialogs.tinyfd_openFileDialog("Pick a schematic", BrickConfig.schematicPath, f, "Schematics (.schem .litematic .nbt)", false);
			if (r != null) load(r);
		} catch (Throwable t) { status = "Dialog failed: " + t.getClass().getSimpleName(); }
	}

	public static void load(String path) {
		try {
			Schematic s = Schematic.load(Path.of(path));
			loaded = s;
			BrickConfig.schematicPath = path;
			status = s.name + "  " + s.sx + "x" + s.sy + "x" + s.sz + "  " + s.blocks.size() + " blocks";
			BrickConfig.save();
		} catch (Throwable t) {
			loaded = null;
			status = "Load failed: " + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : " (" + t.getMessage() + ")");
		}
	}

	public static void clear() { loaded = null; BrickConfig.schematicPath = ""; status = "No schematic loaded"; BrickConfig.save(); }
}
