package com.cataclysm.disasters.entity;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.DisasterUtil;
import com.cataclysm.disasters.registry.ModEntities;
import com.cataclysm.disasters.registry.ModParticles;
import com.cataclysm.disasters.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A falling hailstone. Size (0.5 - 3) scales damage and what it can break. */
public class HailstoneEntity extends DisasterProjectile {
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(HailstoneEntity.class, EntityDataSerializers.FLOAT);

    public HailstoneEntity(EntityType<? extends HailstoneEntity> type, Level level) { super(type, level); maxLife = 300; }

    public HailstoneEntity(Level level, double x, double y, double z, float size) {
        this(ModEntities.HAILSTONE, level);
        setPos(x, y, z);
        entityData.set(SIZE, size);
    }

    public float getSize() { return entityData.get(SIZE); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SIZE, 1f); }

    @Override
    protected double gravity() { return 0.06; }

    @Override
    protected double drag() { return 0.985; }

    @Override
    protected void serverTick(ServerLevel level) {
        for (var e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.15))) {
            float size = getSize();
            e.hurt(damageSources().fallingStalactite(this), 0.5f + size * size * 1.2f);
            level.playSound(null, getX(), getY(), getZ(), ModSounds.HAIL, SoundSource.WEATHER, 0.6f, 1.2f);
            shatter(level);
            return;
        }
    }

    @Override
    protected void onImpact(ServerLevel level, Vec3 v) {
        float size = getSize();
        BlockPos p = impactPos();
        BlockState s = level.getBlockState(p);
        if (DisasterConfig.get().blockDestruction && !s.hasBlockEntity()) {
            boolean breakIt = s.is(BlockTags.CROPS) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.getBlock() == Blocks.SHORT_GRASS
                    || (size >= 1.5f && s.getSoundType() == SoundType.GLASS) || (size >= 2.4f && s.is(BlockTags.LEAVES));
            if (breakIt && s.getDestroySpeed(level, p) >= 0) {
                level.destroyBlock(p, false);
            } else if (s.is(Blocks.FARMLAND) && size >= 1) {
                level.setBlock(p, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            }
            // glass may also be the block we fell beside
            BlockPos below = blockPosition();
            BlockState b = level.getBlockState(below);
            if (size >= 1.5f && b.getSoundType() == SoundType.GLASS && !b.hasBlockEntity()) level.destroyBlock(below, false);
        }
        if (random.nextInt(4) == 0) level.playSound(null, getX(), getY(), getZ(), ModSounds.HAIL, SoundSource.WEATHER, 0.5f + size * 0.3f, 1.4f - size * 0.15f);
        if (v.y < -0.6 && size < 2 && random.nextInt(3) == 0 && !DisasterUtil.isWater(level.getBlockState(blockPosition()))) {
            setDeltaMovement(v.x * 0.4, -v.y * 0.25, v.z * 0.4); // bounce once
            life = maxLife - 20;
            return;
        }
        shatter(level);
    }

    private void shatter(ServerLevel level) {
        level.sendParticles(ModParticles.HAIL, getX(), getY() + 0.1, getZ(), 4, 0.1, 0.05, 0.1, 0.12);
        if (getSize() > 2) level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_HIT, SoundSource.WEATHER, 0.4f, 1.6f);
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); entityData.set(SIZE, tag.getFloat("size")); }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) { super.addAdditionalSaveData(tag); tag.putFloat("size", getSize()); }
}
