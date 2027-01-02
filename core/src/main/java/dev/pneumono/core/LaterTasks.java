package dev.pneumono.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** Work that nothing waits for yet. All of it starts once something does. Until then it can be done one piece after the other, which leaves the other cores free. */
public final class LaterTasks implements Executor {
	private final Executor executor;
	private final Queue<Runnable> waiting = new ArrayDeque<>();
	private volatile boolean needed;

	public LaterTasks(Executor executor) {
		this.executor = executor;
	}

	@Override
	public void execute(Runnable task) {
		synchronized (waiting) {
			if (!needed) {
				waiting.add(task);
				return;
			}
		}
		executor.execute(task);
	}

	/** Something waits for the result. */
	public void needed() {
		if (needed) return;
		List<Runnable> now;
		synchronized (waiting) {
			needed = true;
			now = new ArrayList<>(waiting);
			waiting.clear();
		}
		now.forEach(executor::execute);
	}

	/**
	 * Does one piece after the other, whenever there is time for it.
	 *
	 * @param busy whether something else is more important right now
	 * @param later asks again a bit later
	 */
	public void start(BooleanSupplier busy, Executor later) {
		Runnable next;
		synchronized (waiting) {
			if (waiting.isEmpty()) return;
			next = busy.getAsBoolean() ? null : waiting.poll();
		}
		if (next == null) {
			later.execute(() -> start(busy, later));
			return;
		}
		executor.execute(() -> {
			next.run();
			start(busy, later);
		});
	}
}
