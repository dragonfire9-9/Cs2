package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Whiteout winter storm: deep snow accumulation, freezing water, extinguished fires and lethal wind chill. */
public class BlizzardDisaster extends Disaster {
    @Override
    protected int computeDuration() { return 20 * (150 + 60 * intensity); }

    @Override
    protected int fadeInTicks() { return 300; }

    @Override
    public float radius() { return 45 + intensity * 22; }

    @Override
    public int desiredWeather() { return 2; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        float d = manager.environment.windDir;
        motion = new Vec3(Math.cos(d) * 0.03, 0, Math.sin(d) * 0.03);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        pos = pos.add(motion);
        float s = strength();
        float wind = manager.environment.windDir;
        extra[0] = wind;
        extra[1] = s;
        int maxLayers = Math.min(8, 1 + intensity + (intensity >= 4 ? 2 : 0));
        int attempts = (int) ((6 + intensity * 7) * s);
        for (int i = 0; i < attempts && manager.hasBudget(); i++) {
            int[] c = randomColumnNearPlayers(level, radius(), 40);
            if (c == null) continue;
            int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (top == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(c[0], top, c[1]);
            BlockState at = level.getBlockState(p);
            BlockState below = level.getBlockState(p.below());
            if (at.getBlock() instanceof BaseFireBlock) { manager.setBlock(level, p, Blocks.AIR.defaultBlockState()); continue; }
            if (below.is(Blocks.SNOW)) {
                int layers = below.getValue(SnowLayerBlock.LAYERS);
                if (layers < maxLayers) manager.setBlock(level, p.below(), below.setValue(SnowLayerBlock.LAYERS, layers + 1));
                else if (layers == 8 && intensity >= 5) manager.setBlock(level, p, Blocks.SNOW.defaultBlockState());
                continue;
            }
            if (DisasterUtil.isWater(below) && below.getFluidState().isSource()) {
                if (intensity >= 2) manager.setBlock(level, p.below(), intensity >= 4 ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.ICE.defaultBlockState());
                continue;
            }
            if ((at.isAir() || at.canBeReplaced() && !DisasterUtil.isWater(at)) && Blocks.SNOW.defaultBlockState().canSurvive(level, p)) manager.setBlock(level, p, Blocks.SNOW.defaultBlockState());
        }
        Vec3 push = new Vec3(Math.cos(wind), 0, Math.sin(wind)).scale(0.006 * intensity * s);
        for (Entity e : level.getEntities((Entity) null, area(radius(), 30, 60), DisasterUtil::affects)) {
            if (DisasterUtil.horizontalDist(pos, e.getX(), e.getZ()) > radius()) continue;
            float exp = DisasterUtil.exposure(level, e);
            DisasterUtil.push(e, push.scale(exp));
            if (e instanceof LivingEntity le && le.canFreeze() && intensity >= 2 && exp > 0.3f) {
                int add = Mth.ceil((intensity - 1) * 0.9f * exp * s) + 2; // +2 offsets vanilla thaw
                le.setTicksFrozen(Math.min(le.getTicksRequiredToFreeze() + 60, le.getTicksFrozen() + add));
            }
        }
    }
}
