package com.cataclysm.disasters.disaster;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Records every fluid block a disaster placed so it can be drained (or cooled) precisely afterwards,
 * leaving natural water untouched.
 */
public class WaterLedger {
    private final LongOpenHashSet placed = new LongOpenHashSet();
    private LongArrayList drainQueue;

    public int size() { return placed.size(); }
    public boolean contains(BlockPos p) { return placed.contains(p.asLong()); }

    /** Places a still (non-spreading) water source and records it. */
    public boolean placeWater(ServerLevel level, DisasterManager m, BlockPos p) {
        return place(level, m, p, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    public boolean place(ServerLevel level, DisasterManager m, BlockPos p, BlockState state, int flags) {
        if (!m.hasBudget()) return false;
        if (m.setBlock(level, p, state, flags)) { placed.add(p.asLong()); return true; }
        return false;
    }

    /** Removes recorded blocks above {@code minY} (highest first). Returns how many remain recorded above it. */
    public int drainAbove(ServerLevel level, DisasterManager m, int minY, int maxOps, BlockState replacement, boolean onlyFluid) {
        int ops = 0;
        LongArrayList list = new LongArrayList();
        for (long l : placed) if (BlockPos.getY(l) > minY) list.add(l);
        list.sort((a, b) -> Integer.compare(BlockPos.getY(b), BlockPos.getY(a)));
        for (int i = 0; i < list.size() && ops < maxOps && m.hasBudget(); i++) {
            long l = list.getLong(i);
            BlockPos p = BlockPos.of(l);
            placed.remove(l);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (onlyFluid && s.getFluidState().isEmpty()) continue;
            if (!onlyFluid && !s.getFluidState().isSource()) continue;
            m.setBlock(level, p, replacement, Block.UPDATE_ALL);
            ops++;
        }
        int remaining = 0;
        for (long l : placed) if (BlockPos.getY(l) > minY) remaining++;
        return remaining;
    }

    /** Drains everything, highest first, budgeted. Returns true when empty. */
    public boolean drainAll(ServerLevel level, DisasterManager m, int maxOps) {
        if (placed.isEmpty()) return true;
        if (drainQueue == null || drainQueue.isEmpty()) {
            drainQueue = new LongArrayList(placed);
            drainQueue.sort((a, b) -> Integer.compare(BlockPos.getY(b), BlockPos.getY(a)));
        }
        int ops = 0;
        while (!drainQueue.isEmpty() && ops < maxOps && m.hasBudget()) {
            long l = drainQueue.removeLong(0);
            if (!placed.remove(l)) continue;
            BlockPos p = BlockPos.of(l);
            if (!level.isLoaded(p)) continue;
            if (DisasterUtil.isWater(level.getBlockState(p))) { m.setBlock(level, p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL); ops++; }
        }
        return placed.isEmpty();
    }

    /** Converts recorded fluid sources into the given block (used for cooling lava). */
    public boolean convertAll(ServerLevel level, DisasterManager m, int maxOps, java.util.function.Function<BlockPos, BlockState> to) {
        int ops = 0;
        var it = placed.iterator();
        while (it.hasNext() && ops < maxOps && m.hasBudget()) {
            BlockPos p = BlockPos.of(it.nextLong());
            it.remove();
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (!s.getFluidState().isEmpty()) { m.setBlock(level, p, to.apply(p), Block.UPDATE_ALL); ops++; }
        }
        return placed.isEmpty();
    }

    public void save(CompoundTag tag, String key) { tag.put(key, new LongArrayTag(placed.toLongArray())); }

    public void load(CompoundTag tag, String key) {
        placed.clear();
        for (long l : tag.getLongArray(key)) placed.add(l);
    }
}
