package dev.pneumono.core;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Knows which parts of the world are hidden behind hills, under the ground or behind walls. They are loaded and lie in front of the
 * player, so they would be drawn, but nobody can see anything of them.
 *
 * <p>To find out takes {@link SightLines} a few thousandths of a second, so a helper does it in the background, for all directions at
 * once. While you move, it looks around from everywhere you could be in the next moment. When you stop, it looks once more, closely.
 * Whatever nobody knows for sure counts as in sight.
 *
 * <p>Parts are named by their lowest corner, divided by 16. Only one thread may use an object of this. Only the helper runs elsewhere.
 */
public final class HiddenLand {
	private static final long MILLIS = 1_000_000;
	/** After this many nanoseconds without moving, it is worth to look closely. */
	private static final long REST = 60 * MILLIS;
	/** Nanoseconds between two looks that are only there because blocks changed. */
	private static final long PAUSE = 250 * MILLIS;
	/** If a part loses solid blocks twice in this time, nobody can rely on its blocks. They count as clear, until it has been quiet for as long. */
	private static final long QUIET = 5_000 * MILLIS;
	/** Blocks. How far the eyes may be from where they are thought to be, at rest and on the move. */
	private static final double CLOSE = 0.02, LOOSE = 0.1;
	/** Blocks per second. Whoever goes up or down faster than this jumps or falls. */
	private static final double JUMP = 1;

	private final int width, lowest, height;
	private final Executor helper;
	private final SightLines lines;
	/** The helper reads this while it gets changed. That's fine, because every part knows where it is. */
	private final AtomicReferenceArray<PartBlocks> parts;
	/** When each part last lost a solid block. */
	private final long[] opened;
	/** The real blocks of the parts that count as clear. */
	private final Map<Integer, PartBlocks> restless = new HashMap<>();
	/** The parts that lost a solid block since the helper started to look, by their place in {@link #parts}. */
	private final Map<Integer, PartBlocks> openedSince = new HashMap<>();

	/** What the last list was made with, or null if nothing was left out. */
	private Look used;
	/** The last look that is finished, and the one that isn't yet. */
	private Look best, running;
	/** A look that nobody needs any more. Its memory gets used again. */
	private Look spare;
	/** Whether blocks have changed since the last look started, so that the next one may find more or less. */
	private boolean changed;
	/** Whether the eyes are inside of a solid block or touch one. Then the player can look into the ground. */
	private boolean blind;

	private long time, movedAt, lookedAt, sampledAt;
	/** For x, y and z: where the eyes are, how far they sway around that place while you walk, where they were a moment ago, and how fast they are in blocks per second. */
	private final double[] eyes = new double[3], sway = new double[3], sample = new double[3], speed = new double[3];

	/**
	 * @param distance how many parts of the world are loaded in each direction, besides the one with the player
	 * @param lowest the lowest part, and {@code height} how many are above each other
	 * @param helper runs one look at a time
	 */
	public HiddenLand(int distance, int lowest, int height, Executor helper, long now) {
		width = distance * 2 + 1;
		this.lowest = lowest;
		this.height = height;
		this.helper = helper;
		lines = new SightLines(width, height);
		parts = new AtomicReferenceArray<>(width * height * width);
		opened = new long[parts.length()];
		Arrays.fill(opened, now - 2 * QUIET);
		time = movedAt = lookedAt = sampledAt = now;
	}

	/** A part gets drawn with these blocks from now on. */
	public void put(PartBlocks now) {
		change(now.x, now.y, now.z, now);
	}

	/** This part of the world is not loaded any more. */
	public void gone(int x, int y, int z) {
		change(x, y, z, null);
	}

	private void change(int x, int y, int z, PartBlocks now) {
		if (y < lowest || y >= lowest + height) return;
		int at = index(x, y, z);
		PartBlocks before = parts.getPlain(at);
		if (now != null) now = calmed(at, before, now);
		else restless.remove(at);
		if (before == now || before != null && now != null && before.same(now)) return;
		parts.setRelease(at, now);
		if (used != null && used != best) used.change(x, y, z, before, now);
		if (best == null || best.change(x, y, z, before, now)) changed = true;
		if (running != null && before != null && before.opens(now)) openedSince.put(at, before);
	}

	/** What counts as the blocks of this part from now on. */
	private PartBlocks calmed(int at, PartBlocks before, PartBlocks now) {
		PartBlocks real = restless.getOrDefault(at, before);
		if (real != null && real.opens(now)) {
			if (time - opened[at] < QUIET) restless.put(at, now);
			opened[at] = time;
		}
		return restless.replace(at, now) == null ? now : now.clear();
	}

