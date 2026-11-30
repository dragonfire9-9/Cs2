package com.cataclysm.disasters.client.anim;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.io.Reader;
import java.util.*;

/**
 * A Bedrock-format animation exported from Blockbench: per-bone rotation/position/scale keyframe channels with
 * linear, step or Catmull-Rom interpolation, plus a timeline of named events (sounds, screen activation, menu).
 */
public class AnimationClip {
    public enum Lerp { LINEAR, CATMULLROM, STEP }

    record Key(float time, float x, float y, float z, Lerp lerp) {}

    static final class Channel {
        final List<Key> keys = new ArrayList<>();

        void sample(float t, float[] out) {
            if (keys.isEmpty()) return;
            if (t <= keys.get(0).time) { Key k = keys.get(0); out[0] = k.x; out[1] = k.y; out[2] = k.z; return; }
            Key last = keys.get(keys.size() - 1);
            if (t >= last.time) { out[0] = last.x; out[1] = last.y; out[2] = last.z; return; }
            int i = 0;
            while (i < keys.size() - 1 && keys.get(i + 1).time < t) i++;
            Key a = keys.get(i), b = keys.get(i + 1);
            float u = (t - a.time) / Math.max(1e-6f, b.time - a.time);
            if (a.lerp == Lerp.STEP) { out[0] = a.x; out[1] = a.y; out[2] = a.z; return; }
            if (a.lerp == Lerp.CATMULLROM || b.lerp == Lerp.CATMULLROM) {
                Key p0 = keys.get(Math.max(0, i - 1)), p3 = keys.get(Math.min(keys.size() - 1, i + 2));
                out[0] = catmull(p0.x, a.x, b.x, p3.x, u);
                out[1] = catmull(p0.y, a.y, b.y, p3.y, u);
                out[2] = catmull(p0.z, a.z, b.z, p3.z, u);
                return;
            }
            out[0] = a.x + (b.x - a.x) * u; out[1] = a.y + (b.y - a.y) * u; out[2] = a.z + (b.z - a.z) * u;
        }

        static float catmull(float p0, float p1, float p2, float p3, float t) {
            float t2 = t * t, t3 = t2 * t;
            return 0.5f * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
        }
    }

    static final class BoneTrack { Channel rot, pos, scale; }

    public final String name;
    public final float length;
    public final boolean loop;
    final Map<String, BoneTrack> tracks = new HashMap<>();
    /** Sorted timeline events. */
    public final TreeMap<Float, String> events = new TreeMap<>();

    AnimationClip(String name, float length, boolean loop) { this.name = name; this.length = length; this.loop = loop; }

    public static Map<String, AnimationClip> load(ResourceLocation id) {
        try {
            var res = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id);
            try (Reader r = new InputStreamReader(res.open())) {
                return parse(JsonParser.parseReader(r).getAsJsonObject());
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to load animations " + id, e);
        }
    }

    public static Map<String, AnimationClip> parse(JsonObject root) {
        Map<String, AnimationClip> out = new LinkedHashMap<>();
        for (var entry : root.getAsJsonObject("animations").entrySet()) {
            JsonObject a = entry.getValue().getAsJsonObject();
            String full = entry.getKey();
            String shortName = full.substring(full.lastIndexOf('.') + 1);
            boolean loop = a.has("loop") && a.get("loop").isJsonPrimitive() && a.get("loop").getAsJsonPrimitive().isBoolean() && a.get("loop").getAsBoolean();
            AnimationClip clip = new AnimationClip(shortName, a.get("animation_length").getAsFloat(), loop);
            if (a.has("bones")) {
                for (var be : a.getAsJsonObject("bones").entrySet()) {
                    BoneTrack tr = new BoneTrack();
                    JsonObject b = be.getValue().getAsJsonObject();
                    if (b.has("rotation")) tr.rot = channel(b.get("rotation"), true, false);
                    if (b.has("position")) tr.pos = channel(b.get("position"), false, true);
                    if (b.has("scale")) tr.scale = channel(b.get("scale"), false, false);
                    clip.tracks.put(be.getKey(), tr);
                }
            }
            if (a.has("timeline")) for (var te : a.getAsJsonObject("timeline").entrySet()) clip.events.put(Float.parseFloat(te.getKey()), te.getValue().getAsString());
            out.put(shortName, clip);
        }
        return out;
    }

    private static Channel channel(JsonElement e, boolean rotation, boolean position) {
        Channel c = new Channel();
        for (var k : e.getAsJsonObject().entrySet()) {
            float time = Float.parseFloat(k.getKey());
            JsonElement v = k.getValue();
            Lerp lerp = Lerp.LINEAR;
            JsonElement arr = v;
            if (v.isJsonObject()) {
                JsonObject o = v.getAsJsonObject();
                arr = o.has("post") ? o.get("post") : o.get("pre");
                if (o.has("lerp_mode")) lerp = switch (o.get("lerp_mode").getAsString()) { case "catmullrom" -> Lerp.CATMULLROM; case "step" -> Lerp.STEP; default -> Lerp.LINEAR; };
            }
            var a = arr.getAsJsonArray();
            float x = a.get(0).getAsFloat(), y = a.get(1).getAsFloat(), z = a.get(2).getAsFloat();
            if (rotation) { x = -x; y = -y; } // Bedrock -> Blockbench space
            if (position) x = -x;
            c.keys.add(new Key(time, x, y, z, lerp));
        }
        c.keys.sort(Comparator.comparingDouble(Key::time));
        return c;
    }

    private final float[] tmp = new float[3];

    /** Writes this clip's pose at time t into the given pose map (bones without tracks are left at rest). */
    public void sample(float t, Map<String, BonePose> out) {
        if (loop && length > 0) t = t % length;
        for (var e : tracks.entrySet()) {
            BonePose p = out.computeIfAbsent(e.getKey(), k -> new BonePose());
            p.reset();
            BoneTrack tr = e.getValue();
            if (tr.rot != null) { tr.rot.sample(t, tmp); p.rx = tmp[0]; p.ry = tmp[1]; p.rz = tmp[2]; }
            if (tr.pos != null) { tr.pos.sample(t, tmp); p.px = tmp[0]; p.py = tmp[1]; p.pz = tmp[2]; }
            if (tr.scale != null) { tr.scale.sample(t, tmp); p.sx = tmp[0]; p.sy = tmp[1]; p.sz = tmp[2]; }
        }
    }

    public Set<String> boneNames() { return tracks.keySet(); }
}
