package dev.pneumono.core;

/** Screen position as an anchor on each axis plus an offset from it. */
public final class HudPosition {
	/** The gap to the screen edge that boxes start with, and that dragging snaps to. */
	public static final int MARGIN = 4;

	public enum Anchor { START, CENTER, END }

	private final Anchor defaultH;
	private final Anchor defaultV;
	private final int defaultDx;
	private final int defaultDy;
	private Anchor h;
	private Anchor v;
	private int dx;
	private int dy;
	/** Whether the player put the box here. A box dropped right on its default place stays there too. */
	private boolean picked;

	public HudPosition(Anchor h, Anchor v, int dx, int dy) {
		this.defaultH = this.h = h;
		this.defaultV = this.v = v;
		this.defaultDx = this.dx = dx;
		this.defaultDy = this.dy = dy;
	}

	public void reset() {
		load(defaultH, defaultV, defaultDx, defaultDy, false);
	}

	/** True until the player moves the box. {@link HudLayout} then finds its place. */
	public boolean isDefault() {
		return !picked && isDefault(h, v, dx, dy);
	}

	/** Whether this is the place that the box starts with. */
	boolean isDefault(Anchor h, Anchor v, int dx, int dy) {
		return h == defaultH && v == defaultV && dx == defaultDx && dy == defaultDy;
	}

	/** A separate position holding this box's default place. */
	HudPosition defaults() {
		return new HudPosition(defaultH, defaultV, defaultDx, defaultDy);
	}

	/** Another position with the same default place. */
	HudPosition at(Anchor h, Anchor v, int dx, int dy) {
		HudPosition out = defaults();
		out.load(h, v, dx, dy, false);
		return out;
	}

	void load(Anchor h, Anchor v, int dx, int dy, boolean picked) {
		this.h = h;
		this.v = v;
		this.dx = dx;
		this.dy = dy;
		this.picked = picked;
	}

	public Anchor h() { return h; }
	public Anchor v() { return v; }
	public int dx() { return dx; }
	public int dy() { return dy; }

	/**
	 * Left edge in screen pixels, always on screen when the box fits. When a text gets longer, the edge that the box is anchored
	 * to stays. In the middle of the screen that is the left one, wherever a box of the {@code full} width would have it.
	 */
	public int x(int screenWidth, int width, int full) {
		return resolve(h, dx, screenWidth, width, h == keepsX() ? width : full);
	}

	/** Top edge. The same goes for a box that gets higher. */
	public int y(int screenHeight, int height, int full) {
		return resolve(v, dy, screenHeight, height, v == keepsY() ? height : full);
	}

	/** The side that stays where it is when the box gets wider. In the exact middle of the screen it grows to both sides. */
	Anchor keepsX() {
		return h == Anchor.CENTER && dx != 0 ? Anchor.START : h;
	}

	/** The side that stays when the box gets higher. */
	Anchor keepsY() {
		return v == Anchor.CENTER ? Anchor.START : v;
	}

	/**
	 * Moves the box to an absolute position, anchoring it to the nearest edge or the middle, and snapping when close. The place
	 * and the size are those of the box when it is as big as it gets.
	 */
	public void moveTo(int x, int y, int screenWidth, int screenHeight, int fullWidth, int fullHeight, int snapX, int snapY) {
		h = nearest(x, screenWidth, fullWidth);
		v = nearest(y, screenHeight, fullHeight);
		dx = offset(h, x, screenWidth, fullWidth, snapX);
		dy = offset(v, y, screenHeight, fullHeight, snapY);
		picked = true;
	}

	/** Whether the box is at an edge of the screen, in the corner of which it stays, or exactly in the middle. */
	boolean snappedX() {
		return snapped(h, dx);
	}

	boolean snappedY() {
		return snapped(v, dy);
	}

	private static boolean snapped(Anchor a, int offset) {
		return a == Anchor.CENTER ? offset == 0 : Math.abs(offset) <= MARGIN;
	}

	/** The same place in this window, but in a bigger or smaller one it goes along with these edges. */
	void countFrom(Anchor h, Anchor v, int screenWidth, int screenHeight, int fullWidth, int fullHeight) {
		dx += base(this.h, screenWidth, fullWidth) - base(h, screenWidth, fullWidth);
		dy += base(this.v, screenHeight, fullHeight) - base(v, screenHeight, fullHeight);
		this.h = h;
		this.v = v;
	}

	private static int base(Anchor a, int screen, int size) {
		return switch (a) {
			case START -> 0;
			case CENTER -> (screen - size) / 2;
			case END -> screen - size;
		};
	}

	private static int resolve(Anchor a, int offset, int screen, int size, int counted) {
		return Math.clamp((long) base(a, screen, counted) + offset, 0, Math.max(0, screen - size));
	}

	/** Whether a box at this place belongs to one of the edges or to the middle third of the screen. */
	private static Anchor nearest(int pos, int screen, int size) {
		int middle = pos + size / 2;
		if (middle < screen / 3) return Anchor.START;
		if (middle > screen - screen / 3) return Anchor.END;
		return Anchor.CENTER;
	}

	private static int offset(Anchor a, int pos, int screen, int size, int snap) {
		int clamped = Math.clamp(pos, 0, Math.max(0, screen - size));
		int d = clamped - base(a, screen, size);
		if (a == Anchor.CENTER) return Math.abs(d) <= snap ? 0 : d;
		// Pushed against the edge means the edge. Close to it means the usual gap.
		int gap = Math.abs(d);
		if (gap <= 1) return 0;
		return gap <= MARGIN + snap ? Integer.signum(d) * MARGIN : d;
	}
}
