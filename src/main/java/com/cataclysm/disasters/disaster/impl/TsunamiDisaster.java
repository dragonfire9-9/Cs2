package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.registry.ModParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A wave train approaching from the open ocean. The wave is simulated as a moving band of real water
 * columns: the front row is raised to the crest height (destroying weak structures), rows behind the crest
 * fall back to an inundation level, and after run-up the whole inundation drains back to the sea.
 */
public class TsunamiDisaster extends Disaster {
    private final WaterLedger water = new WaterLedger();
    private final Int2ObjectOpenHashMap<LongArrayList> rows = new Int2ObjectOpenHashMap<>();
    private double ux, uz; // inland direction
    private int processedRow = -1;
    private float front;
    private boolean initialised;
    private boolean dying;
    private int startDist;

    @Override
    protected int computeDuration() { return 20 * (70 + 30 * intensity); }

    @Override
    protected int fadeInTicks() { return 1; }

    @Override
    protected int fadeOutTicks() { return 40; }

    public int crestHeight() { return 3 * intensity; }
    public int halfWidth() { return 18 + intensity * 9; }
    public float speed() { return 0.32f + intensity * 0.05f; }
    public int inlandDistance() { return 25 + 22 * intensity; }

    @Override
    public float radius() { return startDist + inlandDistance() + 10; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        Vec3 target = pos;
        double bestScore = -1, bdx = 1, bdz = 0;
        for (int i = 0; i < 16; i++) {
            double a = i / 16.0 * Math.PI * 2;
            double dx = Math.cos(a), dz = Math.sin(a);
            double score = 0;
            for (int r = 24; r <= 200; r += 16) {
                int x = Mth.floor(target.x + dx * r), z = Mth.floor(target.z + dz * r);
                if (!DisasterUtil.loaded(level, x, z)) break;
                BlockPos bp = new BlockPos(x, level.getSeaLevel() - 1, z);
                if (DisasterUtil.isWater(level.getBlockState(bp))) score += 1 + (level.getBiome(bp).is(BiomeTags.IS_OCEAN) ? 1 : 0);
            }
            if (score > bestScore) { bestScore = score; bdx = dx; bdz = dz; }
        }
        if (bestScore <= 0) { double a = random.nextDouble() * Math.PI * 2; bdx = Math.cos(a); bdz = Math.sin(a); }
        ux = -bdx; uz = -bdz;
        startDist = 45 + intensity * 10;
        pos = new Vec3(target.x - ux * startDist, level.getSeaLevel(), target.z - uz * startDist);
        motion = new Vec3(ux, 0, uz).scale(speed());
        initialised = true;
    }

    private float heightAt(int row) {
        float h = crestHeight();
        if (row <= startDist) return h;
        float t = (row - startDist) / (float) inlandDistance();
        return h * (float) Math.pow(Math.max(0, 1 - t), 0.75);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        if (!initialised) onStart(level, manager);
        int sea = level.getSeaLevel();
        if (!dying) {
            float target = front + speed();
            while (processedRow < Mth.floor(target) && manager.budget() > halfWidth() * 6) {
                int row = processedRow + 1;
                int flooded = raiseRow(level, manager, row, sea);
                processedRow = row;
                if (row > startDist + 4 && (flooded < halfWidth() / 4 || heightAt(row) < 0.8f)) { dying = true; break; }
                lowerRow(level, manager, row - (6 + intensity), sea);
            }
            front = Math.min(target, processedRow);
        } else {
            extra[1] = Math.max(0, extra[1] - 0.05f);
            if (extra[1] <= 0.05f) stop();
        }
        extra[0] = front;
        if (!dying) extra[1] = heightAt(Math.max(0, processedRow));
        extra[2] = halfWidth();
        extra[3] = sea;

        // the breaking wave carries everything with it
        double fx = pos.x + ux * front, fz = pos.z + uz * front;
        double h = extra[1];
        var box = new net.minecraft.world.phys.AABB(fx - halfWidth() - 12, sea - 4, fz - halfWidth() - 12, fx + halfWidth() + 12, sea + h + 6, fz + halfWidth() + 12);
        for (Entity e : level.getEntities((Entity) null, box, DisasterUtil::affects)) {
            double along = (e.getX() - pos.x) * ux + (e.getZ() - pos.z) * uz;
            double across = -(e.getX() - pos.x) * uz + (e.getZ() - pos.z) * ux;
            if (Math.abs(across) > halfWidth() || along > front + 3 || along < front - 14) continue;
            double k = (0.05 + intensity * 0.035) * (1 - Math.abs(along - front) / 17);
            DisasterUtil.push(e, new Vec3(ux * k, e.isInWater() ? 0.04 + k * 0.3 : 0.02, uz * k));
        }
        if (age % 2 == 0 && h > 1) {
            for (int i = 0; i < 4; i++) {
                double w = (random.nextDouble() * 2 - 1) * halfWidth();
                double px = fx - uz * w, pz = fz + ux * w;
                level.sendParticles(ModParticles.SPRAY, px, sea + h, pz, 3, 1.0, 0.6, 1.0, 0.15);
            }
        }
    }

