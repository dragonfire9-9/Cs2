package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.entity.DebrisEntity;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Straight-line derecho winds with gusts: strips foliage, rips roofs, uproots whole trees and launches debris. */
public class WindstormDisaster extends Disaster {
    private float windAngle;

    @Override
    protected int computeDuration() { return 20 * (100 + 40 * intensity); }

    @Override
    protected int fadeInTicks() { return 200; }

    @Override
    public float radius() { return 70 + intensity * 30; }

    @Override
    public int desiredWeather() { return intensity >= 3 ? 2 : 0; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        windAngle = manager.environment.windDir;
        motion = new Vec3(Math.cos(windAngle), 0, Math.sin(windAngle)).scale(0.08);
    }

    private float gust() { return 0.65f + 0.35f * Mth.sin(age * 0.045f) + 0.2f * Mth.sin(age * 0.17f + 1.3f); }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        pos = pos.add(motion);
        windAngle += (random.nextFloat() - 0.5f) * 0.004f;
        float s = strength(), g = gust();
        extra[0] = windAngle;
        extra[1] = g * s;
        Vec3 dir = new Vec3(Math.cos(windAngle), 0, Math.sin(windAngle));
        for (Entity e : level.getEntities((Entity) null, area(radius(), 30, 60), DisasterUtil::affects)) {
            if (DisasterUtil.horizontalDist(pos, e.getX(), e.getZ()) > radius()) continue;
            double k = 0.0095 * intensity * s * g * DisasterUtil.exposure(level, e) * (e instanceof ItemEntity || e instanceof DebrisEntity ? 2.5 : 1);
            DisasterUtil.push(e, dir.scale(k).add(0, k * 0.12, 0));
        }
        int maxTier = intensity - 2;
        int attempts = (int) ((2 + intensity * 4) * s * g);
        for (int i = 0; i < attempts && manager.hasBudget() && maxTier >= 0; i++) {
            int[] c = randomColumnNearPlayers(level, radius(), 48);
            if (c == null) continue;
            int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (top == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(c[0], top - 1, c[1]);
            BlockState st = level.getBlockState(p);
            int tier = DisasterUtil.resistanceTier(st);
            if (tier < 0 || tier > maxTier) continue;
            Vec3 v = dir.scale(0.6 + intensity * 0.12).add(0, 0.25 + random.nextFloat() * 0.2, 0);
            if (st.is(BlockTags.LEAVES) && intensity >= 4 && random.nextFloat() < 0.04f * intensity) { uproot(level, manager, p, v); continue; }
            if (manager.canSpawnDebris() && random.nextFloat() < 0.35f) manager.launchDebris(level, p, v);
            else manager.destroy(level, p, true);
        }
    }

    /** Topples an entire tree: every connected log and leaf becomes debris travelling downwind. */
    private void uproot(ServerLevel level, DisasterManager manager, BlockPos start, Vec3 v) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList queue = new LongArrayList();
        queue.add(start.asLong());
        int limit = 90;
        boolean hasLog = false;
        LongArrayList tree = new LongArrayList();
        while (!queue.isEmpty() && tree.size() < limit) {
            long l = queue.removeLong(queue.size() - 1);
            if (!seen.add(l)) continue;
            BlockPos p = BlockPos.of(l);
            BlockState s = level.getBlockState(p);
            if (!(s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) || DisasterUtil.isProtected(level, p, s)) continue;
            if (s.is(BlockTags.LOGS)) hasLog = true;
            tree.add(l);
            for (Direction d : Direction.values()) queue.add(p.relative(d).asLong());
        }
        if (!hasLog) return;
        tree.sort((a, b) -> Integer.compare(BlockPos.getY(b), BlockPos.getY(a)));
        for (int i = 0; i < tree.size() && manager.hasBudget(); i++) {
            BlockPos p = BlockPos.of(tree.getLong(i));
            if (i % 3 == 0 && manager.canSpawnDebris()) manager.launchDebris(level, p, v.add(random.nextGaussian() * 0.1, random.nextFloat() * 0.2, random.nextGaussian() * 0.1));
            else manager.destroy(level, p, i % 5 == 0);
        }
    }

    @Override
    protected void saveExtra(net.minecraft.nbt.CompoundTag tag) { tag.putFloat("wind", windAngle); }

    @Override
    protected void loadExtra(net.minecraft.nbt.CompoundTag tag) { windAngle = tag.getFloat("wind"); }
}
