package dev.brick.util;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Tiny standalone NBT reader (gzip or raw). Compounds become Map, lists become List, arrays stay arrays. */
public final class Nbt {
	private Nbt() {}

	public static Object read(InputStream raw) throws IOException {
		PushbackInputStream pb = new PushbackInputStream(new BufferedInputStream(raw), 2);
		int a = pb.read(), b = pb.read();
		if (a < 0) throw new EOFException("empty file");
		if (b >= 0) pb.unread(b);
		pb.unread(a);
		InputStream src = (a == 0x1f && b == 0x8b) ? new GZIPInputStream(pb) : pb;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(src))) {
			int type = in.readUnsignedByte();
			if (type == 0) return null;
			in.readUTF();
			return payload(in, type);
		}
	}

	private static Object payload(DataInputStream in, int type) throws IOException {
		switch (type) {
			case 1: return in.readByte();
			case 2: return in.readShort();
			case 3: return in.readInt();
			case 4: return in.readLong();
			case 5: return in.readFloat();
			case 6: return in.readDouble();
			case 7: { byte[] r = new byte[in.readInt()]; in.readFully(r); return r; }
			case 8: return in.readUTF();
			case 9: {
				int t = in.readUnsignedByte(), n = in.readInt();
				List<Object> l = new ArrayList<>(Math.max(0, Math.min(n, 1 << 20)));
				for (int i = 0; i < n; i++) l.add(payload(in, t));
				return l;
			}
			case 10: {
				Map<String, Object> m = new LinkedHashMap<>();
				while (true) {
					int t = in.readUnsignedByte();
					if (t == 0) return m;
					String name = in.readUTF();
					m.put(name, payload(in, t));
				}
			}
			case 11: { int[] r = new int[in.readInt()]; for (int i = 0; i < r.length; i++) r[i] = in.readInt(); return r; }
			case 12: { long[] r = new long[in.readInt()]; for (int i = 0; i < r.length; i++) r[i] = in.readLong(); return r; }
			default: throw new IOException("bad tag " + type);
		}
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> map(Object o) { return o instanceof Map ? (Map<String, Object>) o : null; }
	@SuppressWarnings("unchecked")
	public static List<Object> list(Object o) { return o instanceof List ? (List<Object>) o : null; }
	public static int i(Object o) { return o instanceof Number n ? n.intValue() : 0; }
}