    private int raiseRow(ServerLevel level, DisasterManager manager, int row, int sea) {
        float h = heightAt(row);
        int flooded = 0;
        LongArrayList list = new LongArrayList();
        int hw = halfWidth();
        for (int w = -hw; w <= hw; w++) {
            double edge = 1 - Math.pow(Math.abs(w) / (double) hw, 4);
            int top = sea - 1 + Mth.floor(h * edge);
            int x = Mth.floor(pos.x + ux * row - uz * w), z = Mth.floor(pos.z + uz * row + ux * w);
            if (!DisasterUtil.loaded(level, x, z)) continue;
            int ground = DisasterUtil.groundY(level, x, z);
            if (ground > top) continue;
            boolean any = false;
            for (int y = Math.max(ground, sea - 1); y <= top; y++) {
                BlockPos bp = new BlockPos(x, y, z);
                BlockState st = level.getBlockState(bp);
                if (DisasterUtil.isWater(st) && st.getFluidState().isSource()) { any = true; continue; }
                int tier = DisasterUtil.resistanceTier(st);
                if (st.isAir() || st.canBeReplaced() || tier >= 0 && tier < intensity) {
                    if (!st.isAir() && !st.canBeReplaced() && manager.canSpawnDebris() && random.nextFloat() < 0.04f)
                        manager.launchDebris(level, bp, new Vec3(ux * 0.7, 0.3, uz * 0.7));
                    if (water.placeWater(level, manager, bp)) { list.add(bp.asLong()); any = true; }
                }
            }
            if (any) flooded++;
        }
        rows.put(row, list);
        return flooded;
    }

    /** Behind the crest the water falls to an inundation level that keeps flowing inland. */
    private void lowerRow(ServerLevel level, DisasterManager manager, int row, int sea) {
        LongArrayList list = rows.remove(row);
        if (list == null) return;
        int keep = sea - 1 + Mth.floor(heightAt(row) * 0.3f);
        for (int i = 0; i < list.size(); i++) {
            BlockPos p = BlockPos.of(list.getLong(i));
            if (p.getY() > keep && DisasterUtil.isWater(level.getBlockState(p))) manager.setBlock(level, p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected boolean tickEnding(ServerLevel level, DisasterManager manager) {
        rows.clear();
        return water.drainAll(level, manager, 320);
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        water.save(tag, "water");
        tag.putDouble("ux", ux); tag.putDouble("uz", uz); tag.putInt("row", processedRow); tag.putFloat("front", front);
        tag.putBoolean("init", initialised); tag.putBoolean("dying", dying); tag.putInt("start", startDist);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        water.load(tag, "water");
        ux = tag.getDouble("ux"); uz = tag.getDouble("uz"); processedRow = tag.getInt("row"); front = tag.getFloat("front");
        initialised = tag.getBoolean("init"); dying = tag.getBoolean("dying"); startDist = tag.getInt("start");
    }
}
