package com.cataclysm.disasters.entity;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.registry.ModEntities;
import com.cataclysm.disasters.registry.ModParticles;
import com.cataclysm.disasters.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A meteoroid entering the atmosphere. Small ones may burn up; the rest explode on impact and leave a scorched crater. */
public class MeteorEntity extends DisasterProjectile {
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(MeteorEntity.class, EntityDataSerializers.FLOAT);
    private double burnoutY = Double.NEGATIVE_INFINITY;
    private boolean whooshed;

    public MeteorEntity(EntityType<? extends MeteorEntity> type, Level level) {
        super(type, level);
        maxLife = 1200;
    }

    public MeteorEntity(Level level, double x, double y, double z, float size) {
        this(ModEntities.METEOR, level);
        setPos(x, y, z);
        setSize(size);
    }

    public float getSize() { return entityData.get(SIZE); }
    public void setSize(float s) { entityData.set(SIZE, s); }
    public void setBurnoutY(double y) { burnoutY = y; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SIZE, 1f); }

    @Override
    protected double gravity() { return 0.025; }

    @Override
    protected double drag() { return 0.999; }

    @Override
    public boolean isOnFire() { return false; }

    @Override
    protected void serverTick(ServerLevel level) {
        if (getY() < burnoutY) {
            level.sendParticles(ParticleTypes.FLASH, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
            level.sendParticles(ModParticles.EMBER, getX(), getY(), getZ(), 30, 1.5, 1.5, 1.5, 0.15);
            discard();
            return;
        }
        if (!whooshed) {
            var p = level.getNearestPlayer(this, 96);
            if (p != null) {
                whooshed = true;
                level.playSound(null, getX(), getY(), getZ(), ModSounds.METEOR_WHOOSH, SoundSource.HOSTILE, 4f + getSize(), 0.7f + random.nextFloat() * 0.2f);
            }
        }
    }

    @Override
    protected void clientEffects() {
        float s = getSize();
        Vec3 v = getDeltaMovement();
        int n = 1 + (int) (s * 1.5f);
        for (int i = 0; i < n; i++) {
            double t = random.nextDouble();
            double x = getX() - v.x * t, y = getY() + s * 0.4 - v.y * t, z = getZ() - v.z * t;
            // incandescent head, sparks, and a thin smoke wake (kept sparse so the sky stays readable)
            level().addParticle(ModParticles.FIRE_TONGUE, x + random.nextGaussian() * 0.15 * s, y + random.nextGaussian() * 0.15 * s, z + random.nextGaussian() * 0.15 * s, 0, 0, 0);
            if (random.nextInt(2) == 0) level().addParticle(ModParticles.EMBER, x, y, z, random.nextGaussian() * 0.1, random.nextGaussian() * 0.1, random.nextGaussian() * 0.1);
        }
        if (random.nextFloat() < 0.25f + s * 0.05f)
            level().addParticle(ModParticles.SMOKE, getX() - v.x * 2, getY() - v.y * 2, getZ() - v.z * 2, v.x * -0.03, 0.01, v.z * -0.03);
    }

    @Override
    protected void onImpact(ServerLevel level, Vec3 v) {
        float size = getSize();
        boolean destroy = DisasterConfig.get().blockDestruction;
        float power = 1.2f + size * 1.35f;
        level.explode(this, getX(), getY(), getZ(), power, destroy, destroy ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        level.playSound(null, getX(), getY(), getZ(), ModSounds.METEOR_IMPACT, SoundSource.HOSTILE, 6f + size * 2f, 0.6f + random.nextFloat() * 0.2f);
        level.sendParticles(ModParticles.SHOCKWAVE, getX(), getY() + 0.5, getZ(), 1, 0, 0, 0, size);
        level.sendParticles(ModParticles.SMOKE, getX(), getY() + 1, getZ(), (int) (20 + size * 15), size, size, size, 0.08);
        level.sendParticles(ModParticles.EMBER, getX(), getY() + 1, getZ(), (int) (30 + size * 20), size, size * 0.5, size, 0.35);
        if (destroy) scorchCrater(level, size);
        discard();
    }

    private void scorchCrater(ServerLevel level, float size) {
        int r = Mth.ceil(power(size));
        BlockPos c = blockPosition();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int dy = -r; dy <= 2; dy++) {
            double d2 = dx * dx + dz * dz + dy * dy;
            if (d2 > r * r || random.nextFloat() > 0.6f) continue;
            BlockPos p = c.offset(dx, dy, dz);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, p) < 0 || !level.getBlockState(p.above()).isAir()) {
                if (s.isAir() && !level.getBlockState(p.below()).isAir() && random.nextInt(5) == 0) level.setBlock(p, BaseFireBlock.getState(level, p), Block.UPDATE_ALL);
                continue;
            }
            float roll = random.nextFloat();
            BlockState rep = roll < 0.18f ? Blocks.MAGMA_BLOCK.defaultBlockState() : roll < 0.45f ? Blocks.BLACKSTONE.defaultBlockState()
                    : roll < 0.6f ? Blocks.BASALT.defaultBlockState() : roll < 0.68f ? Blocks.OBSIDIAN.defaultBlockState() : roll < 0.9f ? Blocks.NETHERRACK.defaultBlockState() : Blocks.COAL_BLOCK.defaultBlockState();
            if (size >= 4 && d2 < 2 && random.nextInt(3) == 0) rep = random.nextInt(4) == 0 ? Blocks.ANCIENT_DEBRIS.defaultBlockState() : Blocks.RAW_IRON_BLOCK.defaultBlockState();
            level.setBlock(p, rep, Block.UPDATE_ALL);
        }
    }

    private static float power(float size) { return 1.5f + size * 1.1f; }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); setSize(tag.getFloat("size")); }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) { super.addAdditionalSaveData(tag); tag.putFloat("size", getSize()); }
}
