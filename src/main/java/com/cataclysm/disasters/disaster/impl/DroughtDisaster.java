package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Heatwave and drought: ponds evaporate, grass and crops die, foliage drops and wildfire risk explodes. */
public class DroughtDisaster extends Disaster {
    @Override
    protected int computeDuration() { return 20 * (240 + 120 * intensity); }

    @Override
    protected int fadeInTicks() { return 600; }

    @Override
    public float radius() { return 60 + intensity * 30; }

    @Override
    public int desiredWeather() { return 1; }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        float s = strength();
        extra[0] = s;
        manager.environment.dryness = Math.min(1, manager.environment.dryness + 0.0004f * intensity * s);
        int attempts = (int) ((2 + intensity * 3) * s);
        for (int i = 0; i < attempts && manager.hasBudget(); i++) {
            int[] c = randomColumnNearPlayers(level, radius(), 48);
            if (c == null) continue;
            int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (top == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(c[0], top - 1, c[1]);
            BlockState st = level.getBlockState(p);
            if (DisasterUtil.isWater(st) && st.getFluidState().isSource()) {
                var biome = level.getBiome(p);
                boolean bigWater = biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER) && intensity < 4;
                if (!bigWater && intensity >= 2) manager.setBlock(level, p, Blocks.AIR.defaultBlockState());
                continue;
            }
            BlockPos above = p.above();
            BlockState plant = level.getBlockState(above);
            if (st.is(Blocks.FARMLAND)) { manager.setBlock(level, p, Blocks.DIRT.defaultBlockState()); continue; }
            if (st.is(BlockTags.CROPS) && intensity >= 2) { manager.setBlock(level, p, Blocks.AIR.defaultBlockState()); continue; }
            if (st.is(Blocks.SHORT_GRASS) || st.is(Blocks.FERN) || st.is(BlockTags.FLOWERS) || st.is(Blocks.TALL_GRASS)) {
                manager.setBlock(level, p, random.nextFloat() < 0.35f && Blocks.DEAD_BUSH.defaultBlockState().canSurvive(level, p) ? Blocks.DEAD_BUSH.defaultBlockState() : Blocks.AIR.defaultBlockState());
                continue;
            }
            if (st.is(Blocks.GRASS_BLOCK) && intensity >= 2 && random.nextFloat() < 0.5f) {
                manager.setBlock(level, p, intensity >= 3 && random.nextBoolean() ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                continue;
            }
            if (st.is(BlockTags.LEAVES) && intensity >= 4 && random.nextFloat() < 0.25f) { manager.destroy(level, p, true); continue; }
            if (plant.is(Blocks.SHORT_GRASS)) manager.setBlock(level, above, Blocks.AIR.defaultBlockState());
        }
        // dehydration
        if (level.isDay() && age % 20 == 0) {
            for (ServerPlayer p : level.players()) {
                if (p.isCreative() || p.isSpectator()) continue;
                if (DisasterUtil.horizontalDist(pos, p.getX(), p.getZ()) < radius() && DisasterUtil.exposure(level, p) > 0.6f) p.causeFoodExhaustion(0.35f * intensity * s);
            }
        }
        // extreme heat ignites wildfires
        if (intensity >= 3 && random.nextFloat() < 0.00025f * intensity && !manager.hasActive(DisasterType.WILDFIRE)) {
            int[] c = randomColumnNearPlayers(level, radius(), 60);
            if (c != null) {
                int y = DisasterUtil.surfaceY(level, c[0], c[1], true);
                if (y != Integer.MIN_VALUE) {
                    Disaster w = manager.spawn(level, DisasterType.WILDFIRE, Mth.clamp(intensity - 1, 1, 5), new Vec3(c[0] + 0.5, y, c[1] + 0.5), true);
                    if (w != null) com.cataclysm.disasters.network.ModNetwork.broadcastAlert(level, w);
                }
            }
        }
    }
}
