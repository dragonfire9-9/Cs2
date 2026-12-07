package com.cataclysm.disasters.client.state;

import com.cataclysm.disasters.disaster.Conditions;
import com.cataclysm.disasters.disaster.DisasterSnapshot;
import com.cataclysm.disasters.disaster.DisasterType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Client mirror of nearby disasters (interpolated), local conditions, countdown and alerts. */
public final class ClientDisasterState {
    public static final class Tracked {
        public DisasterSnapshot prev, cur;
        public long lastUpdate;
        public float clientAge;      // ticks since first seen (client)
        public float smoothStrength;
        public Object sound;         // managed by DisasterSoundManager

        public double x(float pt) { return Mth.lerp(pt, prev.x(), cur.x()); }
        public double y(float pt) { return Mth.lerp(pt, prev.y(), cur.y()); }
        public double z(float pt) { return Mth.lerp(pt, prev.z(), cur.z()); }
        public float e(int i, float pt) {
            float a = switch (i) { case 0 -> prev.e0(); case 1 -> prev.e1(); case 2 -> prev.e2(); default -> prev.e3(); };
            float b = switch (i) { case 0 -> cur.e0(); case 1 -> cur.e1(); case 2 -> cur.e2(); default -> cur.e3(); };
            return Mth.lerp(pt, a, b);
        }
        public DisasterType type() { return cur.disasterType(); }
        public int intensity() { return cur.intensity(); }
        public float radius() { return cur.radius(); }
        public Vec3 pos() { return new Vec3(cur.x(), cur.y(), cur.z()); }
        public double horizontalDistance(Vec3 p) { double dx = cur.x() - p.x, dz = cur.z() - p.z; return Math.sqrt(dx * dx + dz * dz); }
    }

    public static final Map<Integer, Tracked> DISASTERS = new LinkedHashMap<>();
    public static Conditions conditions = Conditions.empty();
    public static boolean terrainDamage = true;
    public static int range = 160;
    public static int countdownType = -1, countdownIntensity, countdownSeconds = -1;
    public static long countdownSetAt;
    public static String lastResult = "";
    public static boolean lastResultOk = true;
    public static long lastResultAt;

    public record AlertInfo(DisasterType type, int intensity, Vec3 pos, boolean natural, long time) {}
    public static final Deque<AlertInfo> ALERTS = new ArrayDeque<>();

    // interpolation runs on 4-tick sync intervals
    private static float interp;

    public static void accept(List<DisasterSnapshot> list) {
        Set<Integer> seen = new HashSet<>();
        long now = System.currentTimeMillis();
        for (DisasterSnapshot s : list) {
            seen.add(s.id());
            Tracked t = DISASTERS.get(s.id());
            if (t == null) {
                t = new Tracked();
                t.prev = s; t.cur = s;
                DISASTERS.put(s.id(), t);
                if (s.progress() < 0.03f) com.cataclysm.disasters.client.fx.CinematicFX.onArrival(t);
            } else {
                // continue from what is currently on screen (interp counts ticks since the last update)
                t.prev = interpolated(t, Mth.clamp(interp / 4f, 0, 1));
                t.cur = s;
            }
            t.lastUpdate = now;
        }
        DISASTERS.keySet().removeIf(id -> !seen.contains(id));
        interp = 0;
    }

    private static DisasterSnapshot interpolated(Tracked t, float k) {
        DisasterSnapshot a = t.prev, b = t.cur;
        return new DisasterSnapshot(b.id(), b.type(), b.intensity(), Mth.lerp(k, a.x(), b.x()), Mth.lerp(k, a.y(), b.y()), Mth.lerp(k, a.z(), b.z()),
                b.radius(), b.strength(), b.progress(), b.dirX(), b.dirZ(), Mth.lerp(k, a.e0(), b.e0()), Mth.lerp(k, a.e1(), b.e1()), Mth.lerp(k, a.e2(), b.e2()), Mth.lerp(k, a.e3(), b.e3()), b.natural(), b.fusedType(), b.fusedLeader());
    }

    /** Interpolation factor between the last two server snapshots (snapshots arrive every 4 ticks). */
    public static float interp(float partialTick) { return Mth.clamp((interp + partialTick) / 4f, 0, 1); }

    public static void tick() {
        interp = Math.min(4f, interp + 1);
        for (Tracked t : DISASTERS.values()) {
            t.clientAge++;
            t.smoothStrength += (t.cur.strength() - t.smoothStrength) * 0.08f;
        }
        if (countdownSeconds >= 0 && System.currentTimeMillis() - countdownSetAt > 2500) countdownSeconds = -1;
        while (!ALERTS.isEmpty() && System.currentTimeMillis() - ALERTS.peekFirst().time() > 12000) ALERTS.pollFirst();
    }

    public static void clear() {
        DISASTERS.clear();
        conditions = Conditions.empty();
        countdownSeconds = -1;
        ALERTS.clear();
    }

    public static Tracked nearest(Vec3 p) {
        Tracked best = null; double bd = Double.MAX_VALUE;
        for (Tracked t : DISASTERS.values()) {
            double d = t.horizontalDistance(p) - t.radius();
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    /** NORMAL, WATCH (risk), WARNING (disaster within 2x radius), EMERGENCY (inside area). */
    public static int alertLevel() {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        Vec3 p = mc.player.position();
        int level = 0;
        for (Tracked t : DISASTERS.values()) {
            double d = t.horizontalDistance(p);
            if (d < t.radius()) level = Math.max(level, 3);
            else if (d < t.radius() * 2 + 64) level = Math.max(level, 2);
            else level = Math.max(level, 1);
        }
        if (countdownSeconds >= 0) level = Math.max(level, 2);
        float maxRisk = 0;
        for (float r : conditions.risk()) maxRisk = Math.max(maxRisk, r);
        if (maxRisk > 0.5f) level = Math.max(level, 1);
        return level;
    }

    public static String compass(double dx, double dz) {
        double a = Math.toDegrees(Math.atan2(dx, -dz));
        String[] n = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return n[(int) Math.floorMod(Math.round(a / 45.0), 8)];
    }
}
