package dev.elysium.map;

import folk.sisby.surveyor.Surveyor;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;

/**
 * Sketches onto the map what a player can see from where they stand, out to {@code sightRadius} kilometres, in cells of
 * 128 blocks ({@link Vista}). {@link FarSurvey} draws the closest 800 m finely, but at one block to the metre a mountain
 * stands in view from fifty times as far. Heights come from the generator's far levels, the data the far view is drawn
 * from, so nothing is generated and nothing downloaded that the player's game would not ask for anyway.
 *
 * <p>Only in a cubic overworld. What one player sees, all see. Everything here runs on the server thread, except the
 * reading of land and the sightlines, which are one low-priority thread's.
 */
public final class VistaSurvey {
	/** The far level read: 64-block voxels. Finer than a cell, so a cell is the mean of 2 x 2. */
	private static final int LEVEL = 6;
	/** Everything this near is sketched, seen or not: nobody walks through a wood without an idea of the next valley. */
	private static final int NEAR = 6000;
	/** How far a player goes, across or up, before they look again. */
	private static final int MOVED = 384, CLIMBED = 30;
	/** Squares read per job, so that a player who has moved on is not kept waiting. */
	private static final int BATCH = 48;
	private static final int PERIOD = 10, RETRY = 200, SEND = 6;
	/** Ticks after joining before the first look: the land round the player needs the processor more. */
	private static final int ARRIVED = 200;
	/** Squares to a side of one saved file. */
	private static final int FILE = 8;

	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Elysium vista survey");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});
	private static @Nullable VistaSurvey current;

	/** What a player last looked at. */
	private static final class Look {
		int x, y, z;
		/** How many of the widening circles are done. */
		int stage;
		long notBefore;
		/** Squares to send. */
		final Set<Long> waiting = new LinkedHashSet<>();
	}

	private final ServerLevel level;
	private final Path folder;
	private final Map<Long, Vista> squares = new ConcurrentHashMap<>();
	private final Set<Long> unsaved = new HashSet<>();
	private final Map<UUID, Look> looks = new HashMap<>();
	private boolean busy;
	private long read, readNanos;

	private VistaSurvey(ServerLevel level) {
		this.level = level;
		folder = new File(Surveyor.getSavePath(level.dimension(), level.getServer()), "vista").toPath();
		load();
	}

	public static @Nullable VistaSurvey of(ServerLevel level) {
		if (level.dimension() != Level.OVERWORLD || !CubicWorld.is(level) || Surveyor.CONFIG.sightRadius <= 0) return null;
		if (current == null || current.level != level) current = new VistaSurvey(level);
		return current;
	}

	/** On server stop, after the last save. */
	public static void clear() {
		current = null;
	}

	/** Squares held, squares with something seen, cells seen, microseconds to read one square, and players still looking. */
	public double[] stats() {
		long known = squares.values().stream().filter(v -> !v.seen.isEmpty()).count(), cells = squares.values().stream().mapToLong(v -> v.seen.cardinality()).sum();
		int[] stages = stages();
		return new double[]{squares.size(), known, cells, read == 0 ? 0 : readNanos / 1e3 / read, looks.values().stream().filter(l -> l.stage < stages.length).count()};
	}

	private static int[] stages() {
		int full = Math.min(Surveyor.CONFIG.sightRadius, 200) * 1000;
		return full <= NEAR ? new int[]{full} : full <= 4 * NEAR ? new int[]{NEAR, full} : new int[]{NEAR, 4 * NEAR, full};
	}

	public static void onTick(ServerLevel level) {
		VistaSurvey survey = of(level);
		if (survey != null) survey.tick();
	}

