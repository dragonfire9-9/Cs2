package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.client.state.ClientDisasterState.Tracked;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.Catastrophes;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

import static com.cataclysm.disasters.client.fx.SoftParticles.Kind.*;

/**
 * The film layer on top of each disaster's simulation: arrival bursts, per-disaster volumetric set dressing
 * (tornado debris skirts, pyroclastic billows, wave-crest mist, whiteout sheets...), spatial accent sound
 * design, and the fused-catastrophe vortex and merge shockwave.
 */
public final class CinematicFX {
    private static final RandomSource R = RandomSource.create();
    private static final Map<Integer, Integer> ACCENT_COOLDOWN = new HashMap<>();
    private static int budget;

    /** Elemental palette used to colour fusions and arrival rings. */
    public enum Element {
        FIRE(1.0f, 0.46f, 0.14f, 0.85f), LAVA(1.0f, 0.3f, 0.06f, 1f), WIND(0.56f, 0.59f, 0.63f, 0), WATER(0.8f, 0.9f, 1.0f, 0),
        ICE(0.93f, 0.97f, 1.0f, 0.15f), EARTH(0.47f, 0.38f, 0.28f, 0), DUST(0.86f, 0.72f, 0.52f, 0), COSMIC(0.72f, 0.52f, 1.0f, 0.9f);
        public final float r, g, b, glow;
        Element(float r, float g, float b, float glow) { this.r = r; this.g = g; this.b = b; this.glow = glow; }
        public int rgb() { return (int) (r * 255) << 16 | (int) (g * 255) << 8 | (int) (b * 255); }
        boolean hot() { return this == FIRE || this == LAVA || this == COSMIC; }
        boolean wet() { return this == WATER || this == ICE; }
    }

    public static Element element(DisasterType t) {
        return switch (t) {
            case WILDFIRE -> Element.FIRE;
            case VOLCANO -> Element.LAVA;
            case METEOR_SHOWER -> Element.COSMIC;
            case TORNADO, SUPERCELL, WINDSTORM -> Element.WIND;
            case HURRICANE, FLASH_FLOOD, TSUNAMI -> Element.WATER;
            case BLIZZARD, HAILSTORM -> Element.ICE;
            case EARTHQUAKE, LANDSLIDE -> Element.EARTH;
            case SANDSTORM, DROUGHT -> Element.DUST;
        };
    }

    private CinematicFX() {}

    // ------------------------------------------------------------------ helpers

    private static double ground(ClientLevel l, double x, double z) {
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
    }

    private static boolean spend() { return budget-- > 0; }

    private static void puff(SoftParticles.Kind k, double x, double y, double z, double vx, double vy, double vz, float scale, Element e, float glow) {
        if (spend()) SoftParticles.spawnTinted(k, x, y, z, vx, vy, vz, scale, e.r, e.g, e.b, glow);
    }

    private static void puff(SoftParticles.Kind k, double x, double y, double z, double vx, double vy, double vz, float scale) {
        if (spend()) SoftParticles.spawn(k, x, y, z, vx, vy, vz, scale);
    }

    private static float proximity(Vec3 p, double x, double z, double range) {
        double dx = x - p.x, dz = z - p.z;
        return (float) Mth.clamp(1 - Math.sqrt(dx * dx + dz * dz) / range, 0, 1);
    }

