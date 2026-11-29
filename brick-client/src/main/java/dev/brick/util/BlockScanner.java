package dev.brick.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Incremental scan of the already-loaded world around the player (budgeted per tick so it never stalls the game).
 * Results are shown with particles because this build has no world-render hook.
 */
public final class BlockScanner {
	private final Predicate<BlockState> test;
	public final int radius, yUp, yDown;
	private final List<BlockPos> working = new ArrayList<>();
	public List<BlockPos> results = new ArrayList<>();
	private int x, y, z, cx, cy, cz;
	private boolean running;
	private int markTimer;
	public static final int BUDGET = 40000;

	public BlockScanner(Predicate<BlockState> test, int radius, int yUp, int yDown) {
		this.test = test; this.radius = radius; this.yUp = yUp; this.yDown = yDown;
	}

	public void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) return;
		if (!running) {
			cx = mc.player.getBlockX(); cy = mc.player.getBlockY(); cz = mc.player.getBlockZ();
			x = -radius; y = -yDown; z = -radius; working.clear(); running = true;
		}
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int n = 0;
		while (n++ < BUDGET) {
			m.set(cx + x, cy + y, cz + z);
			if (mc.level.hasChunkAt(m) && !mc.level.isOutsideBuildHeight(m)) {
				if (test.test(mc.level.getBlockState(m)) && working.size() < 400) working.add(m.immutable());
			}
			if (++y > yUp) { y = -yDown; if (++z > radius) { z = -radius; if (++x > radius) { results = new ArrayList<>(working); running = false; return; } } }
		}
	}

	public BlockPos nearest(BlockPos from) {
		BlockPos best = null; double bd = Double.MAX_VALUE;
		for (BlockPos p : results) { double d = p.distSqr(from); if (d < bd) { bd = d; best = p; } }
		return best;
	}

	public void mark(Minecraft mc, ParticleOptions particle, int max) {
		if (mc.level == null || ++markTimer % 4 != 0) return;
		int i = 0;
		for (BlockPos p : results) {
			if (i++ >= max) break;
			mc.level.addParticle(particle, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 0, 0.03, 0);
		}
	}

	public void mark(Minecraft mc, int max) { mark(mc, ParticleTypes.END_ROD, max); }

	/** Positions of block entities matching the test, taken from chunks within 'chunks' of the player. */
	public static List<BlockPos> blockEntities(Minecraft mc, int chunks, Predicate<BlockEntity> test) {
		List<BlockPos> out = new ArrayList<>();
		if (mc.level == null || mc.player == null) return out;
		int pcx = mc.player.getBlockX() >> 4, pcz = mc.player.getBlockZ() >> 4;
		for (int dx = -chunks; dx <= chunks; dx++)
			for (int dz = -chunks; dz <= chunks; dz++) {
				if (!mc.level.getChunkSource().hasChunk(pcx + dx, pcz + dz)) continue;
				var ch = mc.level.getChunk(pcx + dx, pcz + dz);
				for (var e : ch.getBlockEntities().entrySet())
					if (test.test(e.getValue()) && out.size() < 500) out.add(e.getKey());
			}
		return out;
	}
}
