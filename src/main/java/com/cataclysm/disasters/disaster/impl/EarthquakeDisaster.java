package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.registry.ModParticles;
import com.cataclysm.disasters.registry.ModSounds;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Foreshocks, a main shock and decaying aftershocks. Shaking cracks masonry, shatters glass, drops
 * unsupported blocks, collapses weak structures, opens fissures and can trigger landslides and tsunamis.
 */
public class EarthquakeDisaster extends Disaster {
    private final LongArrayList fissure = new LongArrayList();
    private int fissureCursor;
    private int fissuresMade;
    private boolean triggered;

    @Override
    protected int computeDuration() { return 20 * (16 + 9 * intensity); }

    @Override
    protected int fadeInTicks() { return 1; }

    @Override
    protected int fadeOutTicks() { return 1; }

    @Override
    public float radius() { return 24 + intensity * 18; }

    public float magnitude() { return 3.5f + intensity; }

    /** Ground motion envelope 0..1: foreshock, main shock, aftershock pulses. */
    public float shaking() {
        float p = progress();
        if (p < 0.15f) return 0.15f + 0.1f * Mth.sin(age * 0.7f);
        if (p < 0.6f) return 0.85f + 0.15f * Mth.sin(age * 1.3f);
        float decay = 1 - (p - 0.6f) / 0.4f;
        float pulse = Math.max(0, Mth.sin(age * 0.11f)) * 0.6f + 0.15f;
        return Mth.clamp(decay * pulse, 0, 1);
    }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        float shake = shaking();
        extra[0] = magnitude();
        extra[1] = shake;
        double r = radius();

        // ground acceleration on entities
        for (Entity e : level.getEntities((Entity) null, area(r, 30, 30), DisasterUtil::affects)) {
            if (!e.onGround()) continue;
            double d = DisasterUtil.horizontalDist(pos, e.getX(), e.getZ());
            if (d > r) continue;
            double k = shake * intensity * 0.022 * (1 - d / r * 0.6);
            DisasterUtil.push(e, new Vec3(random.nextGaussian() * k, Math.abs(random.nextGaussian()) * k * 0.6, random.nextGaussian() * k));
        }

        if (age % 30 == 0 && shake > 0.5f) {
            level.playSound(null, pos.x, pos.y, pos.z, ModSounds.STRUCTURE_CREAK, SoundSource.BLOCKS, 2f + intensity, 0.6f + random.nextFloat() * 0.3f);
        }

        // structural damage
        int attempts = (int) ((6 + intensity * 9) * shake);
        for (int i = 0; i < attempts && manager.hasBudget(); i++) {
            int[] c = randomColumnNearPlayers(level, r, 40);
            if (c == null) continue;
            int top = DisasterUtil.surfaceY(level, c[0], c[1], false);
            if (top == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(c[0], top - 1 - random.nextInt(10) + random.nextInt(4), c[1]);
            damage(level, manager, p, shake);
        }

        // ground particles
        if (age % 3 == 0) {
            int[] c = randomColumnNearPlayers(level, r, 24);
            if (c != null) {
                int top = DisasterUtil.surfaceY(level, c[0], c[1], true);
                if (top != Integer.MIN_VALUE) {
                    BlockState g = level.getBlockState(new BlockPos(c[0], top - 1, c[1]));
                    if (!g.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, g), c[0] + 0.5, top + 0.1, c[1] + 0.5, (int) (4 + 10 * shake), 2, 0.1, 2, 0.1);
                    level.sendParticles(ModParticles.DUST, c[0] + 0.5, top + 0.3, c[1] + 0.5, 2, 2, 0.2, 2, 0.01);
                }
            }
        }

        // fissures
        if (intensity >= 3 && shake > 0.7f) {
            if (fissureCursor >= fissure.size() && fissuresMade < intensity - 2) planFissure(level);
            for (int n = 0; n < 2 + intensity && fissureCursor < fissure.size() && manager.hasBudget(); n++) carve(level, manager, BlockPos.of(fissure.getLong(fissureCursor++)));
        }