	/**
	 * Call this in every frame. All lists have a number for x, y and z.
	 *
	 * @param eyes where the eyes are
	 * @param sway how far away from there they can really be
	 * @param near how close to them things can be and still get drawn. Whoever is closer to a block than that looks into it.
	 * @param now the time in nanoseconds
	 * @return whether a new list is needed now, because the last one may lack something that is in sight, or because the next one could leave out more
	 */
	public boolean frame(double[] eyes, double[] sway, double[] near, long now) {
		time = now;
		if (!Arrays.equals(eyes, this.eyes) || !Arrays.equals(sway, this.sway)) movedAt = now;
		System.arraycopy(eyes, 0, this.eyes, 0, 3);
		System.arraycopy(sway, 0, this.sway, 0, 3);
		measureSpeed();
		boolean resting = now - movedAt >= REST;
		if (running != null && running.done) finish();
		blind = touchesBlock(near);
		boolean good = best != null && best.isGood();
		if (running == null && !blind && (good ? best.isOld(resting) : now - lookedAt >= 2 * took())) look(resting);
		return missing() || good && best != used && (used == null || resting);
	}

	private void measureSpeed() {
		double seconds = (time - sampledAt) / 1e9;
		if (seconds < 0.01) return;
		for (int way = 0; way < 3; way++) {
			speed[way] = (eyes[way] - sample[way]) / seconds;
			sample[way] = eyes[way];
		}
		sampledAt = time;
	}

	private boolean touchesBlock(double[] near) {
		int fromX = floor(eyes[0] - sway[0] - near[0]), toX = floor(eyes[0] + sway[0] + near[0]);
		int fromY = floor(eyes[1] - sway[1] - near[1]), toY = floor(eyes[1] + sway[1] + near[1]);
		int fromZ = floor(eyes[2] - sway[2] - near[2]), toZ = floor(eyes[2] + sway[2] + near[2]);
		for (int y = fromY; y <= toY; y++) for (int z = fromZ; z <= toZ; z++) for (int x = fromX; x <= toX; x++) if (isSolid(x, y, z)) return true;
		return false;
	}

	private boolean isSolid(int x, int y, int z) {
		int partY = y >> 4;
		if (partY < lowest || partY >= lowest + height) return false;
		int at = index(x >> 4, partY, z >> 4);
		PartBlocks part = restless.isEmpty() ? null : restless.get(at);
		if (part == null) part = parts.getPlain(at);
		return part != null && part.isAt(x >> 4, partY, z >> 4) && part.isSolid(PartBlocks.bit(x, y, z));
	}

	private void look(boolean closely) {
		for (Iterator<Map.Entry<Integer, PartBlocks>> all = restless.entrySet().iterator(); all.hasNext(); ) {
			Map.Entry<Integer, PartBlocks> part = all.next();
			if (time - opened[part.getKey()] < QUIET) continue;
			parts.setRelease(part.getKey(), part.getValue());
			all.remove();
		}
		running = spare == null ? new Look() : spare;
		spare = null;
		running.prepare(closely);
		lookedAt = time;
		changed = false;
		openedSince.clear();
		helper.execute(running);
	}

	private void finish() {
		Look look = running;
		running = null;
		for (PartBlocks part : openedSince.values()) look.change(part.x, part.y, part.z, part, parts.getPlain(index(part.x, part.y, part.z)));
		openedSince.clear();
		if (best != used) spare = best;
		best = look;
	}

	/** Whether the last list lacks something that may be in sight now. */
	private boolean missing() {
		return used != null && (used.lacks || !used.isGood());
	}

	/** Whether the last list was made without the hidden parts. */
	public boolean leavesOut() {
		return used != null;
	}

	/** A new list gets made with everything in it. */
	public void leaveOutNothing() {
		use(null);
	}

	/** A new list gets made. From now on {@link #hides} says what to leave out. */
	public void list() {
		use(best != null && best.isGood() ? best : null);
	}

	private void use(Look look) {
		if (used != null && used != look && used != best) spare = used;
		used = look;
		if (look != null) look.lacks = false;
	}

	/** Whether nothing of this part can be in sight. */
	public boolean hides(int x, int y, int z) {
		if (used == null) return false;
		int at = used.index(x, y, z);
		return at >= 0 && used.seen[at] == 0 && used.blocks[at] != null && used.blocks[at] == parts.getPlain(index(x, y, z));
	}

	/** How long a look takes, in nanoseconds. */
	private long took() {
		return best == null ? 0 : best.took;
	}

