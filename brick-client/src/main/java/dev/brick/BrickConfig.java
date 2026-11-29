package dev.brick;

import com.google.gson.*;
import dev.brick.gui.GeneralSettings;
import dev.brick.module.ModuleManager;
import dev.brick.util.Friends;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.*;
import java.util.*;

public final class BrickConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static int theme = 0;
	public static String imagePath = "";
	public static String schematicPath = "";
	/** Edit these in config/brickclient.json. Empty means "not set". */
	public static final Map<String, String> social = new LinkedHashMap<>();
	/** Quick Macro entries: {key name, command}. Edit in config/brickclient.json. */
	public static final List<String[]> macros = new ArrayList<>();
	static {
		social.put("Discord", ""); social.put("Website", ""); social.put("GitHub", ""); social.put("YouTube", "");
		macros.add(new String[]{"F6", "/home"});
	}
	private static boolean loading;

	private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("brickclient.json"); }
	private static Path profileDir() { return FabricLoader.getInstance().getConfigDir().resolve("brickclient-configs"); }

	public static void load() {
		loading = true;
		try {
			Path p = path();
			if (Files.exists(p)) {
				JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
				if (o.has("theme")) theme = o.get("theme").getAsInt();
				if (o.has("imagePath")) imagePath = o.get("imagePath").getAsString();
				if (o.has("schematicPath")) schematicPath = o.get("schematicPath").getAsString();
				if (o.has("social")) for (var e : o.getAsJsonObject("social").entrySet()) social.put(e.getKey(), e.getValue().getAsString());
				if (o.has("friends")) { List<String> f = new ArrayList<>(); for (JsonElement e : o.getAsJsonArray("friends")) f.add(e.getAsString()); Friends.setAll(f); }
				if (o.has("macros")) {
					macros.clear();
					for (JsonElement e : o.getAsJsonArray("macros")) { JsonObject m = e.getAsJsonObject(); macros.add(new String[]{m.get("key").getAsString(), m.get("command").getAsString()}); }
				}
				if (o.has("general")) GeneralSettings.load(o.getAsJsonObject("general"));
				if (o.has("modules")) ModuleManager.load(o.getAsJsonObject("modules"));
			}
		} catch (Exception ex) {
			System.err.println("[BrickClient] config load failed: " + ex);
		} finally { loading = false; }
	}

	public static void save() {
		if (loading) return;
		try {
			JsonObject o = new JsonObject();
			o.addProperty("theme", theme);
			o.addProperty("imagePath", imagePath);
			o.addProperty("schematicPath", schematicPath);
			JsonObject s = new JsonObject();
			social.forEach(s::addProperty);
			o.add("social", s);
			JsonArray fr = new JsonArray();
			for (String f : Friends.all()) fr.add(f);
			o.add("friends", fr);
			JsonArray ma = new JsonArray();
			for (String[] m : macros) { JsonObject j = new JsonObject(); j.addProperty("key", m[0]); j.addProperty("command", m[1]); ma.add(j); }
			o.add("macros", ma);
			o.add("general", GeneralSettings.save());
			o.add("modules", ModuleManager.save());
			Files.writeString(path(), GSON.toJson(o));
		} catch (Exception ex) {
			System.err.println("[BrickClient] config save failed: " + ex);
		}
	}

	// ---------------------------------------------------------------- named configs (module state only)
	public static List<String> profiles() {
		List<String> out = new ArrayList<>();
		try {
			if (Files.isDirectory(profileDir()))
				try (var st = Files.list(profileDir())) { st.forEach(f -> { String n = f.getFileName().toString(); if (n.endsWith(".json")) out.add(n.substring(0, n.length() - 5)); }); }
		} catch (Exception ignored) {}
		Collections.sort(out);
		return out;
	}

	public static String nextProfileName() {
		var have = profiles();
		for (int i = 1; ; i++) if (!have.contains("config-" + i)) return "config-" + i;
	}

	public static void saveProfile(String name) {
		try {
			Files.createDirectories(profileDir());
			Files.writeString(profileDir().resolve(name + ".json"), GSON.toJson(ModuleManager.save()));
		} catch (Exception ex) { System.err.println("[BrickClient] profile save failed: " + ex); }
	}

	public static void loadProfile(String name) {
		try {
			JsonObject o = JsonParser.parseString(Files.readString(profileDir().resolve(name + ".json"))).getAsJsonObject();
			ModuleManager.applyProfile(o);
			save();
		} catch (Exception ex) { System.err.println("[BrickClient] profile load failed: " + ex); }
	}

	public static void deleteProfile(String name) {
		try { Files.deleteIfExists(profileDir().resolve(name + ".json")); } catch (Exception ignored) {}
	}
}
