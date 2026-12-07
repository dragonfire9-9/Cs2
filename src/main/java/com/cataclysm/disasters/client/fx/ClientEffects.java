package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side ambient particle simulation. Every tick a capped particle budget is distributed across nearby
 * disasters: storm rain and snow around the camera, funnel debris layers, ash fall, embers, sand streams.
 */
public final class ClientEffects {
    private static final RandomSource R = RandomSource.create();
    private static int budget;

    private ClientEffects() {}

    private static boolean spend() { return budget-- > 0; }

    private static void add(ClientLevel l, ParticleOptions o, double x, double y, double z, double vx, double vy, double vz) {
        if (!spend()) return;
        // Volumetric kinds skip vanilla's 32-block spawn cull so distant plumes and dust walls still read.
        SoftParticles.Kind soft = SoftParticles.kindFor(o);
        if (soft != null) SoftParticles.spawn(soft, x, y, z, vx, vy, vz);
        else l.addParticle(o, x, y, z, vx, vy, vz);
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) return;
        double density = DisasterConfig.get().particleDensity;
        if (density <= 0) return;
        budget = (int) (DisasterConfig.get().maxClientParticlesPerTick * density);
        if (mc.options.particles().get().getId() == 2) budget /= 4;
        else if (mc.options.particles().get().getId() == 1) budget /= 2;
        Vec3 p = mc.player.position();
        double wx = Atmosphere.windX, wz = Atmosphere.windZ;
        float ip = 1;
        for (var t : ClientDisasterState.DISASTERS.values()) {
            double d = t.horizontalDistance(p);
            float s = t.smoothStrength;
            int I = t.intensity();
            double x = t.cur.x(), y = t.cur.y(), z = t.cur.z();
            boolean inside = d < t.radius();
            switch (t.type()) {
                case TORNADO -> {
                    if (d > 320) break;
                    float fr = t.e(0, ip);
                    int n = (int) ((6 + I * 4) * s * density);
                    for (int i = 0; i < n; i++) {
                        double a = R.nextDouble() * Math.PI * 2, r = fr * (0.8 + R.nextDouble() * 1.6);
                        double px = x + Math.cos(a) * r, pz = z + Math.sin(a) * r;
                        double tv = 0.3 + I * 0.12;
                        add(level, ModParticles.FUNNEL, px, y + R.nextDouble() * 4, pz, -Math.sin(a) * tv, 0.05 + R.nextDouble() * 0.1, Math.cos(a) * tv);
                        if (i % 2 == 0) add(level, ModParticles.DEBRIS, px, y + R.nextDouble() * 20, pz, -Math.sin(a) * tv * 1.5, 0.3 + R.nextDouble() * 0.4, Math.cos(a) * tv * 1.5);
                        if (i % 3 == 0) add(level, ModParticles.DUST, x + Math.cos(a) * r * 1.5, y + 0.5, z + Math.sin(a) * r * 1.5, -Math.sin(a) * 0.2, 0.02, Math.cos(a) * 0.2);
                    }
                    if (d < fr * 6) stormRain(level, p, 0.8 * s, wx, wz, 1.2);
                }
                case SUPERCELL, HAILSTORM, FLASH_FLOOD -> { if (inside) stormRain(level, p, (0.4 + I * 0.12) * s, wx, wz, 1); }
                case HURRICANE -> {
                    if (!inside) break;
                    boolean eye = d < t.e(0, ip);
                    stormRain(level, p, eye ? 0.05 : (0.6 + I * 0.1) * s, wx * 3, wz * 3, 1.3);
                    if (!eye) for (int i = 0; i < 2 + I; i++) flying(level, p, ModParticles.LEAF, wx * 8, wz * 8, 14);
                }
                case BLIZZARD -> {
                    if (!inside) break;
                    int n = (int) ((20 + I * 18) * s * density);
                    for (int i = 0; i < n; i++) flying(level, p, ModParticles.SNOW, wx * 10 + 0.05, wz * 10, 16);
                }
                case SANDSTORM -> {
                    if (!inside) break;
                    int n = (int) ((16 + I * 14) * s * density);
                    for (int i = 0; i < n; i++) flying(level, p, ModParticles.SAND, wx * 12, wz * 12, 16);
                    for (int i = 0; i < 2 + I; i++) flying(level, p, ModParticles.DUST, wx * 6, wz * 6, 24);
                }
                case VOLCANO -> {
                    float phase = t.e(0, ip), power = t.e(3, ip), vent = t.e(1, ip);
                    if (d < 300 && power > 0.1f) {
                        for (int i = 0; i < (int) (4 + I * 4 * power); i++) {
                            add(level, ModParticles.SMOKE, x + R.nextGaussian() * 2, vent + 2, z + R.nextGaussian() * 2, R.nextGaussian() * 0.05, 0.4 + power * 0.5, R.nextGaussian() * 0.05);
                            if (phase == 2) {
                                add(level, ParticleTypes.LAVA, x + R.nextGaussian(), vent + 1, z + R.nextGaussian(), 0, 0, 0);
                                add(level, ModParticles.EMBER, x + R.nextGaussian(), vent + 2 + R.nextDouble() * 10, z + R.nextGaussian(), R.nextGaussian() * 0.15, 0.4 + R.nextDouble() * 0.6, R.nextGaussian() * 0.15);
                            }
                        }
                    }
                    if (power > 0.2f && d < t.radius() * 1.8 + 40 && I >= 2) for (int i = 0; i < (int) (10 * power * I * density); i++) flying(level, p, ModParticles.ASH, wx, wz, 20);
                }
                case WILDFIRE -> {
                    double extent = t.e(0, ip);
                    if (d < extent + 120) {
                        // flame tongues licking up from real fire blocks along the front
                        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
                        for (int i = 0; i < 48 && budget > 0; i++) {
                            double fx = x + (R.nextDouble() * 2 - 1) * (extent + 4), fz = z + (R.nextDouble() * 2 - 1) * (extent + 4);
                            int fy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(fx), Mth.floor(fz));
                            for (int dy = 0; dy >= -2; dy--) {
                                mp.set(Mth.floor(fx), fy + dy, Mth.floor(fz));
                                if (level.getBlockState(mp).getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock) {
                                    for (int k = 0; k < 1 + I / 2; k++)
                                        add(level, ModParticles.FIRE_TONGUE, mp.getX() + R.nextDouble(), mp.getY() + 0.2 + R.nextDouble() * 0.6, mp.getZ() + R.nextDouble(), wx * 3, 0.08 + R.nextDouble() * 0.08, wz * 3);
                                    if (R.nextInt(3) == 0) add(level, ModParticles.EMBER, mp.getX() + 0.5, mp.getY() + 1.5, mp.getZ() + 0.5, wx * 4 + R.nextGaussian() * 0.05, 0.15, wz * 4 + R.nextGaussian() * 0.05);
                                    break;
                                }
                            }
                        }
                    }
                    if (d < extent + 80) {
                        for (int i = 0; i < 2 + I; i++) add(level, ModParticles.SMOKE, x + R.nextGaussian() * extent * 0.5, y + 6 + R.nextDouble() * 10, z + R.nextGaussian() * extent * 0.5, wx * 5, 0.15, wz * 5);
                        if (d < extent + 30) for (int i = 0; i < 1 + I; i++) flying(level, p, ModParticles.EMBER, wx * 6, wz * 6, 14);
                    }
                }
                case DROUGHT -> { if (inside && R.nextInt(3) == 0) flying(level, p, ModParticles.DUST, wx * 4, wz * 4, 30); }
                case WINDSTORM -> {
                    if (!inside) break;
                    float g = t.e(1, ip);
                    for (int i = 0; i < (int) ((3 + I * 3) * g * density); i++) flying(level, p, R.nextBoolean() ? ModParticles.LEAF : ModParticles.DUST, wx * 10, wz * 10, 18);
                    if (I >= 3) stormRain(level, p, 0.25 * g, wx * 2, wz * 2, 1);
                }
                case EARTHQUAKE -> {
                    if (!inside) break;
                    float sh = t.e(1, ip);
                    // rocks and grit shaken loose from above
                    for (int i = 0; i < (int) (sh * I * 2 * density); i++) {
                        double px = p.x + R.nextGaussian() * 8, pz = p.z + R.nextGaussian() * 8;
                        add(level, ModParticles.FALLING_ROCK, px, p.y + 6 + R.nextDouble() * 8, pz, R.nextGaussian() * 0.02, -0.1, R.nextGaussian() * 0.02);
                    }
                    for (int i = 0; i < (int) (sh * 6 * I * density); i++) {
                        double px = p.x + R.nextGaussian() * 10, pz = p.z + R.nextGaussian() * 10;
                        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(px), Mth.floor(pz));
                        add(level, ModParticles.DUST, px, gy + 0.2, pz, 0, 0.02, 0);
                    }
                }
                case TSUNAMI -> {
                    float front = t.e(0, ip), h = t.e(1, ip), hw = t.e(2, ip), sea = t.e(3, ip);
                    double ux = t.cur.dirX(), uz = t.cur.dirZ();
                    double fx = x + ux * front, fz = z + uz * front;
                    if (h > 1 && p.distanceToSqr(fx, sea, fz) < 200 * 200) {
                        for (int i = 0; i < 6 + I * 3; i++) {
                            double w = (R.nextDouble() * 2 - 1) * hw;
                            add(level, ModParticles.SPRAY, fx - uz * w, sea + h * 0.9 + R.nextDouble(), fz + ux * w, ux * 0.3, 0.15 + R.nextDouble() * 0.2, uz * 0.3);
                        }
                    }
                }
                case LANDSLIDE -> {
                    if (d > 120) break;
                    float row = t.e(0, ip);
                    double ux = t.cur.dirX(), uz = t.cur.dirZ();
                    for (int i = 0; i < 4 + I * 2; i++) add(level, ModParticles.DUST, x + ux * row + R.nextGaussian() * 5, y - row * 0.5 + R.nextDouble() * 3, z + uz * row + R.nextGaussian() * 5, ux * 0.1, 0.03, uz * 0.1);
                }
                default -> {}
            }
        }
    }

    /** Particles streaming past the camera with the wind. */
    private static void flying(ClientLevel level, Vec3 p, ParticleOptions type, double vx, double vz, double range) {
        double x = p.x + (R.nextDouble() * 2 - 1) * range - vx * 10, z = p.z + (R.nextDouble() * 2 - 1) * range - vz * 10;
        double y = p.y + R.nextDouble() * range * 0.6 - 2;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
        if (y < top) y = top + R.nextDouble() * 4;
        add(level, type, x, y, z, vx + R.nextGaussian() * 0.02, -0.02 + R.nextGaussian() * 0.02, vz + R.nextGaussian() * 0.02);
    }

    /** Torrential, wind-slanted rain streaks around the camera (only where the sky is open). */
    private static void stormRain(ClientLevel level, Vec3 p, double amount, double wx, double wz, double speed) {
        int n = (int) (amount * 18 * DisasterConfig.get().particleDensity);
        for (int i = 0; i < n; i++) {
            double x = p.x + (R.nextDouble() * 2 - 1) * 14, z = p.z + (R.nextDouble() * 2 - 1) * 14;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            double y = Math.max(top, p.y - 4) + R.nextDouble() * 14;
            if (top > p.y + 12) continue;
            if (level.getBiome(BlockPos.containing(x, y, z)).value().coldEnoughToSnow(BlockPos.containing(x, y, z))) continue;
            add(level, ModParticles.RAIN, x, y, z, wx * 20, -1.1 * speed, wz * 20);
        }
    }
}
