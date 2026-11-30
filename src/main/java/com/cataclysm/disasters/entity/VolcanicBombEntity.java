package com.cataclysm.disasters.entity;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.registry.ModEntities;
import com.cataclysm.disasters.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Molten tephra ejected from a volcano. Ignites and splatters magma where it lands. */
public class VolcanicBombEntity extends DisasterProjectile {
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(VolcanicBombEntity.class, EntityDataSerializers.FLOAT);

    public VolcanicBombEntity(EntityType<? extends VolcanicBombEntity> type, Level level) { super(type, level); maxLife = 600; }

    public VolcanicBombEntity(Level level, double x, double y, double z, float size) {
        this(ModEntities.VOLCANIC_BOMB, level);
        setPos(x, y, z);
        entityData.set(SIZE, size);
    }

    public float getSize() { return entityData.get(SIZE); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SIZE, 1f); }

    @Override
    protected double gravity() { return 0.045; }

    @Override
    protected void clientEffects() {
        level().addParticle(ModParticles.SMOKE, getX(), getY() + 0.3, getZ(), 0, 0.03, 0);
        if (random.nextBoolean()) level().addParticle(ParticleTypes.LAVA, getX(), getY(), getZ(), 0, 0, 0);
        if (random.nextBoolean()) level().addParticle(ModParticles.EMBER, getX(), getY(), getZ(), random.nextGaussian() * 0.05, 0.05, random.nextGaussian() * 0.05);
    }

    @Override
    protected void onImpact(ServerLevel level, Vec3 v) {
        float size = getSize();
        boolean destroy = DisasterConfig.get().blockDestruction;
        for (var e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.5 + size))) {
            e.hurt(damageSources().onFire(), 4 + size * 3);
            e.igniteForSeconds(4 + size * 2);
        }
        if (size >= 1.5f) level.explode(this, getX(), getY(), getZ(), 0.8f + size * 0.7f, destroy, destroy ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        else level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.2f, 1.4f);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 0.8f);
        level.sendParticles(ParticleTypes.LAVA, getX(), getY() + 0.3, getZ(), 12, 0.5, 0.3, 0.5, 0);
        level.sendParticles(ModParticles.SMOKE, getX(), getY() + 0.5, getZ(), 6, 0.6, 0.4, 0.6, 0.02);
        if (destroy) {
            BlockPos p = impactPos();
            for (int i = 0; i < 3 + size * 2; i++) {
                BlockPos q = p.offset(random.nextInt(3) - 1, random.nextInt(2) - 1, random.nextInt(3) - 1);
                var s = level.getBlockState(q);
                if (!s.isAir() && !s.hasBlockEntity() && s.getDestroySpeed(level, q) >= 0 && s.getDestroySpeed(level, q) < 10 && level.getBlockState(q.above()).isAir()) {
                    level.setBlock(q, random.nextInt(3) == 0 ? Blocks.MAGMA_BLOCK.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState(), Block.UPDATE_ALL);
                    if (random.nextInt(2) == 0) level.setBlock(q.above(), BaseFireBlock.getState(level, q.above()), Block.UPDATE_ALL);
                }
            }
        }
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); entityData.set(SIZE, tag.getFloat("size")); }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) { super.addAdditionalSaveData(tag); tag.putFloat("size", getSize()); }
}
