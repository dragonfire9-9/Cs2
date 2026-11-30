package com.cataclysm.disasters.disaster;

import com.cataclysm.disasters.config.DisasterConfig;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

public final class DisasterUtil {
    private DisasterUtil() {}

    public static final int TIER_UNBREAKABLE = 99;

    /**
     * Structural resistance tier of a block against wind, water and shaking. 0 is flimsy (leaves, plants,
     * glass), 4 is natural stone. A disaster of intensity N can typically destroy tiers below N.
     */
    public static int resistanceTier(BlockState s) {
        if (s.isAir()) return -1;
        Block b = s.getBlock();
        float hardness = s.getBlock().defaultDestroyTime();
        if (hardness < 0 || hardness >= 30f || b == Blocks.OBSIDIAN || b == Blocks.CRYING_OBSIDIAN || b == Blocks.REINFORCED_DEEPSLATE) return TIER_UNBREAKABLE;
        if (!s.getFluidState().isEmpty() && s.getBlock() instanceof LiquidBlock) return TIER_UNBREAKABLE;
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.CROPS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.REPLACEABLE)
                || s.is(BlockTags.WOOL_CARPETS) || b instanceof TorchBlock || b instanceof BushBlock || b instanceof SugarCaneBlock
                || b instanceof IronBarsBlock && s.getSoundType() == net.minecraft.world.level.block.SoundType.GLASS
                || s.getSoundType() == net.minecraft.world.level.block.SoundType.GLASS || b instanceof SnowLayerBlock || b instanceof CactusBlock
                || b instanceof VineBlock || b instanceof BambooStalkBlock || b instanceof LanternBlock || b instanceof ButtonBlock)
            return 0;
        if (s.is(BlockTags.WOOL) || s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.DOORS)
                || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.BEDS) || b == Blocks.HAY_BLOCK || b == Blocks.PUMPKIN || b == Blocks.MELON
                || b == Blocks.FARMLAND || b == Blocks.DIRT_PATH || s.is(BlockTags.MINEABLE_WITH_AXE) || s.is(BlockTags.MINEABLE_WITH_HOE))
            return 1;
        if (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || b == Blocks.GRAVEL || b == Blocks.CLAY || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE)
                || s.is(BlockTags.MINEABLE_WITH_SHOVEL) || s.is(BlockTags.TERRACOTTA))
            return 2;
        if (hardness <= 2.5f && !s.is(BlockTags.BASE_STONE_OVERWORLD)) return 3; // cobble, bricks, concrete, sandstone...
        if (hardness <= 6f) return 4;
        return 5;
    }

    public static boolean isProtected(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)) return true;
        if (state.getBlock().defaultDestroyTime() < 0) return true;
        if (DisasterConfig.get().protectBlockEntities && state.hasBlockEntity()) return true;
        return false;
    }

    public static boolean isFlammable(BlockState s) {
        var e = FlammableBlockRegistry.getDefaultInstance().get(s.getBlock());
        return e != null && e.getBurnChance() > 0;
    }

    public static int burnChance(BlockState s) {
        var e = FlammableBlockRegistry.getDefaultInstance().get(s.getBlock());
        return e == null ? 0 : e.getBurnChance();
    }

    /** Y of the first air block above the motion-blocking surface (ignoring leaves when requested). */
    public static boolean loaded(ServerLevel level, int x, int z) {
        return level.hasChunk(x >> 4, z >> 4);
    }

    /** Surface height, or Integer.MIN_VALUE when the chunk is not loaded (never forces chunk loading). */
    public static int surfaceY(ServerLevel level, int x, int z, boolean ignoreLeaves) {
        if (!loaded(level, x, z)) return Integer.MIN_VALUE;
        return level.getHeight(ignoreLeaves ? Heightmap.Types.MOTION_BLOCKING_NO_LEAVES : Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    public static int groundY(ServerLevel level, int x, int z) {
        if (!loaded(level, x, z)) return Integer.MIN_VALUE;
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
    }

    public static boolean isWater(BlockState s) { return s.getFluidState().is(Fluids.WATER) || s.getFluidState().is(Fluids.FLOWING_WATER); }

    /** Whether the entity should be affected by environmental forces. */
    public static boolean affects(Entity e) {
        if (!e.isAlive() || e.isSpectator()) return false;
        if (e instanceof Player p && (p.isCreative() && p.getAbilities().flying)) return false;
        return !e.noPhysics;
    }

    public static void push(Entity e, Vec3 f) {
        if (!affects(e)) return;
        Vec3 v = e.getDeltaMovement().add(f);
        double max = 3.5;
        if (v.lengthSqr() > max * max) v = v.normalize().scale(max);
        e.setDeltaMovement(v);
        e.hasImpulse = true;
        if (e instanceof ServerPlayer sp) sp.hurtMarked = true;
        if (f.y > 0.02) e.resetFallDistance();
    }

    /** Fraction of exposure: 1 when the entity can see the sky, smaller under cover. */
    public static float exposure(ServerLevel level, Entity e) {
        BlockPos p = BlockPos.containing(e.getX(), e.getEyeY(), e.getZ());
        if (level.canSeeSky(p)) return 1f;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ());
        int cover = y - p.getY();
        return Mth.clamp(0.35f - cover * 0.05f, 0f, 0.35f);
    }

    public static double horizontalDist(Vec3 a, double x, double z) {
        double dx = a.x - x, dz = a.z - z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
