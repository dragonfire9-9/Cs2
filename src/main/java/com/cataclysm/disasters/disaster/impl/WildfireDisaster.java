package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.registry.ModParticles;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Wind-driven fire front. Maintains a frontier of burning cells that ignite fuel downwind (grass, brush,
 * canopies); intense fires crown through leaves and throw embers far ahead. Burnt ground is scorched.
 */
public class WildfireDisaster extends Disaster {
    private final LongArrayList front = new LongArrayList();
    private final IntArrayList born = new IntArrayList();
    private float extent = 6;
    private int burned;

    @Override
    protected int computeDuration() { return 20 * (120 + 60 * intensity); }

    @Override
    public float radius() { return extent + 10; }

    @Override
    public int desiredWeather() { return 1; }

    private int maxFront() { return 120 + intensity * 120; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        for (int i = 0; i < 6 + intensity * 3; i++) {
            int[] c = randomInDisk(4);
            ignite(level, manager, c[0], c[1], true);
        }
    }

    private boolean ignite(ServerLevel level, DisasterManager manager, int x, int z, boolean force) {
        int top = DisasterUtil.surfaceY(level, x, z, false);
        if (top == Integer.MIN_VALUE) return false;
        BlockPos p = new BlockPos(x, top, z);
        BlockState at = level.getBlockState(p);
        BlockState below = level.getBlockState(p.below());
        if (!at.isAir() && !at.canBeReplaced()) return false;
        if (DisasterUtil.isWater(at) || DisasterUtil.isWater(below)) return false;
        boolean fuel = DisasterUtil.isFlammable(below) || DisasterUtil.isFlammable(at) || !at.isAir() && at.canBeReplaced()
                || (intensity >= 2 && (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.PODZOL) || below.is(BlockTags.DIRT) && force));
        if (!fuel) return false;
        if (level.isRainingAt(p) && random.nextFloat() < 0.8f) return false;
        BlockState fire = BaseFireBlock.getState(level, p);
        if (!manager.setBlock(level, p, fire)) return false;
        if (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.PODZOL)) manager.setBlock(level, p.below(), random.nextFloat() < 0.6f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT.defaultBlockState());
        if (front.size() < maxFront()) { front.add(p.asLong()); born.add(age); }
        burned++;
        double d = DisasterUtil.horizontalDist(pos, x + 0.5, z + 0.5);
        if (d > extent) extent = (float) d;
        return true;
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        if (front.isEmpty()) { stop(); return; }
        float wind = manager.environment.windDir;
        double wx = Math.cos(wind), wz = Math.sin(wind);
        float windSpeed = manager.environment.windSpeed;
        boolean rain = level.isRaining();
        int spreads = (int) ((3 + intensity * 4) * strength() * (rain ? 0.25f : 1f));
        double cx = 0, cz = 0;
        for (int i = 0; i < front.size(); i++) { BlockPos p = BlockPos.of(front.getLong(i)); cx += p.getX(); cz += p.getZ(); }
        cx /= front.size(); cz /= front.size();
        pos = new Vec3(Mth.lerp(0.05, pos.x, cx), pos.y, Mth.lerp(0.05, pos.z, cz));
        extra[0] = extent;
        extra[1] = front.size();
        extra[2] = wind;

        for (int i = 0; i < spreads && manager.hasBudget(); i++) {
            int idx = random.nextInt(front.size());
            BlockPos p = BlockPos.of(front.getLong(idx));
            double bias = 1.2 + windSpeed / 8.0;
            int dx = (int) Math.round(random.nextGaussian() * 1.6 + wx * bias * random.nextFloat() * 2);
            int dz = (int) Math.round(random.nextGaussian() * 1.6 + wz * bias * random.nextFloat() * 2);
            ignite(level, manager, p.getX() + dx, p.getZ() + dz, false);
            // crown fire climbs into the canopy next to the cell
            if (intensity >= 3 && random.nextFloat() < 0.3f) {
                for (int up = 1; up < 8; up++) {
                    BlockPos q = p.offset(dx, up, dz);
                    BlockState s = level.getBlockState(q);
                    if (s.isAir() && (level.getBlockState(q.below()).is(BlockTags.LEAVES) || level.getBlockState(q.below()).is(BlockTags.LOGS))) {
                        manager.setBlock(level, q, BaseFireBlock.getState(level, q));
                        break;
                    }
                }
            }
        }
        // ember spotting far downwind
        if (intensity >= 4 && random.nextFloat() < 0.04f * intensity) {
            BlockPos p = BlockPos.of(front.getLong(random.nextInt(front.size())));
            double dist = 8 + random.nextFloat() * 6 * intensity;
            ignite(level, manager, Mth.floor(p.getX() + wx * dist + random.nextGaussian() * 3), Mth.floor(p.getZ() + wz * dist + random.nextGaussian() * 3), false);
        }
        // expire burnt-out frontier cells
        for (int i = front.size() - 1; i >= 0; i--) {
            BlockPos p = BlockPos.of(front.getLong(i));
            boolean burning = level.getBlockState(p).getBlock() instanceof BaseFireBlock;
            if (age - born.getInt(i) > 160 || !burning && age - born.getInt(i) > 30) {
                int last = front.size() - 1;
                front.set(i, front.getLong(last)); born.set(i, born.getInt(last));
                front.removeLong(last); born.removeInt(last);
            }
        }
        // radiant heat
        if (age % 20 == 0 && intensity >= 3 && !front.isEmpty()) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area(extent + 6, 10, 20))) {
                BlockPos ep = e.blockPosition();
                for (int k = 0; k < Math.min(24, front.size()); k++) {
                    BlockPos p = BlockPos.of(front.getLong(random.nextInt(front.size())));
                    if (p.distSqr(ep) < 9) { e.igniteForSeconds(3); break; }
                }
            }
        }
        if (age % 4 == 0 && !front.isEmpty()) {
            BlockPos p = BlockPos.of(front.getLong(random.nextInt(front.size())));
            level.sendParticles(ModParticles.SMOKE, p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5, 2, 0.6, 0.6, 0.6, 0.02);
            level.sendParticles(ModParticles.EMBER, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 3, 0.5, 0.5, 0.5, 0.06);
        }
        manager.environment.dryness = Math.max(0, manager.environment.dryness - 0.00002f);
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        tag.put("front", new LongArrayTag(front.toLongArray())); tag.put("born", new IntArrayTag(born.toIntArray()));
        tag.putFloat("extent", extent); tag.putInt("burned", burned);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        front.clear(); born.clear();
        long[] f = tag.getLongArray("front"); int[] b = tag.getIntArray("born");
        for (int i = 0; i < f.length && i < b.length; i++) { front.add(f[i]); born.add(b[i]); }
        extent = tag.getFloat("extent"); burned = tag.getInt("burned");
    }
}
