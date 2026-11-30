package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.entity.HailstoneEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Convective hail: ice stones whose size scales with intensity rain down across the storm footprint. */
public class HailstormDisaster extends Disaster {
    @Override
    protected int computeDuration() { return 20 * (90 + 40 * intensity); }

    @Override
    protected int fadeInTicks() { return 160; }

    @Override
    public float radius() { return 35 + intensity * 15; }

    @Override
    public int desiredWeather() { return intensity >= 3 ? 3 : 2; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        float d = manager.environment.windDir;
        motion = new Vec3(Math.cos(d) * 0.05, 0, Math.sin(d) * 0.05);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        pos = pos.add(motion);
        float s = strength();
        extra[0] = s;
        float rate = (float) (0.55 * Math.pow(intensity, 1.3) * s);
        while (rate > 0) {
            if (random.nextFloat() < rate) {
                int[] c = randomColumnNearPlayers(level, radius(), 26);
                if (c != null) {
                    int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
                    if (top != Integer.MIN_VALUE) {
                        float size = 0.35f + random.nextFloat() * 0.5f * intensity;
                        var h = new HailstoneEntity(level, c[0] + random.nextDouble(), Math.min(level.getMaxBuildHeight() - 2, top + 32 + random.nextInt(16)), c[1] + random.nextDouble(), size);
                        h.setDeltaMovement(motion.x * 6 + random.nextGaussian() * 0.03, -1.1 - size * 0.15, motion.z * 6 + random.nextGaussian() * 0.03);
                        level.addFreshEntity(h);
                    }
                }
            }
            rate -= 1;
        }
    }
}
