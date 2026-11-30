package com.cataclysm.disasters.entity;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.registry.ModEntities;
import com.cataclysm.disasters.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A chunk of a destroyed block flung by wind, water, quakes or impacts. Hurts what it hits, then settles or shatters. */
public class DebrisEntity extends DisasterProjectile {
    private static final EntityDataAccessor<BlockState> STATE = SynchedEntityData.defineId(DebrisEntity.class, EntityDataSerializers.BLOCK_STATE);
    /** While held in a vortex the debris does not settle. */
    public int suspended;
    public final float spinX = (float) (Math.random() * 2 - 1), spinY = (float) (Math.random() * 2 - 1);

    public DebrisEntity(EntityType<? extends DebrisEntity> type, Level level) {
        super(type, level);
        maxLife = 900;
    }

    public DebrisEntity(Level level, double x, double y, double z, BlockState state) {
        this(ModEntities.DEBRIS, level);
        setPos(x, y, z);
        setBlockState(state);
    }

    public BlockState getBlockState() { return entityData.get(STATE); }
    public void setBlockState(BlockState s) { entityData.set(STATE, s); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(STATE, Blocks.OAK_PLANKS.defaultBlockState()); }

    @Override
    protected double drag() { return 0.985; }

    @Override
    protected void serverTick(ServerLevel level) {
        if (suspended > 0) suspended--;
        Vec3 v = getDeltaMovement();
        double speed = v.length();
        if (speed > 0.45 && tickCount % 2 == 0) {
            for (Entity e : level.getEntities(this, getBoundingBox().inflate(0.4), en -> en instanceof LivingEntity && en.isAlive())) {
                float dmg = (float) Math.min(12, speed * 5.5);
                if (e.hurt(damageSources().fallingBlock(this), dmg)) {
                    e.push(v.x * 0.4, 0.15, v.z * 0.4);
                    setDeltaMovement(v.scale(0.5));
                }
            }
        }
    }

    @Override
    protected void clientEffects() {
        if (getDeltaMovement().lengthSqr() > 0.3 && random.nextInt(3) == 0)
            level().addParticle(ModParticles.DUST, getX(), getY(), getZ(), 0, 0, 0);
    }

    @Override
    protected void onImpact(ServerLevel level, Vec3 v) {
        if (suspended > 0 && life < maxLife) { setDeltaMovement(v.multiply(0.6, -0.3, 0.6)); return; }
        BlockState s = getBlockState();
        BlockPos p = blockPosition();
        boolean place = DisasterConfig.get().blockDestruction && random.nextDouble() < DisasterConfig.get().debrisPlaceChance
                && level.getBlockState(p).canBeReplaced() && s.canSurvive(level, p) && v.length() < 1.4;
        if (place) {
            if (s.getBlock() instanceof FallingBlock || s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) s = Block.updateFromNeighbourShapes(s, level, p);
            level.setBlock(p, s, Block.UPDATE_ALL);
        } else {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), getX(), getY() + 0.3, getZ(), 18, 0.3, 0.3, 0.3, 0.1);
            if (v.length() > 0.8) level.playSound(null, getX(), getY(), getZ(), s.getSoundType().getBreakSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.8f + random.nextFloat() * 0.3f);
        }
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("state")) setBlockState(NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), tag.getCompound("state")));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("state", NbtUtils.writeBlockState(getBlockState()));
    }
}
