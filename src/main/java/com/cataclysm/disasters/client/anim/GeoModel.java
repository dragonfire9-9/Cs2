package com.cataclysm.disasters.client.anim;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.io.Reader;
import java.util.*;
import java.util.function.Function;

/**
 * Runtime loader and renderer for Blockbench / Bedrock geometry ({@code *.geo.json}). Bones form a hierarchy
 * with pivots and default rotations; cubes use per-face UVs. Bedrock stores X mirrored, so geometry is
 * converted back into Blockbench model space on load.
 */
public class GeoModel {
    public static final class Face {
        final int dir; // 0 north,1 east,2 south,3 west,4 up,5 down
        final float u0, v0, u1, v1;
        Face(int dir, float u0, float v0, float u1, float v1) { this.dir = dir; this.u0 = u0; this.v0 = v0; this.u1 = u1; this.v1 = v1; }
    }

    public static final class Cube {
        public final Vector3f from, to;
        final List<Face> faces = new ArrayList<>();
        Cube(Vector3f from, Vector3f to) { this.from = from; this.to = to; }
    }

    public static final class Bone {
        public final String name;
        public final Vector3f pivot;
        public final Vector3f rotation; // degrees, Blockbench space
        public final String texture;
        public Bone parent;
        public final List<Bone> children = new ArrayList<>();
        public final List<Cube> cubes = new ArrayList<>();
        Bone(String name, Vector3f pivot, Vector3f rotation, String texture) { this.name = name; this.pivot = pivot; this.rotation = rotation; this.texture = texture; }
    }

    public final Map<String, Bone> bones = new LinkedHashMap<>();
    public final List<Bone> roots = new ArrayList<>();
    public float texW = 128, texH = 128;

    public static GeoModel load(ResourceLocation id) {
        try {
            var res = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id);
            try (Reader r = new InputStreamReader(res.open())) {
                return parse(JsonParser.parseReader(r).getAsJsonObject());
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to load geometry " + id, e);
        }
    }

    static Vector3f vec(JsonElement e) {
        if (e == null) return new Vector3f();
        JsonArray a = e.getAsJsonArray();
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    public static GeoModel parse(JsonObject root) {
        GeoModel m = new GeoModel();
        JsonObject geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geo.getAsJsonObject("description");
        m.texW = desc.get("texture_width").getAsFloat();
        m.texH = desc.get("texture_height").getAsFloat();
        Map<String, String> parents = new HashMap<>();
        for (JsonElement be : geo.getAsJsonArray("bones")) {
            JsonObject b = be.getAsJsonObject();
            Vector3f pivot = vec(b.get("pivot"));
            pivot.x = -pivot.x;
            Vector3f rot = vec(b.get("rotation"));
            rot.x = -rot.x; rot.y = -rot.y;
            String tex = b.has("nd_texture") ? b.get("nd_texture").getAsString() : "device";
            Bone bone = new Bone(b.get("name").getAsString(), pivot, rot, tex);
            if (b.has("parent")) parents.put(bone.name, b.get("parent").getAsString());
            if (b.has("cubes")) {
                for (JsonElement ce : b.getAsJsonArray("cubes")) {
                    JsonObject c = ce.getAsJsonObject();
                    Vector3f origin = vec(c.get("origin")), size = vec(c.get("size"));
                    float inflate = c.has("inflate") ? c.get("inflate").getAsFloat() : 0;
                    Vector3f from = new Vector3f(-(origin.x + size.x), origin.y, origin.z).sub(inflate, inflate, inflate);
                    Vector3f to = new Vector3f(-origin.x, origin.y + size.y, origin.z + size.z).add(inflate, inflate, inflate);
                    Cube cube = new Cube(from, to);
                    JsonObject uv = c.getAsJsonObject("uv");
                    String[] names = {"north", "east", "south", "west", "up", "down"};
                    for (int i = 0; i < 6; i++) {
                        if (!uv.has(names[i])) continue;
                        JsonObject f = uv.getAsJsonObject(names[i]);
                        JsonArray p = f.getAsJsonArray("uv"), s = f.getAsJsonArray("uv_size");
                        float u0 = p.get(0).getAsFloat(), v0 = p.get(1).getAsFloat();
                        cube.faces.add(new Face(i, u0 / m.texW, v0 / m.texH, (u0 + s.get(0).getAsFloat()) / m.texW, (v0 + s.get(1).getAsFloat()) / m.texH));
                    }
                    bone.cubes.add(cube);
                }
            }
            m.bones.put(bone.name, bone);
        }
        for (Bone b : m.bones.values()) {
            String p = parents.get(b.name);
            if (p != null && m.bones.containsKey(p)) { b.parent = m.bones.get(p); b.parent.children.add(b); }
            else m.roots.add(b);
        }
        return m;
    }

    public Bone bone(String name) { return bones.get(name); }

    // ------------------------------------------------------------------ rendering

    /** Per-bone animated transform (Blockbench semantics: position offset, rotation added to default, scale). */
    public interface PoseSource {
        BonePose get(String bone);
    }

    public interface BoneRenderer {
        /** Return the consumer for this bone or null to skip rendering its cubes (children still render). */
        VertexConsumer consumer(Bone bone);
        default int light(Bone bone) { return 0xF000F0; }
        default int color(Bone bone) { return 0xFFFFFFFF; }
        default void afterBone(Bone bone, PoseStack pose) {}
        default boolean skip(Bone bone) { return false; }
    }

    public void render(PoseStack pose, PoseSource poses, BoneRenderer renderer) {
        for (Bone b : roots) renderBone(b, pose, poses, renderer);
    }

    public static void applyBoneTransform(PoseStack pose, Bone b, BonePose p) {
        float px = b.pivot.x / 16f, py = b.pivot.y / 16f, pz = b.pivot.z / 16f;
        if (p != null) pose.translate(p.px / 16f, p.py / 16f, p.pz / 16f);
        pose.translate(px, py, pz);
        float rx = b.rotation.x + (p != null ? p.rx : 0), ry = b.rotation.y + (p != null ? p.ry : 0), rz = b.rotation.z + (p != null ? p.rz : 0);
        if (rz != 0) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        if (ry != 0) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rx != 0) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (p != null && (p.sx != 1 || p.sy != 1 || p.sz != 1)) pose.scale(Math.max(1e-4f, p.sx), Math.max(1e-4f, p.sy), Math.max(1e-4f, p.sz));
        pose.translate(-px, -py, -pz);
    }

