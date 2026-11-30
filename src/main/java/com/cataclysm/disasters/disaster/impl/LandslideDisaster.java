package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.registry.ModParticles;
import com.cataclysm.disasters.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Slope failure. Locates the steepest nearby slope, then progressively detaches the surface layers from the
 * head scarp downwards; the material slides downhill as falling blocks and re-deposits at the toe.
 */
public class LandslideDisaster extends Disaster {
    private double dx = 1, dz;
    private float row;
    private boolean init;

    @Override
    protected int computeDuration() { return 20 * (30 + 10 * intensity); }

    @Override
    protected int fadeInTicks() { return 1; }

    public int length() { return 14 + intensity * 8; }
    public int halfWidth() { return 4 + intensity * 2; }
    public int depth() { return 1 + intensity / 2; }

    @Override
    public float radius() { return length() + 10; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        double best = -1;
        Vec3 bestPos = pos;
        for (int i = 0; i < 72; i++) {
            int[] c = randomInDisk(32);
            int h = DisasterUtil.surfaceY(level, c[0], c[1], true);
            if (h == Integer.MIN_VALUE) continue;
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                int x2 = Mth.floor(c[0] + Math.cos(a) * 5), z2 = Mth.floor(c[1] + Math.sin(a) * 5);
                int h2 = DisasterUtil.surfaceY(level, x2, z2, true);
                if (h2 == Integer.MIN_VALUE) continue;
                double slope = (h - h2) / 5.0;
                if (slope > best) { best = slope; bestPos = new Vec3(c[0] + 0.5, h, c[1] + 0.5); dx = Math.cos(a); dz = Math.sin(a); }
            }
        }
        pos = bestPos;
        motion = new Vec3(dx, 0, dz).scale(0.1);
        init = true;
        level.playSound(null, pos.x, pos.y, pos.z, ModSounds.LANDSLIDE, SoundSource.BLOCKS, 5f + intensity, 0.8f);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        if (!init) onStart(level, manager);
        float speed = 0.25f + intensity * 0.05f;
        int prev = Mth.floor(row);
        row = Math.min(length(), row + speed);
        extra[0] = row;
        extra[1] = length();
        for (int r = prev; r < Mth.floor(row); r++) detachRow(level, manager, r);

        Vec3 down = new Vec3(dx, 0, dz);
        double cx = pos.x + dx * row, cz = pos.z + dz * row;
        for (Entity e : level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(cx - 12, pos.y - 40, cz - 12, cx + 12, pos.y + 10, cz + 12), DisasterUtil::affects)) {
            DisasterUtil.push(e, down.scale(0.06 + intensity * 0.02).add(0, 0.02, 0));
            if (e instanceof LivingEntity le && age % 15 == 0) le.hurt(level.damageSources().inWall(), intensity);
        }
        if (row >= length() && age > 20 * 12) stop();
    }

    private void detachRow(ServerLevel level, DisasterManager manager, int r) {
        int hw = halfWidth();
        double taper = Math.sin(Math.PI * Math.min(1, (r + 1.0) / length())) * 0.5 + 0.5;
        int w = Math.max(2, (int) (hw * taper));
        for (int o = -w; o <= w; o++) {
            int x = Mth.floor(pos.x + dx * r - dz * o), z = Mth.floor(pos.z + dz * r + dx * o);
            int top = DisasterUtil.surfaceY(level, x, z, false);
            if (top == Integer.MIN_VALUE) continue;
            if (random.nextInt(4) == 0) level.sendParticles(ModParticles.DUST, x + 0.5, top + 0.5, z + 0.5, 3, 1, 0.5, 1, 0.03);
            for (int y = top - 1; y >= top - depth() - 6 && manager.hasBudget(); y--) {
                BlockPos p = new BlockPos(x, y, z);
                BlockState s = level.getBlockState(p);
                if (s.isAir()) continue;
                boolean vegetation = s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS);
                int tier = DisasterUtil.resistanceTier(s);
                boolean soil = tier >= 0 && tier <= 2 || intensity >= 4 && tier <= 4;
                if (!vegetation && !soil) break;
                if (DisasterUtil.isProtected(level, p, s) || !s.getFluidState().isEmpty()) break;
                if (!vegetation && y < top - depth() - (s.is(BlockTags.LEAVES) ? 6 : 0) - 1) break;
                if (tier == 0 && !vegetation) { manager.destroy(level, p, false); continue; }
                BlockState fallState = s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE) ? Blocks.COBBLESTONE.defaultBlockState()
                        : s.is(Blocks.GRASS_BLOCK) && random.nextBoolean() ? Blocks.DIRT.defaultBlockState() : s;
                if (!manager.consume()) return;
                if (fallState != s) level.setBlock(p, fallState, 2);
                FallingBlockEntity fb = FallingBlockEntity.fall(level, p, fallState);
                fb.setDeltaMovement(dx * (0.35 + intensity * 0.08) + random.nextGaussian() * 0.04, 0.1, dz * (0.35 + intensity * 0.08) + random.nextGaussian() * 0.04);
                fb.setHurtsEntities(1.2f, 30);
                fb.dropItem = false;
            }
        }
    }

    @Override
    protected void saveExtra(CompoundTag tag) { tag.putDouble("dx", dx); tag.putDouble("dz", dz); tag.putFloat("row", row); tag.putBoolean("init", init); }

    @Override
    protected void loadExtra(CompoundTag tag) { dx = tag.getDouble("dx"); dz = tag.getDouble("dz"); row = tag.getFloat("row"); init = tag.getBoolean("init"); }
}
