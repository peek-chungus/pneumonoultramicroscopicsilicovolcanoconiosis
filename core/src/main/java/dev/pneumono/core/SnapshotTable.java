package dev.pneumono.core;

import java.util.Arrays;

/**
 * A table from numbers to things that is cheap to copy. The things are kept in blocks of 256, a copy shares all blocks with the first
 * table, and whoever changes something in a shared block makes a copy of just that block first.
 *
 * <p>Made for the numbers the game gives to parts of the world: x in the top 22 bits, then 22 bits for z, then 20 bits for the height.
 * A block has 4 x 4 x 16 of these. Any other numbers work as well, but may fill the blocks badly.
 *
 * <p>Any number of threads may read a table that nobody changes any more. A table that still changes is for one thread, also for copying it.
 */
public final class SnapshotTable<V> {
	private static final int CELLS = 256;
	private static final long IN_BLOCK = 3L << 42 | 3L << 20 | 15;

	private static final class Block {
		/** Only the table with this mark may change the block. */
		final Object owner;
		final long id;
		final Object[] cells;
		int used;

		Block(Object owner, long id, Object[] cells, int used) {
			this.owner = owner;
			this.id = id;
			this.cells = cells;
			this.used = used;
		}
	}

	/** What {@link #forEach} calls. */
	public interface Visitor<V> {
		void visit(long key, V value);
	}

	/** Never more than half full. A block is at the first free place from where its number belongs. */
	private Block[] blocks;
	private int blockCount, size;
	private Object owner = new Object();

	public SnapshotTable() {
		blocks = new Block[16];
	}

	private SnapshotTable(SnapshotTable<V> other) {
		blocks = other.blocks.clone();
		blockCount = other.blockCount;
		size = other.size;
	}

	/** From now on, changes in one of the two tables don't show in the other. */
	public SnapshotTable<V> copy() {
		owner = new Object();
		return new SnapshotTable<>(this);
	}

	@SuppressWarnings("unchecked")
	public V get(long key) {
		Block block = blocks[find(key & ~IN_BLOCK)];
		return block == null ? null : (V) block.cells[cell(key)];
	}

	/** Returns what was there before. */
	@SuppressWarnings("unchecked")
	public V put(long key, V value) {
		if (value == null) return remove(key);
		Block block = toChange(key & ~IN_BLOCK);
		int cell = cell(key);
		V before = (V) block.cells[cell];
		block.cells[cell] = value;
		if (before == null) {
			block.used++;
			size++;
		}
		return before;
	}

	/** Returns what was there before. */
	public V remove(long key) {
		V before = get(key);
		if (before == null) return null;
		Block block = toChange(key & ~IN_BLOCK);
		block.cells[cell(key)] = null;
		size--;
		if (--block.used == 0) drop(find(block.id));
		return before;
	}

	public int size() {
		return size;
	}

	public void clear() {
		blocks = new Block[16];
		blockCount = size = 0;
	}

	/** The table must not change meanwhile. */
	@SuppressWarnings("unchecked")
	public void forEach(Visitor<? super V> visitor) {
		for (Block block : blocks) {
			if (block == null) continue;
			for (int cell = 0; cell < CELLS; cell++) {
				if (block.cells[cell] != null) visitor.visit(block.id | (cell & 0xC0L) << 36 | (cell & 0x30L) << 16 | cell & 15, (V) block.cells[cell]);
			}
		}
	}

	private static int cell(long key) {
		return (int) (key >>> 36 & 0xC0 | key >>> 16 & 0x30 | key & 15);
	}

	/** Where the block is, or the free place where it would be. */
	private int find(long id) {
		int at = home(id, blocks.length);
		while (blocks[at] != null && blocks[at].id != id) at = at + 1 & blocks.length - 1;
		return at;
	}

	private static int home(long id, int places) {
		long mixed = id * 0x9E3779B97F4A7C15L;
		return (int) (mixed >>> 40) & places - 1;
	}

	/** A block that belongs to this table alone. */
	private Block toChange(long id) {
		int at = find(id);
		Block block = blocks[at];
		if (block != null && block.owner == owner) return block;
		if (block != null) return blocks[at] = new Block(owner, id, block.cells.clone(), block.used);
		if (++blockCount * 2 > blocks.length) {
			Block[] old = blocks;
			blocks = new Block[old.length * 2];
			for (Block one : old) {
				if (one != null) blocks[find(one.id)] = one;
			}
			at = find(id);
		}
		return blocks[at] = new Block(owner, id, new Object[CELLS], 0);
	}

	/** Takes a block out and moves up the ones that would not be found any more. */
	private void drop(int free) {
		blockCount--;
		int last = blocks.length - 1;
		blocks[free] = null;
		for (int at = free + 1 & last; blocks[at] != null; at = at + 1 & last) {
			// How far the block is from where it belongs, and how far the free place is from there.
			int home = home(blocks[at].id, blocks.length);
			if ((at - home & last) < (at - free & last)) continue;
			blocks[free] = blocks[at];
			blocks[at] = null;
			free = at;
		}
	}

	@Override
	public String toString() {
		return size + " things in " + blockCount + " blocks, " + Arrays.stream(blocks).filter(block -> block != null && block.owner == owner).count() + " of them its own";
	}
}
