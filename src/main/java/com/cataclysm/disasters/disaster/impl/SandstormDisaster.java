package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Haboob: a wall of sand driven by wind. Erodes vegetation, migrates dunes into hollows and blinds the exposed. */
public class SandstormDisaster extends Disaster {
    private float windAngle;

    @Override
    protected int computeDuration() { return 20 * (110 + 50 * intensity); }

    @Override
    protected int fadeInTicks() { return 240; }

    @Override
    public float radius() { return 50 + intensity * 20; }

    @Override
    public int desiredWeather() { return 1; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        windAngle = manager.environment.windDir;
        motion = new Vec3(Math.cos(windAngle), 0, Math.sin(windAngle)).scale(0.06 + intensity * 0.015);
        pos = pos.subtract(motion.normalize().scale(radius() * 0.6)); // the wall arrives from upwind
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        pos = pos.add(motion);
        float s = strength();
        extra[0] = windAngle;
        extra[1] = s;
        Vec3 dir = new Vec3(Math.cos(windAngle), 0, Math.sin(windAngle));
        for (Entity e : level.getEntities((Entity) null, area(radius(), 30, 50), DisasterUtil::affects)) {
            if (DisasterUtil.horizontalDist(pos, e.getX(), e.getZ()) > radius()) continue;
            float exp = DisasterUtil.exposure(level, e);
            DisasterUtil.push(e, dir.scale(0.008 * intensity * s * exp * (1 + random.nextGaussian() * 0.4)));
            if (e instanceof LivingEntity le && exp > 0.5f && age % 40 == 0) {
                if (intensity >= 3) le.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, intensity >= 5 ? 1 : 0, true, false));
                if (intensity >= 4 && le.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) le.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, true, false));
                if (intensity >= 5 && le.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) le.hurt(level.damageSources().cactus(), 1f);
            }
        }
        int attempts = (int) (intensity * 4 * s);
        for (int i = 0; i < attempts && manager.hasBudget(); i++) {
            int[] c = randomColumnNearPlayers(level, radius(), 40);
            if (c == null) continue;
            int top = DisasterUtil.surfaceY(level, c[0], c[1], true);
            if (top == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(c[0], top, c[1]);
            BlockState at = level.getBlockState(p);
            if (!at.isAir() && DisasterUtil.resistanceTier(at) == 0 && !at.is(BlockTags.LEAVES)) { manager.destroy(level, p, true); continue; }
            if (intensity >= 3 && at.isAir()) {
                // deposition in hollows: fill if most neighbours stand higher
                int higher = 0;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int ny = DisasterUtil.surfaceY(level, c[0] + d.getStepX(), c[1] + d.getStepZ(), true);
                    if (ny > top) higher++;
                }
                BlockState below = level.getBlockState(p.below());
                if (higher >= 3 && (below.is(BlockTags.SAND) || below.is(BlockTags.DIRT) || below.is(BlockTags.TERRACOTTA)))
                    manager.setBlock(level, p, below.is(Blocks.RED_SAND) ? Blocks.RED_SAND.defaultBlockState() : Blocks.SAND.defaultBlockState());
            }
        }
    }

    @Override
    protected void saveExtra(net.minecraft.nbt.CompoundTag tag) { tag.putFloat("wind", windAngle); }

    @Override
    protected void loadExtra(net.minecraft.nbt.CompoundTag tag) { windAngle = tag.getFloat("wind"); }
}