    private void renderBone(Bone b, PoseStack pose, PoseSource poses, BoneRenderer r) {
        if (r.skip(b)) return;
        BonePose p = poses.get(b.name);
        if (p != null && p.sx <= 0.001f) return;
        pose.pushPose();
        applyBoneTransform(pose, b, p);
        VertexConsumer vc = b.cubes.isEmpty() ? null : r.consumer(b);
        if (vc != null) {
            int light = r.light(b), color = r.color(b);
            for (Cube c : b.cubes) renderCube(pose.last(), vc, c, light, color);
        }
        r.afterBone(b, pose);
        for (Bone child : b.children) renderBone(child, pose, poses, r);
        pose.popPose();
    }

    private static final float[][] NORMALS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    /** Face UV convention: outside view, (u0,v0) top-left with +Y up for side faces (Java block model style). */
    public static void renderCube(PoseStack.Pose pose, VertexConsumer vc, Cube c, int light, int color) {
        float x0 = c.from.x / 16f, y0 = c.from.y / 16f, z0 = c.from.z / 16f;
        float x1 = c.to.x / 16f, y1 = c.to.y / 16f, z1 = c.to.z / 16f;
        for (Face f : c.faces) {
            float[] n = NORMALS[f.dir];
            // vertices: top-left, bottom-left, bottom-right, top-right (as seen from outside)
            float[][] q = switch (f.dir) {
                case 0 -> new float[][]{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}}; // north: left = +X
                case 2 -> new float[][]{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}}; // south: left = -X
                case 1 -> new float[][]{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}}; // east: left = +Z
                case 3 -> new float[][]{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}}; // west: left = -Z
                case 4 -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}}; // up: top = north
                default -> new float[][]{{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}}; // down
            };
            float[][] uv = {{f.u0, f.v0}, {f.u0, f.v1}, {f.u1, f.v1}, {f.u1, f.v0}};
            for (int i = 0; i < 4; i++) {
                vc.addVertex(pose, q[i][0], q[i][1], q[i][2]).setColor(color).setUv(uv[i][0], uv[i][1])
                        .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n[0], n[1], n[2]);
            }
        }
    }

    /** Model-space transform of a bone (used to attach the dynamic screen). */
    public Matrix4f boneMatrix(String name, PoseSource poses) {
        PoseStack ps = new PoseStack();
        Deque<Bone> chain = new ArrayDeque<>();
        for (Bone b = bones.get(name); b != null; b = b.parent) chain.push(b);
        for (Bone b : chain) applyBoneTransform(ps, b, poses.get(b.name));
        return new Matrix4f(ps.last().pose());
    }

    static Matrix3f unused() { return new Matrix3f(); }
    static <T> Function<T, T> id() { return t -> t; }
}