        // cascading hazards
        if (!triggered && progress() > 0.55f) {
            triggered = true;
            var biome = level.getBiome(BlockPos.containing(pos));
            if (intensity >= 3 && (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL)) && random.nextFloat() < 0.35f)
                manager.spawn(level, DisasterType.LANDSLIDE, intensity - 1, pos, true);
            if (intensity >= 4 && natural && random.nextFloat() < 0.4f) {
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    int x = Mth.floor(pos.x + Math.cos(a) * 80), z = Mth.floor(pos.z + Math.sin(a) * 80);
                    if (DisasterUtil.loaded(level, x, z) && level.getBiome(new BlockPos(x, 62, z)).is(BiomeTags.IS_OCEAN)) {
                        Disaster t = manager.spawn(level, DisasterType.TSUNAMI, intensity - 1, pos, true);
                        if (t != null) com.cataclysm.disasters.network.ModNetwork.broadcastAlert(level, t);
                        break;
                    }
                }
            }
        }
    }

    private void damage(ServerLevel level, DisasterManager manager, BlockPos p, float shake) {
        BlockState s = level.getBlockState(p);
        if (s.isAir() || DisasterUtil.isProtected(level, p, s)) return;
        Block b = s.getBlock();
        if (s.getSoundType() == SoundType.GLASS && intensity >= 2) {
            level.playSound(null, p, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1f, 0.9f + random.nextFloat() * 0.2f);
            manager.destroy(level, p, true);
            return;
        }
        if (s.is(BlockTags.LEAVES) && random.nextFloat() < 0.3f) { manager.destroy(level, p, true); return; }
        BlockState cracked = crackedVariant(b);
        if (cracked != null && random.nextFloat() < 0.35f) { manager.setBlock(level, p, cracked); return; }
        // unsupported or slender blocks collapse
        int tier = DisasterUtil.resistanceTier(s);
        if (tier < 0 || tier >= Math.min(intensity, 4)) return;
        boolean unsupported = level.getBlockState(p.below()).isAir();
        int sides = 0;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) if (!level.getBlockState(p.relative(d)).isAir()) sides++;
        boolean slender = sides <= 1 && intensity >= 3;
        if ((unsupported || slender) && random.nextFloat() < 0.4f * shake && manager.consume()) {
            FallingBlockEntity fb = FallingBlockEntity.fall(level, p, s);
            fb.setHurtsEntities(1.5f, 20);
            fb.dropItem = false;
        }
    }

    private static BlockState crackedVariant(Block b) {
        if (b == Blocks.STONE) return Blocks.COBBLESTONE.defaultBlockState();
        if (b == Blocks.STONE_BRICKS) return Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
        if (b == Blocks.DEEPSLATE_BRICKS) return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
        if (b == Blocks.DEEPSLATE_TILES) return Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
        if (b == Blocks.POLISHED_BLACKSTONE_BRICKS) return Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        if (b == Blocks.NETHER_BRICKS) return Blocks.CRACKED_NETHER_BRICKS.defaultBlockState();
        if (b == Blocks.GRASS_BLOCK) return null;
        return null;
    }

    private void planFissure(ServerLevel level) {
        fissuresMade++;
        int[] c = randomColumnNearPlayers(level, radius() * 0.7, 30);
        if (c == null) c = randomInDisk(radius() * 0.5);
        double a = random.nextDouble() * Math.PI * 2;
        double x = c[0], z = c[1];
        int len = 12 + intensity * 7;
        int depth = 3 + intensity * 2;
        for (int i = 0; i < len; i++) {
            a += (random.nextDouble() - 0.5) * 0.5;
            x += Math.cos(a); z += Math.sin(a);
            int w = (i > 2 && i < len - 3 && intensity >= 4) ? 1 : 0;
            int d = (int) (depth * Math.sin(Math.PI * i / len)) + 1;
            for (int o = -w; o <= w; o++) fissure.add(new BlockPos(Mth.floor(x - Math.sin(a) * o), d, Mth.floor(z + Math.cos(a) * o)).asLong());
        }
    }

    private void carve(ServerLevel level, DisasterManager manager, BlockPos col) {
        int depth = col.getY();
        int top = DisasterUtil.surfaceY(level, col.getX(), col.getZ(), true);
        if (top == Integer.MIN_VALUE) return;
        for (int i = 1; i <= depth; i++) {
            BlockPos p = new BlockPos(col.getX(), top - i, col.getZ());
            BlockState s = level.getBlockState(p);
            if (DisasterUtil.resistanceTier(s) >= DisasterUtil.TIER_UNBREAKABLE || !s.getFluidState().isEmpty()) break;
            manager.setBlock(level, p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (intensity >= 5 && random.nextFloat() < 0.08f) manager.setBlock(level, new BlockPos(col.getX(), top - depth - 1, col.getZ()), Blocks.LAVA.defaultBlockState());
        level.sendParticles(ModParticles.DUST, col.getX() + 0.5, top, col.getZ() + 0.5, 6, 0.4, 0.3, 0.4, 0.02);
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        tag.put("fissure", new LongArrayTag(fissure.toLongArray())); tag.putInt("cursor", fissureCursor);
        tag.putInt("made", fissuresMade); tag.putBoolean("triggered", triggered);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        fissure.clear(); for (long l : tag.getLongArray("fissure")) fissure.add(l);
        fissureCursor = tag.getInt("cursor"); fissuresMade = tag.getInt("made"); triggered = tag.getBoolean("triggered");
    }
}
