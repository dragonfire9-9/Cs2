package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Tropical cyclone with a calm eye, a violent eyewall (wind peaks just outside the eye radius and decays
 * outward), spiral rainbands with lightning, tree and roof damage, and a coastal storm surge.
 */
public class HurricaneDisaster extends Disaster {
    private final WaterLedger surge = new WaterLedger();

    @Override
    protected int computeDuration() { return 20 * (220 + 60 * intensity); }

    @Override
    protected int fadeInTicks() { return 600; }

    @Override
    protected int fadeOutTicks() { return 600; }

    @Override
    public float radius() { return 110 + intensity * 35; }

    public float eyeRadius() { return 10 + intensity * 2.5f; }

    @Override
    public int desiredWeather() { return 3; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        var p = nearestPlayer(level, 400);
        float heading = p != null && !natural ? (float) Math.atan2(p.getZ() - pos.z, p.getX() - pos.x) : manager.environment.windDir;
        double sp = 0.035 + intensity * 0.006;
        motion = new Vec3(Math.cos(heading) * sp, 0, Math.sin(heading) * sp);
    }

    /** Normalised wind speed profile (0..1) at a distance from the eye. */
    private double windProfile(double d) {
        double eye = eyeRadius();
        if (d < eye * 0.8) return 0.05 + 0.15 * (d / eye);
        if (d < eye * 1.4) return 1.0;
        return Math.pow(eye * 1.4 / d, 0.55);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        pos = pos.add(motion);
        float s = strength();
        extra[0] = eyeRadius();
        extra[1] = s;

        // ---- wind field
        double r = radius();
        for (Entity e : level.getEntities((Entity) null, area(r, 30, 120), DisasterUtil::affects)) {
            double dx = e.getX() - pos.x, dz = e.getZ() - pos.z;
            double d = Math.sqrt(dx * dx + dz * dz) + 0.01;
            if (d > r) continue;
            double w = windProfile(d) * s * (0.012 + intensity * 0.011) * DisasterUtil.exposure(level, e);
            if (e instanceof ItemEntity) w *= 2;
            double gust = 1 + random.nextGaussian() * 0.35;
            Vec3 f = new Vec3((-dz / d - dx / d * 0.22) * w * gust, w * 0.08, (dx / d - dz / d * 0.22) * w * gust);
            DisasterUtil.push(e, f);
        }

        // ---- rainband lightning
        if (random.nextFloat() < 0.012f * intensity * s) {
            int[] c = randomColumnNearPlayers(level, r, 80);
            if (c != null && DisasterUtil.horizontalDist(pos, c[0], c[1]) > eyeRadius()) strikeLightning(level, c[0], c[1]);
        }

        // ---- structural and vegetation damage near the eyewall
        int attempts = (int) (intensity * 4 * s);
        int maxTier = intensity - 2;
        for (int i = 0; i < attempts && manager.hasBudget() && maxTier >= 0; i++) {
            int[] c = randomColumnNearPlayers(level, r * 0.75, 48);
            if (c == null) continue;
            double d = DisasterUtil.horizontalDist(pos, c[0], c[1]);
            if (random.nextDouble() > windProfile(d)) continue;
            int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (top == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(c[0], top - 1, c[1]);
            BlockState st = level.getBlockState(p);
            int tier = DisasterUtil.resistanceTier(st);
            if (tier < 0 || tier > maxTier) continue;
            if ((st.is(BlockTags.LEAVES) || tier >= 1) && manager.canSpawnDebris() && random.nextFloat() < 0.4f) {
                double dx = c[0] - pos.x, dz = c[1] - pos.z;
                manager.launchDebris(level, p, new Vec3(-dz / d * 0.9, 0.35, dx / d * 0.9));
            } else manager.destroy(level, p, true);
        }

        // ---- storm surge along coastlines
        if (intensity >= 3 && surge.size() < 6000) {
            int surgeHeight = intensity - 2;
            int sea = level.getSeaLevel();
            for (int i = 0; i < 6 * intensity && manager.hasBudget(); i++) {
                int[] c = randomColumnNearPlayers(level, r * 0.6, 56);
                if (c == null) continue;
                int top = DisasterUtil.surfaceY(level, c[0], c[1], true);
                if (top == Integer.MIN_VALUE || top > sea + surgeHeight || top < sea - 2) continue;
                BlockPos base = new BlockPos(c[0], top, c[1]);
                boolean adjacentWater = false;
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos n = base.relative(dir).atY(Math.min(top, sea - 1) + 0);
                    for (int dy = -1; dy <= surgeHeight; dy++) if (DisasterUtil.isWater(level.getBlockState(n.above(dy)))) adjacentWater = true;
                }
                if (!adjacentWater) continue;
                for (int y = top; y < sea + surgeHeight; y++) {
                    BlockPos p = new BlockPos(c[0], y, c[1]);
                    BlockState st = level.getBlockState(p);
                    if (st.isAir() || st.canBeReplaced()) surge.placeWater(level, manager, p);
                    else break;
                }
            }
        }
    }

    @Override
    protected boolean tickEnding(ServerLevel level, DisasterManager manager) {
        return surge.drainAll(level, manager, 250);
    }

    @Override
    protected void saveExtra(CompoundTag tag) { surge.save(tag, "surge"); }

    @Override
    protected void loadExtra(CompoundTag tag) { surge.load(tag, "surge"); }
}
