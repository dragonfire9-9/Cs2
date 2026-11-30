package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.entity.HailstoneEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Rotating thunderstorm: lightning, gust fronts, hail and tornadogenesis beneath the mesocyclone. */
public class SupercellDisaster extends Disaster {
    private int tornadoId;
    private int tornadoesSpawned;

    @Override
    protected int computeDuration() { return 20 * (150 + 60 * intensity); }

    @Override
    protected int fadeInTicks() { return 400; }

    @Override
    public float radius() { return 50 + intensity * 18; }

    @Override
    public int desiredWeather() { return 3; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        float dir = manager.environment.windDir;
        motion = new Vec3(Math.cos(dir) * 0.05, 0, Math.sin(dir) * 0.05);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        pos = pos.add(motion);
        int y = DisasterUtil.surfaceY(level, Mth.floor(pos.x), Mth.floor(pos.z), true);
        if (y != Integer.MIN_VALUE) pos = new Vec3(pos.x, y, pos.z);
        float s = strength();
        extra[0] = 0.55f + intensity * 0.09f; // darkness
        extra[1] = 95 + intensity * 6;        // cloud base above ground
        extra[2] = tornadoId;

        // lightning
        if (random.nextFloat() < (0.008f + intensity * 0.011f) * s) {
            int[] c = random.nextFloat() < 0.5f ? randomColumnNearPlayers(level, radius(), 60) : randomInDisk(radius());
            if (c != null) strikeLightning(level, c[0], c[1]);
        }
        // gust front
        if (age % 2 == 0) {
            double f = 0.006 * intensity * s;
            Vec3 wind = new Vec3(Math.cos(manager.environment.windDir), 0, Math.sin(manager.environment.windDir)).scale(f);
            for (Entity e : level.getEntities((Entity) null, area(radius(), 20, 60), DisasterUtil::affects)) {
                if (DisasterUtil.horizontalDist(pos, e.getX(), e.getZ()) > radius()) continue;
                DisasterUtil.push(e, wind.scale(DisasterUtil.exposure(level, e) * (1 + random.nextGaussian() * 0.6)));
            }
        }
        // hail core
        if (intensity >= 3 && random.nextFloat() < 0.25f * (intensity - 2) * s) {
            int[] c = randomColumnNearPlayers(level, radius() * 0.6, 30);
            if (c != null) {
                int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
                if (top != Integer.MIN_VALUE) {
                    var h = new HailstoneEntity(level, c[0] + 0.5, Math.min(level.getMaxBuildHeight() - 2, top + 45), c[1] + 0.5, 0.4f + random.nextFloat() * 0.35f * (intensity - 1));
                    h.setDeltaMovement(motion.x * 4, -0.9, motion.z * 4);
                    level.addFreshEntity(h);
                }
            }
        }
        // tornadogenesis under the rotating updraft
        if (intensity >= 2 && age > 500 && s > 0.8f) {
            boolean alive = false;
            for (Disaster d : manager.active()) if (d.id() == tornadoId && !d.isFinished()) alive = true;
            if (!alive) tornadoId = 0;
            int maxT = intensity >= 5 ? 2 : 1;
            if (tornadoId == 0 && tornadoesSpawned < maxT && random.nextFloat() < 0.0007f * intensity) {
                int ti = Mth.clamp(intensity - 1 + random.nextInt(2), 1, 5);
                Vec3 tp = pos.add((random.nextFloat() - 0.5f) * radius() * 0.4, 0, (random.nextFloat() - 0.5f) * radius() * 0.4);
                int ty = DisasterUtil.surfaceY(level, Mth.floor(tp.x), Mth.floor(tp.z), true);
                if (ty != Integer.MIN_VALUE) {
                    Disaster t = manager.spawn(level, DisasterType.TORNADO, ti, new Vec3(tp.x, ty, tp.z), true);
                    if (t != null) {
                        tornadoId = t.id();
                        tornadoesSpawned++;
                        com.cataclysm.disasters.network.ModNetwork.broadcastAlert(level, t);
                    }
                }
            }
        }
    }

    @Override
    protected void saveExtra(CompoundTag tag) { tag.putInt("tornado", tornadoId); tag.putInt("spawned", tornadoesSpawned); }

    @Override
    protected void loadExtra(CompoundTag tag) { tornadoId = tag.getInt("tornado"); tornadoesSpawned = tag.getInt("spawned"); }
}