	private void tick() {
		looks.keySet().removeIf(id -> level.getServer().getPlayerList().getPlayer(id) == null);
		long now = level.getServer().getTickCount();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) send(player, look(player));
		if (busy || now % PERIOD != 0) return;
		int[] stages = stages();
		ServerPlayer next = null;
		for (ServerPlayer player : level.players()) {
			Look look = looks.get(player.getUUID());
			if (look == null) continue;
			int x = player.getBlockX(), y = player.getBlockY(), z = player.getBlockZ();
			if (look.stage < 0 || Math.hypot(x - look.x, z - look.z) > MOVED || y - look.y > CLIMBED) {
				look.x = x;
				look.y = y;
				look.z = z;
				if (look.stage >= 0) look.notBefore = 0;
				look.stage = 0;
			}
			if (look.stage >= stages.length || now < look.notBefore) continue;
			if (next == null || look.stage < looks.get(next.getUUID()).stage) next = player; // the closest land first, for everyone
		}
		if (next != null) survey(looks.get(next.getUUID()), stages);
	}

	/** A player who has just come is sent all there is, nearest first. */
	private Look look(ServerPlayer player) {
		return looks.computeIfAbsent(player.getUUID(), id -> {
			Look look = new Look();
			look.stage = -1;
			look.notBefore = level.getServer().getTickCount() + ARRIVED;
			int x = Math.floorDiv(player.getBlockX(), Vista.WIDTH), z = Math.floorDiv(player.getBlockZ(), Vista.WIDTH);
			squares.values().stream().filter(v -> !v.seen.isEmpty())
				.sorted(Comparator.comparingDouble(v -> Math.hypot(v.x - x, v.z - z))).forEach(v -> look.waiting.add(v.key()));
			return look;
		});
	}

	private void send(ServerPlayer player, Look look) {
		if (look.waiting.isEmpty() || !ServerPlayNetworking.canSend(player, VistaPacket.ID)) return;
		var waiting = look.waiting.iterator();
		for (int n = 0; n < SEND && waiting.hasNext(); n++) {
			Vista square = squares.get(waiting.next());
			waiting.remove();
			ServerPlayNetworking.send(player, new VistaPacket(square.x, square.z, square.pack()));
		}
	}

	private void survey(Look look, int[] stages) {
		if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return;
		CubeGenerator generator = cubes.generator();
		int x = look.x, y = look.y, z = look.z, stage = look.stage, radius = stages[stage] / Vista.CELL;
		busy = true;
		WORKER.execute(() -> {
			boolean whole = false, missing = false;
			Map<Long, BitSet> seen = Map.of();
			try {
				int[] left = {BATCH};
				missing = !readAround(generator, x, z, radius, left);
				whole = !missing && left[0] > 0;
				if (whole) seen = look(x, y, z, radius);
			} catch (Throwable e) {
				Surveyor.LOGGER.error("[Elysium Map] Sketching the view failed", e);
				missing = true;
			}
			boolean done = whole, later = missing;
			Map<Long, BitSet> found = seen;
			level.getServer().execute(() -> {
				busy = false;
				if (later) look.notBefore = level.getServer().getTickCount() + RETRY;
				reveal(found);
				if (done && look.x == x && look.y == y && look.z == z) look.stage = stage + 1;
			});
		});
	}

	/** Reads the squares a circle touches, nearest first. False if some can't be had yet. */
	private boolean readAround(CubeGenerator generator, int x, int z, int radius, int[] left) {
		double reach = radius * (double) Vista.CELL;
		List<int[]> wanted = new ArrayList<>();
		for (int sx = Math.floorDiv(x - (int) reach, Vista.WIDTH); sx <= Math.floorDiv(x + (int) reach, Vista.WIDTH); sx++) {
			for (int sz = Math.floorDiv(z - (int) reach, Vista.WIDTH); sz <= Math.floorDiv(z + (int) reach, Vista.WIDTH); sz++) {
				double dx = Math.max(0, Math.max(sx * (double) Vista.WIDTH - x, x - (sx + 1.0) * Vista.WIDTH));
				double dz = Math.max(0, Math.max(sz * (double) Vista.WIDTH - z, z - (sz + 1.0) * Vista.WIDTH));
				if (Math.hypot(dx, dz) <= reach && !squares.containsKey(Vista.key(sx, sz))) wanted.add(new int[]{sx, sz, (int) Math.hypot(dx, dz)});
			}
		}
		wanted.sort(Comparator.comparingInt(w -> w[2]));
		boolean all = true;
		for (int[] w : wanted) {
			if (left[0]-- <= 0) return true;
			long start = System.nanoTime();
			try {
				Vista square = readSquare(generator, w[0], w[1]);
				if (square == null) return false;
				squares.put(square.key(), square);
			} catch (RuntimeException failure) {
				if (!generator.missingData(failure)) throw failure;
				all = false; // The others may be here, and asking has started the download.
			}
			read++;
			readNanos += System.nanoTime() - start;
		}
		return all;
	}

	/** Null from a generator that can't tell. */
	private @Nullable Vista readSquare(CubeGenerator generator, int sx, int sz) {
		short[] height = new short[Vista.CELLS];
		byte[] water = new byte[Vista.CELLS], biome = new byte[Vista.CELLS];
		List<String> names = new ArrayList<>();
		for (int i = 0; i < Vista.CELLS; i++) {
			int x = sx * Vista.WIDTH + i % Vista.SIDE * Vista.CELL, z = sz * Vista.WIDTH + i / Vista.SIDE * Vista.CELL, sum = 0, wet = 0;
			for (int n = 0; n < 4; n++) {
				CubeGenerator.Glimpse at = generator.glimpse(LEVEL, x + 32 + 64 * (n & 1), z + 32 + 64 * (n >> 1), false);
				if (at == null) return null;
				sum += Math.max(at.ground(), at.water());
				if (at.water() > at.ground()) wet++;
			}
			height[i] = (short) Math.floorDiv(sum, 4);
			water[i] = (byte) wet;
		}
		// The biome is dearer and changes slowly: one for every 2 x 2 cells.
		for (int cz = 0; cz < Vista.SIDE; cz += 2) {
			for (int cx = 0; cx < Vista.SIDE; cx += 2) {
				Holder<Biome> holder = generator.glimpse(LEVEL, sx * Vista.WIDTH + (cx + 1) * Vista.CELL, sz * Vista.WIDTH + (cz + 1) * Vista.CELL, true).biome();
				String name = holder == null ? "" : holder.unwrapKey().map(k -> k.identifier().toString()).orElse("");
				int index = names.indexOf(name);
				if (index < 0 && names.size() < 255) {
					index = names.size();
					names.add(name);
				}
				for (int n = 0; n < 4; n++) biome[(cz + (n >> 1)) * Vista.SIDE + cx + (n & 1)] = (byte) Math.max(index, 0);
			}
		}
		return new Vista(sx, sz, height, water, biome, names.toArray(String[]::new), new BitSet(Vista.CELLS));
	}

	/** Cells in view, by square. */
	private Map<Long, BitSet> look(int x, int y, int z, int radius) {
		int cx = Math.floorDiv(x, Vista.CELL), cz = Math.floorDiv(z, Vista.CELL), side = 2 * radius + 1;
		// A plain array: the rays cross the nearest cells thousands of times.
		int[] heights = new int[side * side];
		for (int j = 0; j < side; j++) {
			for (int i = 0; i < side; ) {
				int wx = cx - radius + i, wz = cz - radius + j;
				Vista square = squares.get(Vista.key(Math.floorDiv(wx, Vista.SIDE), Math.floorDiv(wz, Vista.SIDE)));
				int row = Math.floorMod(wz, Vista.SIDE) * Vista.SIDE;
				for (int col = Math.floorMod(wx, Vista.SIDE); col < Vista.SIDE && i < side; col++, i++) heights[j * side + i] = square == null ? Sightline.UNKNOWN : square.height[row + col];
			}
		}
		BitSet view = Sightline.from((px, pz) -> heights[(pz - cz + radius) * side + px - cx + radius], cx, cz, y, radius, Math.min(radius, NEAR / Vista.CELL), Vista.CELL);
		Map<Long, BitSet> seen = new HashMap<>();
		for (int i = view.nextSetBit(0); i >= 0; i = view.nextSetBit(i + 1)) {
			int wx = cx - radius + i % side, wz = cz - radius + i / side;
			seen.computeIfAbsent(Vista.key(Math.floorDiv(wx, Vista.SIDE), Math.floorDiv(wz, Vista.SIDE)), k -> new BitSet(Vista.CELLS))
				.set(Math.floorMod(wz, Vista.SIDE) * Vista.SIDE + Math.floorMod(wx, Vista.SIDE));
		}
		return seen;
	}

	private void reveal(Map<Long, BitSet> found) {
		found.forEach((key, cells) -> {
			Vista square = squares.get(key);
			if (square == null) return;
			int before = square.seen.cardinality();
			square.seen.or(cells);
			if (square.seen.cardinality() == before) return;
			unsaved.add(key);
			looks.values().forEach(look -> look.waiting.add(key));
		});
	}

	// ---- on disk: files of 8 x 8 squares, holding those with something seen

	private static long file(long key) {
		return Vista.key(Math.floorDiv((int) (key >> 32), FILE), Math.floorDiv((int) key, FILE));
	}

	/** {@code wait} until it is on disk; otherwise it is packed and written in the background, which can take seconds. */
	public static void save(ServerLevel level, boolean wait) {
		if (current != null && current.level == level) current.save(wait);
	}

	private void save(boolean wait) {
		Set<Long> files = new HashSet<>();
		for (long key : unsaved) files.add(file(key));
		if (files.isEmpty()) return;
		Map<Long, List<Vista>> content = new HashMap<>();
		for (Vista square : squares.values()) if (!square.seen.isEmpty() && files.contains(file(square.key()))) content.computeIfAbsent(file(square.key()), k -> new ArrayList<>())
			.add(new Vista(square.x, square.z, square.height, square.water, square.biome, square.names, (BitSet) square.seen.clone())); // only what was seen still changes
		Set<Long> saved = new HashSet<>(unsaved);
		unsaved.clear();
		writing = writing.thenRunAsync(() -> write(content, saved), net.minecraft.util.Util.ioPool());
		if (wait) writing.join();
		// Land that was only read to look past it, and is far from everyone now
		double keep = 2000.0 * Surveyor.CONFIG.sightRadius;
		squares.values().removeIf(v -> v.seen.isEmpty() && level.players().stream().noneMatch(p -> Math.hypot((v.x + 0.5) * Vista.WIDTH - p.getX(), (v.z + 0.5) * Vista.WIDTH - p.getZ()) < keep));
	}

	/** The last write started, which the next one waits for. */
	private java.util.concurrent.CompletableFuture<Void> writing = java.util.concurrent.CompletableFuture.completedFuture(null);

	private void write(Map<Long, List<Vista>> content, Set<Long> saved) {
		try {
			Files.createDirectories(folder);
			for (var entry : content.entrySet()) {
				Path target = folder.resolve((int) (entry.getKey() >> 32) + "_" + (int) (long) entry.getKey() + ".vista"), part = target.resolveSibling(target.getFileName() + ".part");
				try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(part)))) {
					out.writeInt(entry.getValue().size());
					for (Vista square : entry.getValue()) {
						byte[] packed = square.pack();
						out.writeInt(square.x);
						out.writeInt(square.z);
						out.writeInt(packed.length);
						out.write(packed);
					}
				}
				Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException | RuntimeException e) {
			Surveyor.LOGGER.error("[Elysium Map] Could not save the view", e);
			level.getServer().execute(() -> unsaved.addAll(saved)); // Tried again at the next save
		}
	}

	private void load() {
		if (!Files.isDirectory(folder)) return;
		try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.vista")) {
			for (Path file : files) {
				try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file)))) {
					for (int n = in.readInt(); n > 0; n--) {
						int x = in.readInt(), z = in.readInt();
						Vista square = Vista.unpack(x, z, in.readNBytes(in.readInt()));
						squares.put(square.key(), square);
					}
				} catch (IOException e) {
					Surveyor.LOGGER.error("[Elysium Map] Could not read {}; that view has to be seen again", file, e);
				}
			}
		} catch (IOException e) {
			Surveyor.LOGGER.error("[Elysium Map] Could not read {}", folder, e);
		}
	}
}