	private int index(int x, int y, int z) {
		return (Math.floorMod(z, width) * height + y - lowest) * width + Math.floorMod(x, width);
	}

	private static int floor(double place) {
		return (int) Math.floor(place);
	}

	/** One time that the helper looks around, and what it found. */
	private final class Look implements Runnable {
		final PartBlocks[] blocks = new PartBlocks[parts.length()];
		final byte[] seen = new byte[blocks.length];
		/** The box that the eyes have to be in. */
		final double[] low = new double[3], high = new double[3];
		/** The first part of the world that it knows. */
		int fromX, fromZ;
		boolean closely;
		/** Whether a solid block is gone that hid something. */
		boolean open;
		/** Whether something can be seen by now in a part that was left out of the last list. */
		boolean lacks;
		long took;
		volatile boolean done;

		void prepare(boolean closely) {
			this.closely = closely;
			fromX = (floor(eyes[0]) >> 4) - width / 2;
			fromZ = (floor(eyes[2]) >> 4) - width / 2;
			open = lacks = done = false;
			boolean jumps = !closely && Math.abs(speed[1]) > JUMP;
			// The longer a look takes, the farther it has to look ahead. In a jump nobody can tell where that is.
			double ahead = closely ? 0 : jumps ? 0.15 : Math.min(0.3 + 4 * took() / 1e9, 0.6);
			for (int way = 0; way < 3; way++) {
				double more = (closely ? CLOSE : LOOSE) + sway[way];
				double by = Math.clamp(speed[way] * ahead, -16, 16); // Nobody knows where a teleport goes.
				low[way] = eyes[way] + Math.min(by, 0) - more;
				high[way] = eyes[way] + Math.max(by, 0) + more;
				if (jumps && way == 1) low[1] = Math.min(low[1], eyes[1] + speed[1] * ahead - 16 * ahead * ahead - more);
			}
		}

		@Override
		public void run() {
			long start = System.nanoTime();
			for (int c = 0, at = 0; c < width; c++) {
				for (int b = 0; b < height; b++) {
					for (int a = 0; a < width; a++, at++) {
						PartBlocks part = parts.getAcquire(HiddenLand.this.index(fromX + a, lowest + b, fromZ + c));
						blocks[at] = part != null && part.isAt(fromX + a, lowest + b, fromZ + c) ? part : null;
					}
				}
			}
			double[] from = {low[0] - fromX * 16, low[1] - lowest * 16, low[2] - fromZ * 16}, to = {high[0] - fromX * 16, high[1] - lowest * 16, high[2] - fromZ * 16};
			lines.look(blocks, from, to, closely ? 1 / 256.0 : 1 / 32.0, closely ? 0.5 : 1, seen);
			took = System.nanoTime() - start;
			done = true;
		}

		/** Whether it holds for where the eyes are now. */
		boolean isGood() {
			if (open || blind) return false;
			for (int way = 0; way < 3; way++) if (eyes[way] - sway[way] < low[way] || eyes[way] + sway[way] > high[way]) return false;
			return true;
		}

		/** Whether it is time for the next look, while this one is still good. */
		boolean isOld(boolean resting) {
			if (resting && !closely) return true;
			if (changed && time - lookedAt >= Math.max(PAUSE, 10 * took)) return true;
			if (resting) return false;
			// In how many seconds the eyes are out of the box if they go on like this.
			double left = 1e9;
			for (int way = 0; way < 3; way++) if (speed[way] != 0) left = Math.min(left, ((speed[way] > 0 ? high[way] : low[way]) - eyes[way]) / speed[way]);
			return left < 0.02 + 1.5 * took / 1e9;
		}

		/** Where this part is in the lists, or -1. */
		int index(int x, int y, int z) {
			x -= fromX;
			y -= lowest;
			z -= fromZ;
			return x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= width ? -1 : (z * height + y) * width + x;
		}

		/** Other blocks in a part. False if a new look would find the same as this one. */
		boolean change(int x, int y, int z, PartBlocks before, PartBlocks now) {
			int at = index(x, y, z);
			// What it did not know counts as in sight, and as nothing to hide behind.
			if (at < 0 || blocks[at] == null) return true;
			if (seen[at] != 0) {
				if (now == null) return true;
				open |= blocks[at].opens(now);
				return !Arrays.equals(blocks[at].solid, now.solid);
			}
			if (blocks[at] != before || now == null) return true;
			// Nobody can see any block of it, solid or not. So it does not matter if one of them is gone, only if there is more to see.
			if (before.shows(now)) return lacks = true;
			blocks[at] = now;
			return false;
		}
	}
}
