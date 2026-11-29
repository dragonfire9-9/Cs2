package dev.brick.module.impl;

import dev.brick.module.Category;
import dev.brick.module.Module;
import dev.brick.module.ModuleManager;
import dev.brick.setting.Setting.*;
import dev.brick.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class VisualMods {
	private VisualMods() {}

	// ------------------------------------------------------------ ESP (entity outlines)
	public static class PlayerESP extends Module {
		final Num range = add(new Num("Range", 8, 256, 8, 128, " blocks"));
		final Bool friendsOnly = add(new Bool("Friends Only", false));

		public PlayerESP() { super("Player ESP", "Outlines players through walls", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null || mc.player == null) return;
			double r2 = range.value * range.value;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof Player pl) || e == mc.player) continue;
				boolean want = e.distanceToSqr(mc.player) <= r2 && (!friendsOnly.value || Friends.is(pl.getName().getString()));
				e.setGlowingTag(want);
			}
		}

		@Override public void onDisable() {
			Minecraft mc = mc();
			if (mc.level == null) return;
			for (Entity e : mc.level.entitiesForRendering()) if (e instanceof Player && e != mc.player) e.setGlowingTag(false);
		}
	}

	public static class TridentESP extends Module {
		public TridentESP() { super("Trident ESP", "Outlines thrown tridents", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null) return;
			for (Entity e : mc.level.entitiesForRendering()) if (e.getType() == EntityType.TRIDENT) e.setGlowingTag(true);
		}

		@Override public void onDisable() {
			Minecraft mc = mc();
			if (mc.level == null) return;
			for (Entity e : mc.level.entitiesForRendering()) if (e.getType() == EntityType.TRIDENT) e.setGlowingTag(false);
		}
	}

	// ------------------------------------------------------------ ESP (blocks, drawn as particles)
	public static class StorageESP extends Module {
		final Num chunks = add(new Num("Chunk Radius", 1, 12, 1, 6, ""));
		final Num max = add(new Num("Max Markers", 10, 200, 10, 80, ""));
		private List<BlockPos> found = new ArrayList<>(); private int t;

		public StorageESP() { super("Storage ESP", "Marks chests, barrels, shulkers and ender chests", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null) return;
			if (t++ % 20 == 0)
				found = BlockScanner.blockEntities(mc, chunks.i(), be -> be instanceof RandomizableContainerBlockEntity || be instanceof EnderChestBlockEntity);
			if (t % 4 == 0) { int i = 0; for (BlockPos p : found) { if (i++ >= max.i()) break;
				mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 1.1, p.getZ() + 0.5, 0, 0.02, 0); } }
		}

		@Override public String hudInfo() { return String.valueOf(found.size()); }
	}

	public static class BlockESP extends Module {
		final Mode block = add(new Mode("Block", "Diamond Ore", BlockSets.NAMES));
		final Num radius = add(new Num("Radius", 8, 48, 4, 24, " blocks"));
		final Num max = add(new Num("Max Markers", 10, 200, 10, 80, ""));
		private BlockScanner scanner; private String cur = ""; private int cr;

		public BlockESP() { super("Block ESP", "Marks a chosen block type nearby", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (scanner == null || !cur.equals(block.get()) || cr != radius.i()) {
				cur = block.get(); cr = radius.i(); scanner = new BlockScanner(BlockSets.byName(cur), cr, 24, 40);
			}
			scanner.tick(mc); scanner.mark(mc, ParticleTypes.END_ROD, max.i());
		}

		@Override public String hudInfo() { return scanner == null ? null : String.valueOf(scanner.results.size()); }
	}

	public static class SuspiciousESP extends Module {
		final Num radius = add(new Num("Radius", 8, 48, 4, 24, " blocks"));
		private BlockScanner scanner; private int cr;

		public SuspiciousESP() { super("Suspicious ESP", "Marks suspicious sand and gravel", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (scanner == null || cr != radius.i()) {
				cr = radius.i();
				scanner = new BlockScanner(s -> s.is(Blocks.SUSPICIOUS_SAND) || s.is(Blocks.SUSPICIOUS_GRAVEL), cr, 24, 40);
			}
			scanner.tick(mc); scanner.mark(mc, ParticleTypes.GLOW, 60);
		}
	}

	public static class KelpESP extends Module {
		private BlockScanner scanner;

		public KelpESP() { super("Kelp ESP", "Marks kelp nearby", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (scanner == null) scanner = new BlockScanner(s -> s.is(Blocks.KELP), 24, 16, 32);
			scanner.tick(mc); scanner.mark(mc, ParticleTypes.HAPPY_VILLAGER, 40);
		}
	}

	public static class LightDebug extends Module {
		final Num radius = add(new Num("Radius", 3, 12, 1, 7, " blocks"));
		private int t;

		public LightDebug() { super("Light Debug", "Marks dark spots where mobs can spawn", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null || mc.level == null || ++t % 6 != 0) return;
			int r = radius.i();
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int dy = -3; dy <= 3; dy++) {
				m.set(p.getBlockX() + dx, p.getBlockY() + dy, p.getBlockZ() + dz);
				if (!mc.level.getBlockState(m).isAir()) continue;
				BlockPos below = m.below();
				if (!mc.level.getBlockState(below).isFaceSturdy(mc.level, below, Direction.UP)) continue;
				if (mc.level.getBrightness(LightLayer.BLOCK, m) > 0 || mc.level.getBrightness(LightLayer.SKY, m) > 0) continue;
				mc.level.addParticle(ParticleTypes.SMOKE, m.getX() + 0.5, m.getY() + 0.1, m.getZ() + 0.5, 0, 0.01, 0);
			}
		}
	}

	// ------------------------------------------------------------ Swing Speed
	public static class SwingSpeed extends Module {
		final Num speed = add(new Num("Speed", 1, 4, 1, 2, "x"));

		public SwingSpeed() { super("Swing Speed", "Speeds up your swing animation", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p != null && p.swinging) p.swingTime += speed.i() - 1;
		}
	}

	// ------------------------------------------------------------ No Render / Weather
	public static class NoRender extends Module {
		final Bool weather = add(new Bool("No Weather", true));
		final Bool particles = add(new Bool("Minimal Particles", false));
		private ParticleStatus saved;

		public NoRender() { super("No Render", "Hides weather and reduces particles", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (weather.value && mc.level != null) { mc.level.setRainLevel(0f); mc.level.setThunderLevel(0f); }
			if (particles.value) {
				if (saved == null) saved = mc.options.particles().get();
				if (mc.options.particles().get() != ParticleStatus.MINIMAL) mc.options.particles().set(ParticleStatus.MINIMAL);
			} else restore(mc);
		}

		private void restore(Minecraft mc) { if (saved != null) { mc.options.particles().set(saved); saved = null; } }
		@Override public void onDisable() { restore(mc()); }
	}

	public static class WeatherModifier extends Module {
		final Mode mode = add(new Mode("Weather", "Clear", "Clear", "Rain", "Thunder"));

		public WeatherModifier() { super("Weather Modifier", "Forces client-side weather", Category.VISUALS); }

		@Override public void onTick(Minecraft mc) {
			if (mc.level == null) return;
			float rain = mode.get().equals("Clear") ? 0f : 1f, thunder = mode.get().equals("Thunder") ? 1f : 0f;
			mc.level.setRainLevel(rain); mc.level.setThunderLevel(thunder);
		}
	}

	// ------------------------------------------------------------ Chunk Checker (HUD)
	public static class ChunkChecker extends Module {
		public ChunkChecker() { super("Chunk Checker", "Shows info about the chunk you are standing in", Category.VISUALS); }

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			LocalPlayer p = mc().player;
			if (p == null || mc().level == null) return;
			int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
			int be = mc().level.getChunk(cx, cz).getBlockEntities().size();
			Fonts.draw(g, "Chunk " + cx + ", " + cz + "  \u2022  " + be + " block entities", 6, h - 36, 0xFFFFFFFF);
		}
	}

	// ------------------------------------------------------------ Target HUD
	public static class TargetHUD extends Module {
		private LivingEntity target; private long seen;

		public TargetHUD() { super("Target HUD", "Shows the target's name and health", Category.VISUALS); }

		@Override public void onAttack(Entity e) { if (e instanceof LivingEntity le) { target = le; seen = System.currentTimeMillis(); } }

		@Override public void onTick(Minecraft mc) {
			if (mc.hitResult instanceof EntityHitResult h && h.getEntity() instanceof LivingEntity le) { target = le; seen = System.currentTimeMillis(); }
			if (target != null && (!target.isAlive() || System.currentTimeMillis() - seen > 4000)) target = null;
		}

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			if (target == null) return;
			int bw = 120, x = w / 2 + 40, y = h / 2 + 30;
			Draw.glow(g, x, y, bw, 34, 8, Theme.c1(), 3, 0.5f);
			Draw.round(g, x, y, bw, 34, 8, 0xD0101018);
			Fonts.draw(g, Fonts.trim(target.getName().getString(), bw - 16), x + 8, y + 6, 0xFFFFFFFF);
			float f = Math.max(0f, Math.min(1f, target.getHealth() / target.getMaxHealth()));
			Draw.round(g, x + 8, y + 21, bw - 16, 5, 2.5f, 0xFF2C2C38);
			Draw.round(g, x + 8, y + 21, Math.max(3, (int) ((bw - 16) * f)), 5, 2.5f, Draw.lerp(0xFFE5484D, 0xFF46C46B, f));
		}
	}

	// ------------------------------------------------------------ HUD
	public static class Hud extends Module {
		final Bool watermark = add(new Bool("Watermark", true));
		final Bool coords = add(new Bool("Coordinates", true));
		final Bool fps = add(new Bool("FPS", true));
		final Bool list = add(new Bool("Module List", true));
		private int frames, shownFps; private long last = System.currentTimeMillis();

		public Hud() { super("HUD", "Watermark, coordinates, FPS and module list", Category.VISUALS); }

		private String label(Module m) { String i = m.hudInfo(); return i == null ? m.name : m.name + " " + i; }

		@Override public void renderHud(GuiGraphics g, int w, int h) {
			frames++;
			long now = System.currentTimeMillis();
			if (now - last >= 1000) { shownFps = frames; frames = 0; last = now; }
			LocalPlayer p = mc().player;
			if (watermark.value) {
				Draw.round(g, 4, 4, Fonts.width("Brick Client") + 36, 14, 7, 0xB0101018);
				Fonts.draw(g, "Brick Client", 10, 7, Theme.c1());
				int bx = 10 + Fonts.width("Brick Client") + 5;
				Fonts.draw(g, "BETA", bx, 7, 0xFFAAAAAA);
			}
			int by = h - 14;
			if (p != null && coords.value) { Fonts.draw(g, String.format("XYZ %d %d %d", p.getBlockX(), p.getBlockY(), p.getBlockZ()), 6, by, 0xFFFFFFFF); by -= 11; }
			if (fps.value) Fonts.draw(g, shownFps + " FPS", 6, by, 0xFFFFFFFF);
			if (list.value) {
				List<Module> on = new ArrayList<>();
				for (Module m : ModuleManager.ALL) if (m.enabled && m != this) on.add(m);
				on.sort(Comparator.comparingInt((Module m) -> -Fonts.width(label(m))));
				int y = 4, n = 0;
				for (Module m : on) {
					String s = label(m);
					int tw = Fonts.width(s);
					Draw.round(g, w - tw - 12, y, tw + 8, 12, 5, 0x90101018);
					Fonts.draw(g, s, w - tw - 8, y + 2, Draw.lerp(Theme.c1(), Theme.c2(), on.size() <= 1 ? 0 : n / (float) (on.size() - 1)));
					y += 13; n++;
				}
			}
		}
	}
}
