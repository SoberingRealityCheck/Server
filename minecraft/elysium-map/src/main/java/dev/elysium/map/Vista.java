package dev.elysium.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A square of distant land, 4096 blocks wide, as it is sketched from afar: 32 x 32 cells of 128 blocks, each with its
 * height, the share of it under water, its biome, and whether anyone has seen it. Cells are in the order z * 32 + x.
 */
public final class Vista {
	public static final int CELL = 128, SIDE = 32, WIDTH = CELL * SIDE, CELLS = SIDE * SIDE;
	/** The water share of a cell all under water. */
	public static final int FULL = 4;

	public final int x, z;
	/** Top of the ground or of the water over it, on average. */
	public final short[] height;
	public final byte[] water;
	/** An index into {@link #names} for each cell. */
	public final byte[] biome;
	public final String[] names;
	public final BitSet seen;

	public Vista(int x, int z, short[] height, byte[] water, byte[] biome, String[] names, BitSet seen) {
		this.x = x;
		this.z = z;
		this.height = height;
		this.water = water;
		this.biome = biome;
		this.names = names;
		this.seen = seen;
	}

	public static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	public long key() {
		return key(x, z);
	}

	/** Heights and biomes hardly change from cell to cell, so differences pack to about a third. */
	public byte[] pack() {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		Deflater deflater = new Deflater(6);
		try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater))) {
			out.writeByte(names.length);
			for (String name : names) out.writeUTF(name);
			short[] change = new short[CELLS];
			for (int i = 0; i < CELLS; i++) change[i] = (short) (height[i] - (i % SIDE > 0 ? height[i - 1] : i > 0 ? height[i - SIDE] : 0));
			for (short c : change) out.writeByte(c);
			for (short c : change) out.writeByte(c >> 8);
			out.write(water);
			out.write(biome);
			byte[] bits = seen.toByteArray();
			out.write(bits);
			out.write(new byte[CELLS / 8 - bits.length]);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		} finally {
			deflater.end();
		}
		return bytes.toByteArray();
	}

	public static Vista unpack(int x, int z, byte[] packed) throws IOException {
		try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(packed)))) {
			String[] names = new String[in.readUnsignedByte()];
			for (int i = 0; i < names.length; i++) names[i] = in.readUTF();
			byte[] low = in.readNBytes(CELLS), high = in.readNBytes(CELLS), water = in.readNBytes(CELLS), biome = in.readNBytes(CELLS), bits = in.readNBytes(CELLS / 8);
			if (bits.length < CELLS / 8) throw new IOException("a vista is cut short");
			short[] height = new short[CELLS];
			for (int i = 0; i < CELLS; i++) {
				height[i] = (short) ((high[i] << 8 | low[i] & 255) + (i % SIDE > 0 ? height[i - 1] : i > 0 ? height[i - SIDE] : 0));
				if ((biome[i] & 255) >= names.length) throw new IOException("a vista names no such biome");
			}
			return new Vista(x, z, height, water, biome, names, BitSet.valueOf(bits));
		}
	}

	/** How many seen cells each name has, after {@code naming}, and the sums of their cell positions in the world. */
	public Map<String, long[]> places(String[] naming) {
		Map<String, long[]> places = new LinkedHashMap<>();
		for (int i = seen.nextSetBit(0); i >= 0; i = seen.nextSetBit(i + 1)) {
			String name = naming[biome[i] & 255];
			if (name.isEmpty()) continue;
			long[] sum = places.computeIfAbsent(name, k -> new long[3]);
			sum[0]++;
			sum[1] += (long) x * SIDE + i % SIDE;
			sum[2] += (long) z * SIDE + i / SIDE;
		}
		return places;
	}
}
