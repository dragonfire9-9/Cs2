package dev.brick.util;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Loads Sponge .schem (v2/v3), vanilla structure .nbt and Litematica .litematic files into a flat block list. */
public final class Schematic {
	public record Entry(int x, int y, int z, BlockState state) {}

	public final List<Entry> blocks = new ArrayList<>();
	public int sx, sy, sz;
	public String name = "";

	public static Schematic load(Path path) throws Exception {
		String n = path.getFileName().toString().toLowerCase(Locale.ROOT);
		Map<String, Object> root;
		try (var in = Files.newInputStream(path)) { root = Nbt.map(Nbt.read(in)); }
		if (root == null) throw new IllegalStateException("not an NBT file");
		Schematic s = new Schematic();
		s.name = path.getFileName().toString();
		if (n.endsWith(".litematic")) s.parseLitematic(root);
		else if (n.endsWith(".schem")) s.parseSponge(root);
		else s.parseStructure(root);
		s.blocks.sort(Comparator.<Entry>comparingInt(Entry::y).thenComparingInt(Entry::z).thenComparingInt(Entry::x));
		return s;
	}

	// ------------------------------------------------------------ block state text -> BlockState
	private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String v) {
		return p.getValue(v).map(x -> s.setValue(p, x)).orElse(s);
	}

	static BlockState state(String name, Map<String, String> props) {
		Identifier id = Identifier.tryParse(name);
		Block b = id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getOptional(id).orElse(Blocks.AIR);
		BlockState st = b.defaultBlockState();
		if (props != null) for (var e : props.entrySet()) {
			Property<?> p = b.getStateDefinition().getProperty(e.getKey());
			if (p != null) st = with(st, p, e.getValue());
		}
		return st;
	}

	static BlockState parseString(String full) {
		int br = full.indexOf('[');
		if (br < 0) return state(full, null);
		Map<String, String> props = new LinkedHashMap<>();
		String body = full.substring(br + 1, full.length() - 1);
		for (String kv : body.split(",")) { int eq = kv.indexOf('='); if (eq > 0) props.put(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim()); }
		return state(full.substring(0, br), props);
	}

	private static BlockState fromPaletteTag(Map<String, Object> tag) {
		Map<String, String> props = new LinkedHashMap<>();
		Map<String, Object> pr = Nbt.map(tag.get("Properties"));
		if (pr != null) for (var e : pr.entrySet()) props.put(e.getKey(), String.valueOf(e.getValue()));
		return state(String.valueOf(tag.get("Name")), props);
	}

	// ------------------------------------------------------------ formats
	private void parseSponge(Map<String, Object> root) {
		Map<String, Object> s = root.containsKey("Schematic") ? Nbt.map(root.get("Schematic")) : root;
		Map<String, Object> bl = s.containsKey("Blocks") ? Nbt.map(s.get("Blocks")) : s;
		sx = Nbt.i(s.get("Width")); sy = Nbt.i(s.get("Height")); sz = Nbt.i(s.get("Length"));
		Map<String, Object> pal = Nbt.map(bl.get("Palette"));
		byte[] data = (byte[]) (bl.containsKey("Data") ? bl.get("Data") : bl.get("BlockData"));
		if (pal == null || data == null) throw new IllegalStateException("missing palette or block data");
		int max = 0;
		for (Object v : pal.values()) max = Math.max(max, Nbt.i(v));
		BlockState[] byId = new BlockState[max + 1];
		for (var e : pal.entrySet()) byId[Nbt.i(e.getValue())] = parseString(e.getKey());
		int idx = 0, pos = 0;
		while (pos < data.length && idx < sx * sy * sz) {
			int val = 0, shift = 0, b;
			do { b = data[pos++]; val |= (b & 0x7F) << shift; shift += 7; } while ((b & 0x80) != 0 && pos < data.length);
			BlockState st = val < byId.length ? byId[val] : null;
			if (st != null && !st.isAir()) {
				int x = idx % sx, z = (idx / sx) % sz, y = idx / (sx * sz);
				blocks.add(new Entry(x, y, z, st));
			}
			idx++;
		}
	}

	private void parseStructure(Map<String, Object> root) {
		List<Object> size = Nbt.list(root.get("size"));
		sx = Nbt.i(size.get(0)); sy = Nbt.i(size.get(1)); sz = Nbt.i(size.get(2));
		List<BlockState> pal = new ArrayList<>();
		for (Object o : Nbt.list(root.get("palette"))) pal.add(fromPaletteTag(Nbt.map(o)));
		for (Object o : Nbt.list(root.get("blocks"))) {
			Map<String, Object> b = Nbt.map(o);
			List<Object> p = Nbt.list(b.get("pos"));
			BlockState st = pal.get(Nbt.i(b.get("state")));
			if (!st.isAir()) blocks.add(new Entry(Nbt.i(p.get(0)), Nbt.i(p.get(1)), Nbt.i(p.get(2)), st));
		}
	}

	private void parseLitematic(Map<String, Object> root) {
		Map<String, Object> regions = Nbt.map(root.get("Regions"));
		if (regions == null) throw new IllegalStateException("no regions");
		List<Entry> all = new ArrayList<>();
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (Object ro : regions.values()) {
			Map<String, Object> r = Nbt.map(ro);
			Map<String, Object> size = Nbt.map(r.get("Size")), pos = Nbt.map(r.get("Position"));
			int rx = Nbt.i(size.get("x")), ry = Nbt.i(size.get("y")), rz = Nbt.i(size.get("z"));
			int ax = Math.abs(rx), ay = Math.abs(ry), az = Math.abs(rz);
			int ox = Nbt.i(pos.get("x")) + (rx < 0 ? rx + 1 : 0), oy = Nbt.i(pos.get("y")) + (ry < 0 ? ry + 1 : 0), oz = Nbt.i(pos.get("z")) + (rz < 0 ? rz + 1 : 0);
			List<BlockState> pal = new ArrayList<>();
			for (Object o : Nbt.list(r.get("BlockStatePalette"))) pal.add(fromPaletteTag(Nbt.map(o)));
			long[] arr = (long[]) r.get("BlockStates");
			int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(pal.size() - 1));
			long mask = (1L << bits) - 1;
			for (int y = 0; y < ay; y++) for (int z = 0; z < az; z++) for (int x = 0; x < ax; x++) {
				long i = ((long) y * az + z) * ax + x;
				long start = i * bits;
				int sl = (int) (start >>> 6), el = (int) (((i + 1) * bits - 1) >>> 6), off = (int) (start & 63);
				long v = sl == el ? (arr[sl] >>> off) & mask : ((arr[sl] >>> off) | (arr[el] << (64 - off))) & mask;
				if (v >= pal.size()) continue;
				BlockState st = pal.get((int) v);
				if (st.isAir()) continue;
				int wx = ox + x, wy = oy + y, wz = oz + z;
				all.add(new Entry(wx, wy, wz, st));
				minX = Math.min(minX, wx); minY = Math.min(minY, wy); minZ = Math.min(minZ, wz);
				maxX = Math.max(maxX, wx); maxY = Math.max(maxY, wy); maxZ = Math.max(maxZ, wz);
			}
		}
		if (all.isEmpty()) return;
		for (Entry e : all) blocks.add(new Entry(e.x() - minX, e.y() - minY, e.z() - minZ, e.state()));
		sx = maxX - minX + 1; sy = maxY - minY + 1; sz = maxZ - minZ + 1;
	}
}
