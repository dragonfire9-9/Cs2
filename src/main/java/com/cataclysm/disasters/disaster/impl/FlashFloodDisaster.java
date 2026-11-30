package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Water rises from the lowest terrain of a basin, filling valleys and buildings up to a rising level, carrying
 * entities along a current, then recedes and drains every block it added.
 */
public class FlashFloodDisaster extends Disaster {
    private final WaterLedger water = new WaterLedger();
    private int baseY = Integer.MIN_VALUE;
    private float level;
    private float flowAngle;
    private IntArrayList columns;
    private int cursor;
    private int recedeTicks;

    @Override
    protected int computeDuration() { return 20 * (90 + 40 * intensity); }

    @Override
    protected int fadeOutTicks() { return 20; }

    @Override
    public float radius() { return 14 + intensity * 8; }

    public int maxRise() { return 1 + intensity; }

    @Override
    public int desiredWeather() { return 3; }

    @Override
    protected void onStart(ServerLevel lvl, DisasterManager manager) {
        // find the basin floor near the target
        int best = Integer.MAX_VALUE;
        Vec3 bestPos = pos;
        for (int i = 0; i < 96; i++) {
            int[] c = randomInDisk(radius());
            int y = DisasterUtil.surfaceY(lvl, c[0], c[1], true);
            if (y == Integer.MIN_VALUE) continue;
            if (y < best) { best = y; bestPos = new Vec3(c[0] + 0.5, y, c[1] + 0.5); }
        }
        if (best == Integer.MAX_VALUE) best = Mth.floor(pos.y);
        baseY = best;
        pos = new Vec3((pos.x + bestPos.x) / 2, best, (pos.z + bestPos.z) / 2);
        flowAngle = random.nextFloat() * Mth.TWO_PI;
        level = baseY;
    }

    private void buildColumns() {
        columns = new IntArrayList();
        int r = Mth.ceil(radius());
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (dx * dx + dz * dz <= r * r) columns.add((dx + 512) << 10 | (dz + 512));
        // shuffle so the flood spreads organically instead of row by row
        for (int i = columns.size() - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = columns.getInt(i); columns.set(i, columns.getInt(j)); columns.set(j, t); }
    }

    @Override
    protected void tickActive(ServerLevel lvl, DisasterManager manager) {
        if (baseY == Integer.MIN_VALUE) onStart(lvl, manager);
        if (columns == null) buildColumns();
        float p = progress();
        float rise = p < 0.35f ? p / 0.35f : 1f;
        level = baseY + rise * maxRise();
        extra[0] = level;
        extra[1] = baseY;
        extra[2] = flowAngle;
        int top = Mth.floor(level);

        int cx = Mth.floor(pos.x), cz = Mth.floor(pos.z);
        int ops = 0;
        for (int n = 0; n < 160 && manager.hasBudget(); n++) {
            int packed = columns.getInt(cursor);
            cursor = (cursor + 1) % columns.size();
            int x = cx + (packed >> 10) - 512, z = cz + (packed & 1023) - 512;
            if (!DisasterUtil.loaded(lvl, x, z)) continue;
            for (int y = baseY; y <= top; y++) {
                BlockPos bp = new BlockPos(x, y, z);
                BlockState st = lvl.getBlockState(bp);
                if (DisasterUtil.isWater(st) && st.getFluidState().isSource()) continue;
                boolean open = st.isAir() || st.canBeReplaced() || DisasterUtil.isWater(st);
                if (!open && intensity >= 4 && DisasterUtil.resistanceTier(st) <= 0 && random.nextFloat() < 0.3f) open = true;
                if (open && hasSupport(lvl, bp)) { if (water.placeWater(lvl, manager, bp)) ops++; }
            }
            if (ops > 260) break;
        }

        // currents
        Vec3 flow = new Vec3(Math.cos(flowAngle), 0, Math.sin(flowAngle)).scale(0.012 * intensity);
        for (Entity e : lvl.getEntities((Entity) null, area(radius(), 4, maxRise() + 4), DisasterUtil::affects)) {
            if (!e.isInWater()) continue;
            DisasterUtil.push(e, flow.add(0, e instanceof LivingEntity ? -0.004 * intensity : 0, 0));
            if (intensity >= 4 && e instanceof LivingEntity le && age % 30 == 0) le.hurt(lvl.damageSources().drown(), 1 + intensity - 4);
        }
        if (age % 200 == 0) flowAngle += (random.nextFloat() - 0.5f) * 0.6f;
    }

    /** Water only fills cells that are bounded below (so it pools rather than hanging in the air). */
    private boolean hasSupport(ServerLevel lvl, BlockPos p) {
        BlockState below = lvl.getBlockState(p.below());
        return !below.isAir() || water.contains(p.below());
    }

    @Override
    protected boolean tickEnding(ServerLevel lvl, DisasterManager manager) {
        int total = 20 * (25 + 10 * intensity);
        recedeTicks++;
        float t = Mth.clamp(recedeTicks / (float) total, 0, 1);
        level = baseY + maxRise() * (1 - t);
        extra[0] = level;
        if (t < 1) { water.drainAbove(lvl, manager, Mth.floor(level), 180, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), true); return false; }
        return water.drainAll(lvl, manager, 300);
    }

    @Override
    public float strength() { return isEnding() ? 0.4f : super.strength(); }

    @Override
    protected void saveExtra(CompoundTag tag) {
        water.save(tag, "water"); tag.putInt("base", baseY); tag.putFloat("flow", flowAngle); tag.putInt("recede", recedeTicks);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        water.load(tag, "water"); baseY = tag.contains("base") ? tag.getInt("base") : Integer.MIN_VALUE; flowAngle = tag.getFloat("flow"); recedeTicks = tag.getInt("recede");
    }
}
