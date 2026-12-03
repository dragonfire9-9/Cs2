package com.cataclysm.disasters.client.state;

import com.cataclysm.disasters.item.RemoteState;
import com.cataclysm.disasters.registry.ModComponents;
import com.cataclysm.disasters.registry.ModItems;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Client-side designation: where the remote is aimed (block or water surface under the crosshair, within the
 * server's range), the loaded disaster, and how many times each disaster has been fired from this client.
 */
public final class RemoteTargeting {
    private RemoteTargeting() {}

    public static Vec3 target;          // null when nothing in range
    public static double targetDistance;
    public static long noTargetAt;       // last time a fire was refused for lack of target
    private static Map<String, Integer> fired;

    public static boolean holdingRemote() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getMainHandItem().is(ModItems.DISASTER_REMOTE);
    }

    public static RemoteState loaded() {
        var p = Minecraft.getInstance().player;
        if (p == null) return RemoteState.DEFAULT;
        return p.getMainHandItem().getOrDefault(ModComponents.REMOTE_STATE, RemoteState.DEFAULT);
    }

    /** Raycast from the camera (fluids count, so the sea can be designated). */
    public static void update(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        target = null;
        if (mc.player == null || mc.level == null || !holdingRemote()) return;
        double range = ClientDisasterState.range;
        HitResult hit = mc.player.pick(range, partialTick, true);
        if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult bh) {
            target = Vec3.atBottomCenterOf(bh.getBlockPos().above());
            targetDistance = mc.player.getEyePosition(partialTick).distanceTo(hit.getLocation());
        }
    }

    // ------------------------------------------------------------------ fired counts (persisted per client)

    private static Path statsFile() { return FabricLoader.getInstance().getConfigDir().resolve("natural_disasters_stats.json"); }

    private static Map<String, Integer> fired() {
        if (fired == null) {
            fired = new HashMap<>();
            try {
                if (Files.exists(statsFile())) {
                    Map<String, Integer> m = new Gson().fromJson(Files.readString(statsFile()), new TypeToken<Map<String, Integer>>() {}.getType());
                    if (m != null) fired.putAll(m);
                }
            } catch (Exception ignored) {}
        }
        return fired;
    }

    public static int firedCount(String id) { return fired().getOrDefault(id, 0); }

    public static void recordFired(String id) {
        fired().merge(id, 1, Integer::sum);
        try { Files.writeString(statsFile(), new Gson().toJson(fired)); } catch (Exception ignored) {}
    }
}