    static void play(SoundEvent ev, double x, double y, double z, float rangeBlocks, float pitch) {
        if (!DisasterConfig.get().disasterSounds) return;
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(ev, SoundSource.WEATHER, Math.max(1, rangeBlocks / 16f), pitch, R, x, y, z));
    }

    /** Outward-racing ground shock ring of soft dust. */
    private static void ring(double x, double y, double z, int n, double speed, float scale, Element e, float glow) {
        for (int i = 0; i < n; i++) {
            double a = i * Mth.TWO_PI / n + R.nextDouble() * 0.2;
            double s = speed * (0.8 + R.nextDouble() * 0.4);
            puff(DUST, x + Math.cos(a) * 2, y + 0.4 + R.nextDouble(), z + Math.sin(a) * 2, Math.cos(a) * s, 0.02 + R.nextDouble() * 0.04, Math.sin(a) * s, scale, e, glow);
        }
    }

    // ------------------------------------------------------------------ events

    /** A disaster has just formed: a short, type-specific establishing burst. */
    public static void onArrival(Tracked t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Vec3 p = mc.player.position();
        double x = t.cur.x(), z = t.cur.z(), gy = ground(mc.level, x, z);
        float near = proximity(p, x, z, 320);
        if (near <= 0) return;
        budget = 600;
        Element e = element(t.type());
        play(ModSounds.ARRIVAL, x, gy + 4, z, 360, switch (e) { case FIRE, LAVA -> 0.85f; case ICE -> 1.15f; case COSMIC -> 0.75f; case WIND -> 0.95f; default -> 1f; });
        Atmosphere.kick += 0.7f * near;
        ring(x, gy, z, 70, 0.9 + t.intensity() * 0.15, 2.2f, e, e.glow * 0.5f);
        switch (t.type()) {
            case TORNADO, WINDSTORM -> { for (int i = 0; i < 60; i++) puff(DUST, x + R.nextGaussian() * 4, gy + R.nextDouble() * 30, z + R.nextGaussian() * 4, R.nextGaussian() * 0.2, 0.3, R.nextGaussian() * 0.2, 2f, Element.WIND, 0); }
            case SUPERCELL, HAILSTORM, HURRICANE -> { Atmosphere.flash = Math.max(Atmosphere.flash, 0.7f * near); play(ModSounds.ACC_THUNDER, x, gy + 60, z, 400, 0.9f); }
            case VOLCANO -> {
                double vy = t.e(1, 1);
                for (int i = 0; i < 60; i++) puff(SMOKE, x + R.nextGaussian() * 3, vy + R.nextDouble() * 8, z + R.nextGaussian() * 3, R.nextGaussian() * 0.15, 0.6 + R.nextDouble(), R.nextGaussian() * 0.15, 3f, Element.EARTH, 0.8f);
                for (int i = 0; i < 30; i++) puff(FLAME, x + R.nextGaussian() * 2, vy, z + R.nextGaussian() * 2, R.nextGaussian() * 0.1, 0.5 + R.nextDouble() * 0.6, R.nextGaussian() * 0.1, 3.5f);
                Atmosphere.flash = Math.max(Atmosphere.flash, 0.5f * near);
            }
            case WILDFIRE -> { for (int i = 0; i < 40; i++) { double a = R.nextDouble() * Mth.TWO_PI; puff(FLAME, x + Math.cos(a) * 4, gy, z + Math.sin(a) * 4, Math.cos(a) * 0.2, 0.2, Math.sin(a) * 0.2, 2.5f); } }
            case EARTHQUAKE, LANDSLIDE -> { ring(x, gy, z, 90, 1.6, 2.8f, Element.EARTH, 0); play(ModSounds.ACC_QUAKE, x, gy, z, 240, 0.8f); }
            case METEOR_SHOWER -> { Atmosphere.flash = Math.max(Atmosphere.flash, 0.8f * near); play(ModSounds.ACC_METEOR, p.x, p.y + 80, p.z, 400, 0.9f); }
            case TSUNAMI, FLASH_FLOOD -> { for (int i = 0; i < 70; i++) puff(SPRAY, x + R.nextGaussian() * 6, gy + 1, z + R.nextGaussian() * 6, R.nextGaussian() * 0.3, 0.6 + R.nextDouble() * 0.6, R.nextGaussian() * 0.3, 2.2f, Element.WATER, 0); }
            case BLIZZARD -> { for (int i = 0; i < 70; i++) puff(SPRAY, p.x + R.nextGaussian() * 14, p.y + R.nextDouble() * 6, p.z + R.nextGaussian() * 14, Atmosphere.windX * 0.04, 0, Atmosphere.windZ * 0.04, 3f, Element.ICE, 0.05f); }
            case SANDSTORM, DROUGHT -> { for (int i = 0; i < 60; i++) puff(DUST, x + R.nextGaussian() * 10, gy + R.nextDouble() * 12, z + R.nextGaussian() * 10, R.nextGaussian() * 0.3, 0.1, R.nextGaussian() * 0.3, 3f, Element.DUST, 0); }
        }
    }

    public static final class Banner { public String name; public int colorA, colorB; public long at; public DisasterType a, b; }
    public static final Banner BANNER = new Banner();

    /** Two disasters collided and fused: shockwave, flash, stinger and the catastrophe title card. */
    public static void onMerge(int typeA, int typeB, int intensity, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        DisasterType a = DisasterType.byId(typeA), b = DisasterType.byId(typeB);
        Element ea = element(a), eb = element(b);
        BANNER.name = Catastrophes.name(a, b).toUpperCase();
        BANNER.colorA = ea.rgb(); BANNER.colorB = eb.rgb(); BANNER.a = a; BANNER.b = b;
        BANNER.at = System.currentTimeMillis();
        Vec3 p = mc.player.position();
        float near = proximity(p, x, z, 520);
        double gy = ground(mc.level, x, z);
        play(ModSounds.MERGE, x, gy + 10, z, 640, 1f);
        Atmosphere.flash = Math.max(Atmosphere.flash, 0.95f * Math.max(0.35f, near));
        Atmosphere.kick += 2.6f * near;
        budget = 900;
        ring(x, gy, z, 110, 2.2, 3.2f, ea, ea.glow * 0.6f);
        ring(x, gy + 2, z, 110, 1.5, 2.6f, eb, eb.glow * 0.6f);
        for (int i = 0; i < 70; i++) {
            Element e = i % 2 == 0 ? ea : eb;
            puff(SMOKE, x + R.nextGaussian() * 4, gy + R.nextDouble() * 6, z + R.nextGaussian() * 4, R.nextGaussian() * 0.2, 0.8 + R.nextDouble() * 1.4, R.nextGaussian() * 0.2, 3.5f, e, Math.max(0.35f, e.glow));
        }
        if (ea.hot() || eb.hot())
            for (int i = 0; i < 40; i++) puff(FLAME, x + R.nextGaussian() * 3, gy, z + R.nextGaussian() * 3, R.nextGaussian() * 0.1, 0.8 + R.nextDouble(), R.nextGaussian() * 0.1, 4f);
    }

    // ------------------------------------------------------------------ per tick

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) return;
        double density = DisasterConfig.get().particleDensity;
        budget = (int) (180 * density);
        if (mc.options.particles().get().getId() == 2) budget /= 4;
        else if (mc.options.particles().get().getId() == 1) budget /= 2;
        Vec3 p = mc.player.position();
        long time = level.getGameTime();
        double wx = Atmosphere.windX * 0.03, wz = Atmosphere.windZ * 0.03;

        for (Tracked t : ClientDisasterState.DISASTERS.values()) {
            float s = t.smoothStrength;
            if (s < 0.05f) continue;
            double x = t.cur.x(), z = t.cur.z();
            double d = t.horizontalDistance(p);
            float r = t.radius();
            if (d > r + 260) continue;
            int I = t.intensity();
            boolean inside = d < r;
            accents(t, level, p, d, time);
            switch (t.type()) {
                case TORNADO -> {
                    double fr = t.e(0, 1), gy = ground(level, x, z);
                    // debris skirt whirling round the funnel's foot
                    for (int i = 0; i < 6 + I * 2; i++) {
                        double a = R.nextDouble() * Mth.TWO_PI, rr = fr * (1.1 + R.nextDouble() * 1.2);
                        double tv = 0.5 + I * 0.08;
                        puff(DUST, x + Math.cos(a) * rr, gy + R.nextDouble() * 5, z + Math.sin(a) * rr, -Math.sin(a) * tv, 0.12 + R.nextDouble() * 0.2, Math.cos(a) * tv, 1.6f + I * 0.2f, Element.EARTH, 0);
                    }
                    if (R.nextInt(2) == 0) { double a = R.nextDouble() * Mth.TWO_PI; puff(SMOKE, x + Math.cos(a) * fr * 3, gy + 8 + R.nextDouble() * 20, z + Math.sin(a) * fr * 3, -Math.sin(a) * 0.3, 0.05, Math.cos(a) * 0.3, 2.5f, Element.WIND, 0); }
                }
                case SUPERCELL, HAILSTORM -> {
                    if (inside) for (int i = 0; i < 3; i++) { double sx = p.x + R.nextGaussian() * 12, sz = p.z + R.nextGaussian() * 12; puff(SPRAY, sx, ground(level, sx, sz) + 0.2, sz, 0, 0.05, 0, 0.35f, t.type() == DisasterType.HAILSTORM ? Element.ICE : Element.WATER, 0); }
                    if (t.type() == DisasterType.SUPERCELL && R.nextInt(2) == 0) { double sx = p.x + R.nextGaussian() * 60, sz = p.z + R.nextGaussian() * 60; puff(SMOKE, sx, ground(level, sx, sz) + t.e(1, 1) * 0.55, sz, wx, 0, wz, 4f, Element.WIND, 0); }
                }
                case HURRICANE -> { if (d < r * 1.2) for (int i = 0; i < 5; i++) puff(SPRAY, p.x + R.nextGaussian() * 16 - wx * 30, p.y + R.nextDouble() * 4, p.z + R.nextGaussian() * 16 - wz * 30, wx * 2.5, 0.02, wz * 2.5, 2.6f, Element.WATER, 0); }
                case FLASH_FLOOD -> { if (inside) for (int i = 0; i < 2; i++) puff(SPRAY, p.x + R.nextGaussian() * 14, t.e(0, 1) + 0.4, p.z + R.nextGaussian() * 14, Math.cos(t.e(2, 1)) * 0.05, 0.03, Math.sin(t.e(2, 1)) * 0.05, 1.4f, Element.WATER, 0); }
                case TSUNAMI -> {
                    double front = t.e(0, 1), hw = t.e(2, 1), sea = t.e(3, 1), hgt = t.e(1, 1);
                    double dx = t.cur.dirX(), dz = t.cur.dirZ();
                    if (hgt > 1 && (dx != 0 || dz != 0)) {
                        double fx = x + dx * front, fz = z + dz * front;
                        double side = (p.x - fx) * -dz + (p.z - fz) * dx;
                        for (int i = 0; i < 10; i++) {
                            double o = Mth.clamp(side + R.nextGaussian() * 40, -hw, hw);
                            puff(SPRAY, fx - dz * o, sea + hgt * (0.8 + R.nextDouble() * 0.4), fz + dx * o, dx * 0.5, 0.15 + R.nextDouble() * 0.2, dz * 0.5, 2.4f, Element.WATER, 0);
                        }
                    }
                }
                case EARTHQUAKE -> {
                    float shake = t.e(1, 1);
                    if (shake > 0.25f && inside) for (int i = 0; i < (int) (shake * 5); i++) {
                        double sx = p.x + R.nextGaussian() * 18, sz = p.z + R.nextGaussian() * 18;
                        puff(DUST, sx, ground(level, sx, sz) + 0.3, sz, R.nextGaussian() * 0.05, 0.12 + R.nextDouble() * 0.15, R.nextGaussian() * 0.05, 1.8f, Element.EARTH, 0);
                    }
                }
                case LANDSLIDE -> {
                    double row = t.e(0, 1), fx = x + t.cur.dirX() * row, fz = z + t.cur.dirZ() * row;
                    for (int i = 0; i < 5; i++) { double sx = fx + R.nextGaussian() * 8, sz = fz + R.nextGaussian() * 8; puff(DUST, sx, ground(level, sx, sz) + R.nextDouble() * 3, sz, t.cur.dirX() * 0.2, 0.1, t.cur.dirZ() * 0.2, 2.6f, Element.EARTH, 0); }
                }
                case VOLCANO -> {
                    double vy = t.e(1, 1), power = t.e(3, 1), pyro = t.e(2, 1);
                    if (power > 0.15) {
                        for (int i = 0; i < (int) (2 + power * 8); i++)
                            puff(SMOKE, x + R.nextGaussian() * 3, vy + 2 + R.nextDouble() * 6, z + R.nextGaussian() * 3, R.nextGaussian() * 0.12, 0.5 + power * 1.2 + R.nextDouble() * 0.4, R.nextGaussian() * 0.12, 2.8f + (float) power * 2, Element.EARTH, 0.7f);
                        for (int i = 0; i < (int) (1 + power * 5); i++)
                            puff(FLAME, x + R.nextGaussian() * 1.5, vy, z + R.nextGaussian() * 1.5, R.nextGaussian() * 0.06, 0.4 + R.nextDouble() * 0.6, R.nextGaussian() * 0.06, 2.5f + (float) power * 2);
                    }
                    if (pyro > 4) for (int i = 0; i < 8; i++) {
                        double a = R.nextDouble() * Mth.TWO_PI, rr = pyro * (0.85 + R.nextDouble() * 0.2), sx = x + Math.cos(a) * rr, sz = z + Math.sin(a) * rr;
                        puff(SMOKE, sx, ground(level, sx, sz) + 1 + R.nextDouble() * 6, sz, Math.cos(a) * 0.4, 0.15, Math.sin(a) * 0.4, 3.2f, Element.EARTH, 0.45f);
                    }
                }
                case WILDFIRE -> {
                    double ext = t.e(0, 1);
                    if (d < ext + 160) for (int i = 0; i < 2 + I / 2; i++) {
                        double sx = x + R.nextGaussian() * ext * 0.4, sz = z + R.nextGaussian() * ext * 0.4;
                        puff(SMOKE, sx, ground(level, sx, sz) + 3 + R.nextDouble() * 4, sz, wx * 1.5, 0.25 + R.nextDouble() * 0.2, wz * 1.5, 2.2f, Element.EARTH, 0.55f);
                    }
                }
                case BLIZZARD -> { if (inside) for (int i = 0; i < 4; i++) puff(SPRAY, p.x + R.nextGaussian() * 14 - wx * 25, p.y - 1 + R.nextDouble() * 5, p.z + R.nextGaussian() * 14 - wz * 25, wx * 2, -0.01, wz * 2, 3f, Element.ICE, 0.04f); }
                case SANDSTORM -> { if (d < r * 1.2) for (int i = 0; i < 5; i++) puff(DUST, p.x + R.nextGaussian() * 18 - wx * 30, p.y - 1 + R.nextDouble() * 6, p.z + R.nextGaussian() * 18 - wz * 30, wx * 2.2, 0.01, wz * 2.2, 3f, Element.DUST, 0); }
                case WINDSTORM -> { if (d < r) for (int i = 0; i < 3; i++) { double sx = p.x + R.nextGaussian() * 20, sz = p.z + R.nextGaussian() * 20; puff(DUST, sx, ground(level, sx, sz) + 0.5 + R.nextDouble() * 2, sz, wx * 2.5, 0.02, wz * 2.5, 1.6f, Element.DUST, 0); } }
                case DROUGHT -> { if (inside && R.nextInt(3) == 0) { double sx = p.x + R.nextGaussian() * 20, sz = p.z + R.nextGaussian() * 20; puff(DUST, sx, ground(level, sx, sz) + 0.3, sz, wx, 0.04, wz, 1.4f, Element.DUST, 0); } }
                case METEOR_SHOWER -> {}
            }
            if (t.cur.fused() && t.cur.fusedLeader()) fusion(t, level, p, time);
        }
        ACCENT_COOLDOWN.keySet().removeIf(id -> !ClientDisasterState.DISASTERS.containsKey(id));
    }

    /** The hybrid's signature: a double helix of both elements plus combination-specific set pieces. */
    private static void fusion(Tracked t, ClientLevel level, Vec3 p, long time) {
        DisasterType a = t.type(), b = DisasterType.byId(t.cur.fusedType());
        Element ea = element(a), eb = element(b);
        double x = t.cur.x(), z = t.cur.z(), gy = ground(level, x, z);
        boolean twister = a == DisasterType.TORNADO || b == DisasterType.TORNADO;
        double R0 = twister ? Math.max(6, t.e(0, 1) * 1.6) : Mth.clamp(t.radius() * 0.22, 8, 36);
        double H = twister ? 70 : 55;
        double phase = time * 0.14;
        for (int strand = 0; strand < 2; strand++) {
            Element e = strand == 0 ? ea : eb;
            for (int i = 0; i < 10; i++) {
                double h = R.nextDouble() * H;
                double rad = R0 * (twister ? 0.6 + h / H * 1.1 : 1 - h / H * 0.5);
                double ang = phase + h * 0.09 + strand * Math.PI;
                double tv = 0.35;
                puff(e.hot() ? SMOKE : e.wet() ? SPRAY : DUST, x + Math.cos(ang) * rad, gy + h, z + Math.sin(ang) * rad,
                        -Math.sin(ang) * tv, 0.08, Math.cos(ang) * tv, 3.0f, e, e.glow * 0.7f);
            }
        }
        boolean hot = ea.hot() || eb.hot();
        Element other = ea.hot() ? eb : ea;
        if (hot && other == Element.WIND) {
            // Firenado: flames climbing the funnel wall
            for (int i = 0; i < 14; i++) {
                double h = R.nextDouble() * H * 0.8, ang = R.nextDouble() * Mth.TWO_PI, rad = R0 * (0.5 + h / H * 0.9);
                puff(FLAME, x + Math.cos(ang) * rad, gy + h, z + Math.sin(ang) * rad, -Math.sin(ang) * 0.5, 0.3, Math.cos(ang) * 0.5, 2.4f + R.nextFloat() * 1.6f);
            }
        } else if (hot && other.wet()) {
            // Steam cataclysm: towering white billows lit from within
            for (int i = 0; i < 8; i++)
                puff(SMOKE, x + R.nextGaussian() * R0, gy + 2 + R.nextDouble() * 8, z + R.nextGaussian() * R0, R.nextGaussian() * 0.1, 0.6 + R.nextDouble() * 0.6, R.nextGaussian() * 0.1, 4f, Element.ICE, 0.35f);
        } else if (hot && (other == Element.EARTH || other == Element.DUST)) {
            // Lava fountains bursting from cracked ground
            for (int i = 0; i < 4; i++) {
                double sx = x + R.nextGaussian() * R0 * 1.4, sz = z + R.nextGaussian() * R0 * 1.4;
                puff(FLAME, sx, ground(level, sx, sz), sz, 0, 0.6 + R.nextDouble() * 0.5, 0, 2.6f);
            }
        } else if (twister && other.wet()) {
            // Waterspout: a spray wall spun up the column
            for (int i = 0; i < 10; i++) {
                double h = R.nextDouble() * H, ang = R.nextDouble() * Mth.TWO_PI, rad = R0 * (0.4 + h / H * 0.6);
                puff(SPRAY, x + Math.cos(ang) * rad, gy + h, z + Math.sin(ang) * rad, -Math.sin(ang) * 0.6, 0.4, Math.cos(ang) * 0.6, 2.4f, Element.WATER, 0.05f);
            }
        }
        // a pulse ring every two seconds marks the catastrophe's heart
        if (time % 40 == 0) ring(x, gy, z, 40, 1.1, 2.2f, hot ? (ea.hot() ? ea : eb) : ea, hot ? 0.5f : 0);
        if (hot) { Atmosphere.glowPos = new Vec3(x, gy + 6, z); Atmosphere.glowStrength = Math.max(Atmosphere.glowStrength, 0.7f * proximity(p, x, z, 300)); }
    }

    // ------------------------------------------------------------------ accent sound design

    private static void accents(Tracked t, ClientLevel level, Vec3 p, double d, long time) {
        int id = t.cur.id();
        int cd = ACCENT_COOLDOWN.getOrDefault(id, 40 + R.nextInt(80));
        if (--cd > 0) { ACCENT_COOLDOWN.put(id, cd); return; }
        double x = t.cur.x(), z = t.cur.z();
        float r = t.radius();
        boolean fused = t.cur.fused();
        float pitch = 0.88f + R.nextFloat() * 0.22f - (fused ? 0.12f : 0);
        int next = 120;
        switch (t.type()) {
            case TORNADO -> { play(ModSounds.ACC_TORNADO, x, ground(level, x, z) + 3, z, 160, pitch); next = 45 + R.nextInt(90); }
            case SUPERCELL, HAILSTORM, HURRICANE -> {
                double sx = x + R.nextGaussian() * r * 0.6, sz = z + R.nextGaussian() * r * 0.6;
                play(ModSounds.ACC_THUNDER, sx, p.y + 50, sz, 420, pitch);
                if (t.type() == DisasterType.HAILSTORM && d < r) play(ModSounds.ACC_HAIL, p.x, p.y + 2, p.z, 40, pitch);
                if (t.type() == DisasterType.HURRICANE && d < r * 1.3) play(ModSounds.ACC_GUST, p.x + R.nextGaussian() * 10, p.y + 3, p.z + R.nextGaussian() * 10, 60, pitch);
                next = 110 + R.nextInt(200);
            }
            case WINDSTORM -> { if (d < r * 1.3) play(ModSounds.ACC_GUST, p.x + R.nextGaussian() * 10, p.y + 3, p.z + R.nextGaussian() * 10, 60, pitch); next = 70 + R.nextInt(120); }
            case TSUNAMI -> {
                double fx = x + t.cur.dirX() * t.e(0, 1), fz = z + t.cur.dirZ() * t.e(0, 1);
                if (t.e(1, 1) > 1) play(ModSounds.ACC_WAVE, fx, t.e(3, 1) + 4, fz, 320, pitch);
                next = 100 + R.nextInt(120);
            }
            case FLASH_FLOOD -> { if (d < r) play(ModSounds.ACC_FLOOD, p.x + R.nextGaussian() * 8, p.y, p.z + R.nextGaussian() * 8, 60, pitch); next = 100 + R.nextInt(140); }
            case EARTHQUAKE -> { if (t.e(1, 1) > 0.25f && d < r * 1.5) play(ModSounds.ACC_QUAKE, p.x + R.nextGaussian() * 12, p.y - 2, p.z + R.nextGaussian() * 12, 120, pitch); next = 60 + R.nextInt(110); }
            case LANDSLIDE -> { double row = t.e(0, 1); play(ModSounds.ACC_ROCKS, x + t.cur.dirX() * row, p.y, z + t.cur.dirZ() * row, 140, pitch); next = 50 + R.nextInt(80); }
            case VOLCANO -> {
                if (t.e(3, 1) > 0.3f) { play(ModSounds.ACC_VOLCANO, x, t.e(1, 1), z, 520, pitch); Atmosphere.kick += 0.5f * proximity(p, x, z, 300); }
                next = 90 + R.nextInt(180);
            }
            case WILDFIRE -> {
                double ext = t.e(0, 1);
                if (d < ext + 80) play(ModSounds.ACC_FIRE, x + R.nextGaussian() * ext * 0.4, p.y, z + R.nextGaussian() * ext * 0.4, 90, pitch);
                next = 40 + R.nextInt(90);
            }
            case METEOR_SHOWER -> { if (d < r * 1.5) play(ModSounds.ACC_METEOR, p.x + R.nextGaussian() * 60, p.y + 90, p.z + R.nextGaussian() * 60, 480, pitch); next = 140 + R.nextInt(200); }
            case BLIZZARD -> { if (d < r) play(ModSounds.ACC_BLIZZARD, p.x + R.nextGaussian() * 10, p.y + 2, p.z + R.nextGaussian() * 10, 70, pitch); next = 110 + R.nextInt(160); }
            case SANDSTORM -> { if (d < r * 1.2) play(ModSounds.ACC_SAND, p.x + R.nextGaussian() * 10, p.y + 2, p.z + R.nextGaussian() * 10, 70, pitch); next = 80 + R.nextInt(120); }
            case DROUGHT -> { if (d < r) play(ModSounds.ACC_DROUGHT, p.x + R.nextGaussian() * 8, p.y - 1, p.z + R.nextGaussian() * 8, 40, pitch); next = 160 + R.nextInt(240); }
        }
        if (fused) next = (int) (next * 0.6f);
        ACCENT_COOLDOWN.put(id, Math.max(20, next));
    }
}
