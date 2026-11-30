package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.entity.VolcanicBombEntity;
import com.cataclysm.disasters.registry.ModParticles;
import com.cataclysm.disasters.registry.ModSounds;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A volcano that physically rises out of the terrain, then erupts: lava fountains, ballistic bombs, lava
 * flows down the flanks, ash fall and (at VEI 5) a pyroclastic flow. Flows cool to basalt afterwards.
 */
public class VolcanoDisaster extends Disaster {
    public static final int RUMBLE = 0, BUILD = 1, ERUPT = 2, WANE = 3;
    private final WaterLedger lava = new WaterLedger();
    private int phase;
    private int phaseTicks;
    private int layer;
    private IntArrayList columns;
    private int cursor;
    private int baseY;
    private float pyroRadius;
    private boolean pyroDone;

    @Override
    protected int computeDuration() { return 20 * (15 + 75 + 60 + 30 * intensity + 25); }

    @Override
    protected int fadeInTicks() { return 1; }

    @Override
    protected int fadeOutTicks() { return 300; }

    public int coneHeight() { return 10 + intensity * 5; }
    public float baseRadius() { return coneHeight() * 1.35f; }
    public float craterRadius() { return 2 + intensity * 0.7f; }
    public int ventY() { return baseY + coneHeight(); }

    @Override
    public float radius() { return baseRadius() * 2 + 20; }

    @Override
    public int desiredWeather() { return intensity >= 4 ? 2 : 0; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) {
        baseY = Mth.floor(pos.y);
        int lowest = Integer.MAX_VALUE;
        for (int i = 0; i < 24; i++) {
            int[] c = randomInDisk(baseRadius() * 0.5);
            int y = DisasterUtil.surfaceY(level, c[0], c[1], true);
            if (y != Integer.MIN_VALUE) lowest = Math.min(lowest, y);
        }
        if (lowest != Integer.MAX_VALUE) baseY = lowest;
        pos = new Vec3(pos.x, baseY, pos.z);
    }

    private void buildColumns() {
        columns = new IntArrayList();
        int r = Mth.ceil(baseRadius());
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (dx * dx + dz * dz <= r * r) columns.add((dx + 512) << 10 | (dz + 512));
    }

    /** Cone profile with crater, including a deterministic roughness so flanks look natural. */
    private int targetTop(int dx, int dz) {
        double d = Math.sqrt(dx * dx + dz * dz);
        double cr = craterRadius();
        double noise = Math.sin(dx * 0.7 + dz * 0.3) * 0.8 + Math.cos(dz * 0.55 - dx * 0.25) * 0.8;
        if (d < cr) return ventY() - 3 + (int) (d / cr * 2);
        double t = (d - cr) / (baseRadius() - cr);
        return baseY + (int) Math.round(coneHeight() * Math.pow(Math.max(0, 1 - t), 1.25) + noise * (1 - t));
    }

