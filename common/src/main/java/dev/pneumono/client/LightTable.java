package dev.pneumono.client;

import dev.pneumono.core.SnapshotTable;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import net.minecraft.world.level.chunk.DataLayer;

import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.LongFunction;

/**
 * The game's table of the light in all loaded parts of the world, on top of a {@link SnapshotTable}. The game copies this table after
 * every change of light, so that other threads can go on reading. With a view of 32 chunks that is 100,000 entries, twice, for one torch.
 */
public final class LightTable extends Long2ObjectOpenHashMap<DataLayer> {
	private final transient SnapshotTable<DataLayer> table;

	public LightTable() {
		this(new SnapshotTable<>());
	}

	private LightTable(SnapshotTable<DataLayer> table) {
		super(0);
		this.table = table;
	}

	@Override
	public LightTable clone() {
		return new LightTable(table.copy());
	}

	@Override
	public DataLayer get(long part) {
		return table.get(part);
	}

	@Override
	public boolean containsKey(long part) {
		return table.get(part) != null;
	}

	@Override
	public DataLayer put(long part, DataLayer light) {
		return table.put(part, light);
	}

	@Override
	public DataLayer remove(long part) {
		return table.remove(part);
	}

	@Override
	public int size() {
		return table.size();
	}

	@Override
	public boolean isEmpty() {
		return table.size() == 0;
	}

	@Override
	public void clear() {
		table.clear();
	}

	// The game uses nothing of what follows. It is here for other mods, which would find an empty table otherwise.

	/** Changes in it don't come back here. */
	private Long2ObjectOpenHashMap<DataLayer> ordinary() {
		Long2ObjectOpenHashMap<DataLayer> all = new Long2ObjectOpenHashMap<>(table.size());
		table.forEach(all::put);
		return all;
	}

	@Override
	public FastEntrySet<DataLayer> long2ObjectEntrySet() {
		return ordinary().long2ObjectEntrySet();
	}

	@Override
	public LongSet keySet() {
		return ordinary().keySet();
	}

	@Override
	public ObjectCollection<DataLayer> values() {
		return ordinary().values();
	}

	@Override
	public boolean containsValue(Object light) {
		return ordinary().containsValue(light);
	}

	@Override
	public void putAll(Map<? extends Long, ? extends DataLayer> other) {
		other.forEach((part, light) -> put((long) part, light));
	}

	@Override
	public DataLayer getOrDefault(long part, DataLayer other) {
		DataLayer light = get(part);
		return light == null ? other : light;
	}

	@Override
	public DataLayer putIfAbsent(long part, DataLayer light) {
		DataLayer before = get(part);
		if (before == null) put(part, light);
		return before;
	}

	@Override
	public boolean remove(long part, Object light) {
		if (light == null || !light.equals(get(part))) return false;
		remove(part);
		return true;
	}

	@Override
	public boolean replace(long part, DataLayer before, DataLayer light) {
		if (before == null || !before.equals(get(part))) return false;
		put(part, light);
		return true;
	}

	@Override
	public DataLayer replace(long part, DataLayer light) {
		return containsKey(part) ? put(part, light) : null;
	}

	@Override
	public DataLayer computeIfAbsent(long part, LongFunction<? extends DataLayer> maker) {
		DataLayer light = get(part);
		if (light == null) put(part, light = maker.apply(part));
		return light;
	}

	@Override
	public DataLayer computeIfPresent(long part, BiFunction<? super Long, ? super DataLayer, ? extends DataLayer> maker) {
		return containsKey(part) ? compute(part, maker) : null;
	}

	@Override
	public DataLayer compute(long part, BiFunction<? super Long, ? super DataLayer, ? extends DataLayer> maker) {
		DataLayer light = maker.apply(part, get(part));
		put(part, light);
		return light;
	}

	@Override
	public DataLayer merge(long part, DataLayer light, BiFunction<? super DataLayer, ? super DataLayer, ? extends DataLayer> mixer) {
		Objects.requireNonNull(light);
		DataLayer before = get(part);
		if (before != null) light = mixer.apply(before, light);
		put(part, light);
		return light;
	}
}
