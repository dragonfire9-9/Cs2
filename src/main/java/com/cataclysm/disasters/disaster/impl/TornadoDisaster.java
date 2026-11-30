package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.entity.DebrisEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Rankine-vortex tornado. Entities feel tangential, inflow and updraft forces; blocks inside the funnel are
 * torn loose by resistance tier and become orbiting debris. Moves along a meandering track and ropes out.
 */
public class TornadoDisaster extends Disaster {
    private float heading;
    private float speed;

    @Override
    protected int computeDuration() { return 20 * (45 + 25 * intensity); }

    @Override
    protected int fadeInTicks() { return 120; }

    @Override
    protected int fadeOutTicks() { return Math.max(200, duration / 5); }

    /** Radius of the visible condensation funnel at ground level. */
    public float funnelRadius() {
        float base = 2.5f + intensity * 2.7f;
        float s = strength();
        return base * (0.25f + 0.75f * s);
    }

    @Override
    public float radius() { return funnelRadius() * 3.2f + 6; }

    @Override
    public int desiredWeather() { return 3; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        speed = 0.09f + intensity * 0.035f;
        var p = nearestPlayer(level, 200);
        if (p != null && !natural) {
            heading = (float) Math.atan2(p.getZ() - pos.z, p.getX() - pos.x) + (random.nextFloat() - 0.5f) * 0.5f;
        } else {
            heading = manager.environment.windDir + (random.nextFloat() - 0.5f) * 1.2f;
        }
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        // ---- motion: meandering track
        heading += (random.nextFloat() - 0.5f) * 0.035f + Mth.sin(age * 0.013f) * 0.004f;
        motion = new Vec3(Math.cos(heading) * speed, 0, Math.sin(heading) * speed);
        double nx = pos.x + motion.x, nz = pos.z + motion.z;
        int ground = DisasterUtil.surfaceY(level, Mth.floor(nx), Mth.floor(nz), true);
        if (ground == Integer.MIN_VALUE) { stop(); return; } // moved into unloaded terrain: dissipate
        pos = new Vec3(nx, Mth.lerp(0.2, pos.y, ground), nz);
        float fr = funnelRadius();
        float s = strength();
        extra[0] = fr;
        extra[1] = 55 + intensity * 10;
        extra[2] = 0.15f + intensity * 0.05f;

        applyForces(level, fr, s);
        if (s > 0.2f) destroyBlocks(level, manager, fr, s);

        if (age % 5 == 0) {
            int[] c = randomInDisk(fr * 1.6);
            int y = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (y != Integer.MIN_VALUE) {
                BlockState ground2 = level.getBlockState(new BlockPos(c[0], y - 1, c[1]));
                if (!ground2.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground2), c[0] + 0.5, y + 0.5, c[1] + 0.5, 6, 1, 0.5, 1, 0.3);
            }
        }
        if (intensity >= 3 && random.nextInt(260 - intensity * 30) == 0) {
            int[] c = randomInDisk(fr * 8);
            strikeLightning(level, c[0], c[1]);
        }
    }

    private void applyForces(ServerLevel level, float fr, float s) {
        double influence = radius();
        double top = pos.y + 30 + intensity * 9;
        for (Entity e : level.getEntities((Entity) null, area(influence, 6, 80), DisasterUtil::affects)) {
            double dx = e.getX() - pos.x, dz = e.getZ() - pos.z;
            double dist = Math.sqrt(dx * dx + dz * dz) + 0.01;
            if (dist > influence) continue;
            double fall = Math.pow(1 - dist / influence, 1.4);
            double power = (0.35 + intensity * 0.32) * s * fall;
            double mass = e instanceof ItemEntity || e instanceof DebrisEntity ? 1.4 : e instanceof Player ? 0.85 : e instanceof LivingEntity le ? 1.0 / Math.max(0.6, le.getBbWidth() * le.getBbHeight()) : 1.0;
            power *= Math.min(1.6, mass);
            double tx = -dz / dist, tz = dx / dist;           // counter-clockwise rotation
            double ix = -dx / dist, iz = -dz / dist;           // inflow
            double tangential = power * 0.16;
            double inflow = power * (dist > fr ? 0.075 : 0.02);
            double up = 0;
            if (dist < fr * 1.35) {
                up = power * 0.16 * (1 - dist / (fr * 1.35)) + 0.03 * s;
                if (e.getY() > top) { up = -0.05; inflow = -power * 0.25; } // ejected near the cloud base
            }
            Vec3 f = new Vec3(tx * tangential + ix * inflow, up, tz * tangential + iz * inflow);
            DisasterUtil.push(e, f);
            if (e instanceof DebrisEntity d && dist < fr * 2.2) d.suspended = 12;
            if (e instanceof LivingEntity le && dist < fr && age % 20 == 0 && intensity >= 2)
                le.hurt(level.damageSources().flyIntoWall(), 0.5f + intensity * 0.5f);
        }
    }

    private void destroyBlocks(ServerLevel level, DisasterManager manager, float fr, float s) {
        int attempts = (int) ((4 + intensity * 6) * s);
        int maxTier = intensity - 1;
        int maxDepth = intensity >= 5 ? 3 : intensity >= 3 ? 1 : 0;
        for (int i = 0; i < attempts && manager.hasBudget(); i++) {
            int[] c = randomInDisk(fr * 1.1);
            int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (top == Integer.MIN_VALUE) continue;
            if (random.nextFloat() < 0.45f) {
                // volumetric sample: tear walls and roofs from the side
                int y = Mth.floor(pos.y) + random.nextInt(14) - 2;
                BlockPos p = new BlockPos(c[0], Math.min(y, top - 1), c[1]);
                tryRip(level, manager, p, maxTier, fr);
                continue;
            }
            for (int d = 0; d <= maxDepth; d++) {
                BlockPos p = new BlockPos(c[0], top - 1 - d, c[1]);
                BlockState st = level.getBlockState(p);
                if (st.is(Blocks.GRASS_BLOCK) && intensity >= 3) {
                    if (random.nextFloat() < 0.5f) { manager.setBlock(level, p, Blocks.DIRT.defaultBlockState()); break; }
                }
                if (!tryRip(level, manager, p, maxTier, fr)) break;
            }
        }
    }

    private boolean tryRip(ServerLevel level, DisasterManager manager, BlockPos p, int maxTier, float fr) {
        BlockState st = level.getBlockState(p);
        if (st.isAir()) return true;
        int tier = DisasterUtil.resistanceTier(st);
        if (tier > maxTier) return false;
        // lighter blocks fly; most of the soil is shredded
        if (manager.canSpawnDebris() && random.nextFloat() < (tier <= 1 ? 0.55f : 0.25f)) {
            double dx = p.getX() + 0.5 - pos.x, dz = p.getZ() + 0.5 - pos.z;
            double dist = Math.sqrt(dx * dx + dz * dz) + 0.1;
            Vec3 v = new Vec3(-dz / dist * 0.6 + dx / dist * 0.05, 0.6 + random.nextFloat() * 0.5, dx / dist * 0.6 + dz / dist * 0.05);
            return manager.launchDebris(level, p, v) != null || level.getBlockState(p).isAir();
        }
        return manager.destroy(level, p, true);
    }

    @Override
    protected void saveExtra(net.minecraft.nbt.CompoundTag tag) { tag.putFloat("heading", heading); tag.putFloat("speed", speed); }

    @Override
    protected void loadExtra(net.minecraft.nbt.CompoundTag tag) { heading = tag.getFloat("heading"); speed = tag.getFloat("speed"); }
}