    private BlockState material(int dx, int dz, int y) {
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d < craterRadius() + 0.5) return Blocks.MAGMA_BLOCK.defaultBlockState();
        long h = (long) (dx * 3129871) ^ (long) dz * 116129781L ^ y * 49L;
        int r = (int) ((h ^ (h >>> 13)) & 15);
        if (y > ventY() - 4) return r < 6 ? Blocks.BLACKSTONE.defaultBlockState() : r < 12 ? Blocks.BASALT.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
        return r < 5 ? Blocks.TUFF.defaultBlockState() : r < 9 ? Blocks.BASALT.defaultBlockState() : r < 12 ? Blocks.BLACKSTONE.defaultBlockState() : r < 14 ? Blocks.ANDESITE.defaultBlockState() : Blocks.SMOOTH_BASALT.defaultBlockState();
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        phaseTicks++;
        extra[0] = phase;
        extra[1] = ventY();
        extra[2] = pyroRadius;
        switch (phase) {
            case RUMBLE -> {
                extra[3] = 0.15f;
                if (phaseTicks % 40 == 0) level.playSound(null, pos.x, pos.y, pos.z, ModSounds.VOLCANO_RUMBLE, SoundSource.BLOCKS, 4f + intensity, 0.7f);
                level.sendParticles(ModParticles.SMOKE, pos.x, pos.y + 1, pos.z, 2, 1.5, 0.5, 1.5, 0.02);
                if (phaseTicks > 20 * 15) next();
            }
            case BUILD -> {
                extra[3] = 0.3f;
                if (columns == null) buildColumns();
                boolean grew = growCone(level, manager);
                if (phaseTicks % 30 == 0) level.playSound(null, pos.x, pos.y, pos.z, ModSounds.VOLCANO_RUMBLE, SoundSource.BLOCKS, 5f + intensity, 0.6f);
                if ((!grew && layer > coneHeight() + 1) || phaseTicks > 20 * 75) next();
            }
            case ERUPT -> erupt(level, manager);
            default -> {
                extra[3] = Math.max(0, 0.6f - phaseTicks / 400f);
                if (random.nextInt(4) == 0) level.sendParticles(ModParticles.SMOKE, pos.x, ventY() + 1, pos.z, 3, 1, 1, 1, 0.05);
            }
        }
        // shaking around the edifice while it is active
        if (phase <= ERUPT && age % 3 == 0) {
            for (Entity e : level.getEntities((Entity) null, area(baseRadius() * 1.5, 10, 60), en -> en.onGround() && DisasterUtil.affects(en))) {
                double k = 0.02 * intensity * (phase == ERUPT ? 1 : 0.5);
                DisasterUtil.push(e, new Vec3(random.nextGaussian() * k, 0.01, random.nextGaussian() * k));
            }
        }
    }

    private void next() { phase++; phaseTicks = 0; }

    private boolean growCone(ServerLevel level, DisasterManager manager) {
        if (cursor == 0) layer++;
        int cx = Mth.floor(pos.x), cz = Mth.floor(pos.z);
        boolean any = false;
        int checks = 0;
        while (checks++ < 900 && manager.hasBudget()) {
            int packed = columns.getInt(cursor);
            cursor++;
            int dx = (packed >> 10) - 512, dz = (packed & 1023) - 512;
            int x = cx + dx, z = cz + dz;
            int target = Math.min(targetTop(dx, dz), baseY + layer);
            if (DisasterUtil.loaded(level, x, z)) {
                int start = baseY - 2;
                for (int y = start; y <= target; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    BlockState m = material(dx, dz, y);
                    if (s == m) continue;
                    if (s.isAir() || s.canBeReplaced() || DisasterUtil.resistanceTier(s) < DisasterUtil.TIER_UNBREAKABLE) {
                        if (manager.setBlock(level, p, m, Block.UPDATE_CLIENTS)) any = true;
                    }
                }
                // anything above the new surface (trees, snow) is consumed
                BlockPos above = new BlockPos(x, target + 1, z);
                BlockState a = level.getBlockState(above);
                if ((a.is(BlockTags.LEAVES) || a.is(BlockTags.LOGS) || a.canBeReplaced()) && !a.isAir() && !DisasterUtil.isWater(a)) manager.destroy(level, above, false);
            }
            if (cursor >= columns.size()) { cursor = 0; break; }
        }
        if (layer >= coneHeight() - 3 && intensity >= 2) {
            // crater lava lake
            int r = Mth.floor(craterRadius() - 0.5f);
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                BlockPos p = new BlockPos(cx + dx, targetTop(dx, dz) + 1, cz + dz);
                if (level.getBlockState(p).isAir()) lava.place(level, manager, p, Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return any;
    }

    private void erupt(ServerLevel level, DisasterManager manager) {
        int eruptTicks = 20 * (60 + 30 * intensity);
        float t = phaseTicks / (float) eruptTicks;
        float power = Mth.clamp(Mth.sin(t * Mth.PI) * 1.3f, 0.2f, 1f);
        extra[3] = power;
        double vx = pos.x, vy = ventY() + 1, vz = pos.z;
        if (phaseTicks == 1 || random.nextFloat() < 0.012f * intensity) {
            level.playSound(null, vx, vy, vz, ModSounds.VOLCANO_ERUPT, SoundSource.BLOCKS, 8f + intensity * 3, 0.5f + random.nextFloat() * 0.2f);
            level.sendParticles(ModParticles.SHOCKWAVE, vx, vy, vz, 1, 0, 0, 0, intensity * 1.5);
        }
        // ballistic bombs
        float rate = 0.12f * intensity * power;
        while (rate > 0) {
            if (random.nextFloat() < rate) {
                double a = random.nextDouble() * Math.PI * 2;
                double h = 0.15 + random.nextDouble() * 0.35 * (0.6 + intensity * 0.3);
                var bomb = new VolcanicBombEntity(level, vx, vy + 1, vz, 0.5f + random.nextFloat() * intensity * 0.45f);
                bomb.setDeltaMovement(Math.cos(a) * h, 0.9 + random.nextDouble() * 0.5 + intensity * 0.12, Math.sin(a) * h);
                level.addFreshEntity(bomb);
            }
            rate -= 1;
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, vx, vy, vz, 2 + intensity, craterRadius() * 0.4, 0.5, craterRadius() * 0.4, 0);
        // lava effusion from the crater rim down the flanks
        int maxSources = 4 + intensity * 4;
        if (lava.size() < maxSources + 40 && phaseTicks % Math.max(8, 60 / intensity) == 0) {
            double a = random.nextDouble() * Math.PI * 2;
            int dx = (int) Math.round(Math.cos(a) * (craterRadius() + 1)), dz = (int) Math.round(Math.sin(a) * (craterRadius() + 1));
            BlockPos p = new BlockPos(Mth.floor(vx) + dx, targetTop(dx, dz) + 1, Mth.floor(vz) + dz);
            if (level.getBlockState(p).isAir()) lava.place(level, manager, p, Blocks.LAVA.defaultBlockState(), Block.UPDATE_ALL);
        }
        // ash fall hurts exposed creatures at high VEI
        if (intensity >= 4 && age % 40 == 0) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area(radius(), 20, 80))) {
                if (DisasterUtil.exposure(level, e) > 0.5f && DisasterUtil.horizontalDist(pos, e.getX(), e.getZ()) < radius()) e.hurt(level.damageSources().inFire(), 1f);
            }
        }
        // pyroclastic flow (VEI 5)
        if (intensity >= 5 && t > 0.45f && !pyroDone) {
            pyroRadius += 0.55f;
            float rr = pyroRadius;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area(rr + 2, 10, 30))) {
                double d = DisasterUtil.horizontalDist(pos, e.getX(), e.getZ());
                if (Math.abs(d - rr) < 3) { e.hurt(level.damageSources().inFire(), 8f); e.igniteForSeconds(10); DisasterUtil.push(e, new Vec3((e.getX() - pos.x) / d * 0.8, 0.3, (e.getZ() - pos.z) / d * 0.8)); }
            }
            for (int i = 0; i < 30 && manager.hasBudget(); i++) {
                double a = random.nextDouble() * Math.PI * 2;
                int x = Mth.floor(pos.x + Math.cos(a) * rr), z = Mth.floor(pos.z + Math.sin(a) * rr);
                int top = DisasterUtil.surfaceY(level, x, z, false);
                if (top == Integer.MIN_VALUE) continue;
                BlockPos p = new BlockPos(x, top - 1, z);
                BlockState s = level.getBlockState(p);
                if (s.is(BlockTags.LEAVES) || DisasterUtil.resistanceTier(s) == 0) manager.destroy(level, p, false);
                else if (s.is(Blocks.GRASS_BLOCK)) manager.setBlock(level, p, Blocks.COARSE_DIRT.defaultBlockState());
                if (DisasterUtil.isFlammable(level.getBlockState(p)) || random.nextInt(4) == 0) {
                    BlockPos f = new BlockPos(x, top, z);
                    if (level.getBlockState(f).isAir()) manager.setBlock(level, f, BaseFireBlock.getState(level, f));
                }
            }
            if (pyroRadius > baseRadius() * 2.4f) pyroDone = true;
        }
        if (phaseTicks >= eruptTicks) next();
    }

    @Override
    protected boolean tickEnding(ServerLevel level, DisasterManager manager) {
        // lava cools into basalt and obsidian
        return lava.convertAll(level, manager, 60, p -> level.getBlockState(p).getFluidState().isSource()
                ? (random.nextInt(3) == 0 ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.BASALT.defaultBlockState())
                : Blocks.AIR.defaultBlockState());
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        lava.save(tag, "lava");
        tag.putInt("phase", phase); tag.putInt("phaseTicks", phaseTicks); tag.putInt("layer", layer); tag.putInt("cursor", cursor);
        tag.putInt("baseY", baseY); tag.putFloat("pyro", pyroRadius); tag.putBoolean("pyroDone", pyroDone);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        lava.load(tag, "lava");
        phase = tag.getInt("phase"); phaseTicks = tag.getInt("phaseTicks"); layer = tag.getInt("layer"); cursor = tag.getInt("cursor");
        baseY = tag.getInt("baseY"); pyroRadius = tag.getFloat("pyro"); pyroDone = tag.getBoolean("pyroDone");
    }
}
