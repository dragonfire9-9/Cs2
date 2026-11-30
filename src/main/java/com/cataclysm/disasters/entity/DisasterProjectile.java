package com.cataclysm.disasters.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Shared ballistic physics for disaster projectiles: gravity, drag, collision detection, lifetime and chunk safety. */
public abstract class DisasterProjectile extends Entity {
    protected int life;
    protected int maxLife = 600;

    protected DisasterProjectile(EntityType<?> type, Level level) {
        super(type, level);
    }

    protected double gravity() { return 0.04; }
    protected double drag() { return 0.99; }

    @Override
    protected double getDefaultGravity() { return gravity(); }

    @Override
    public void tick() {
        super.tick();
        life++;
        Vec3 before = getDeltaMovement();
        if (!isNoGravity()) setDeltaMovement(before.add(0, -gravity(), 0));
        if (level().isClientSide) clientEffects();
        Vec3 v = getDeltaMovement();
        move(MoverType.SELF, v);
        boolean hit = horizontalCollision || verticalCollision || onGround() || isInWater() && v.y < -0.3;
        if (!level().isClientSide) {
            ServerLevel sl = (ServerLevel) level();
            if (!sl.hasChunkAt(blockPosition()) || life > maxLife || getY() < level().getMinBuildHeight() - 16) { discard(); return; }
            serverTick(sl);
            if (isRemoved()) return;
            if (hit && life > 1) { onImpact(sl, v); return; }
        }
        setDeltaMovement(getDeltaMovement().scale(drag()));
    }

    protected void serverTick(ServerLevel level) {}
    protected void clientEffects() {}
    protected abstract void onImpact(ServerLevel level, Vec3 impactVelocity);

    protected BlockPos impactPos() { return BlockPos.containing(getX(), getY() - 0.2, getZ()); }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) { return d < 256 * 256; }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) { life = tag.getInt("life"); }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) { tag.putInt("life", life); }
}
