package dev.pneumono.core;

import dev.pneumono.core.HudPosition.Anchor;

/**
 * Finds a place for every HUD box. A box the player moved stays put. The others keep clear of it, of each other and of the
 * hotbar in every window size. Each takes the first of a few places with room for the most it can show, so that nothing
 * jumps around while a text gets longer or shorter.
 */
public final class HudLayout {
	/** The free space between two boxes. */
	private static final int GAP = 3;
	private static final int MARGIN = HudPosition.MARGIN;
	/** The game's own parts at the bottom of the screen, in units of its GUI, measured from the middle and the bottom. */
	private static final int HOTBAR = 91;
	private static final int BARS_HEIGHT = 50;
	private static final int OFF_HAND = 120;
	private static final int INDICATOR = 115;
	private static final int SIDES_HEIGHT = 24;
	/** The chat's lowest line ends here, on the left. */
	private static final int CHAT = 40;
	/** The hotbar and what is beside it. */
	private static final int GAME_PARTS = 2;
	/**
	 * What others draw, with the most important first: lines of the F3 screen that stay on the screen, on the left and on the right,
	 * the texts of MiniHUD and FPS Display, another mod's map, the armor, the icons of the player's potions, the server's sidebar and the
	 * game's subtitles.
	 */
	public static final int LINES_LEFT = 0, LINES_RIGHT = 1, MINIHUD = 2, FPS_DISPLAY = 3, MINIMAP = 4, ARMOR = 5, POTIONS = 6, SIDEBAR = 7, SUBTITLES = 8;
	private static final int OTHERS = 9;
	/** Both are always the first in the list of what has its place. */
	private static final int PARTS = GAME_PARTS + OTHERS;
	/** Up to here, a box that is being dragged lines up with another one. */
	private static final int NEIGHBOR = 24;
	/** A box that the player drops this little over the edge of another one does not push it away. */
	private static final int TOUCH = 6;

	/** One box. Sizes are in HUD units and include the box's own scale. */
	public static final class Box {
		private final Span across = new Span();
		private final Span down = new Span();
		private HudPosition position;
		private boolean on;
		private double scale;
		private boolean placed;
		private int room;

		/** The full size is the most the box usually takes up. The layout goes by that, whatever the box shows right now. */
		public void show(HudPosition position, double scale, int width, int height, int fullWidth, int fullHeight) {
			on = true;
			this.position = position;
			this.scale = scale;
			across.size = scaled(width);
			across.full = scaled(fullWidth);
			down.size = scaled(height);
			down.full = scaled(fullHeight);
		}

		/** For a box that is off. It has no place then. */
		public void hide() {
			on = false;
		}

		private int scaled(int size) {
			return (int) Math.ceil(size * scale);
		}

		/** Whether there is something to see. A box that is on keeps its place while it has nothing to show. */
		public boolean shown() {
			return on && across.size > 0;
		}

		public double scale() { return scale; }
		public int x() { return across.at; }
		public int y() { return down.at; }
		public int width() { return across.size; }
		public int height() { return down.size; }

		/** The space that is kept free for this box, for the most it can show. */
		public int left() { return across.from; }
		public int top() { return down.from; }
		public int fullWidth() { return across.full; }
		public int fullHeight() { return down.full; }

		/** Whether the lower edge stays where it is when the box shows more. */
		public boolean growsUp() { return down.keeps == Anchor.END; }

		/** How wide the box can get where it is without covering something. */
		public int room() { return room; }
	}

	/** A box in one direction: where it starts and its size, now and at the most, and the end that stays when that changes. */
	private static final class Span {
		private int at;
		private int size;
		private int from;
		private int full;
		private Anchor keeps = Anchor.START;
		/** The part of the screen that the box goes along with when the window gets bigger or smaller. */
		private Anchor anchor = Anchor.START;

		private void put(int from, Anchor keeps) {
			this.from = from;
			this.keeps = keeps;
			anchor = keeps;
			at = keeps == Anchor.END ? from + full - size : from;
		}
	}

	private final Box[] boxes;
	/** Left, top, right and bottom of everything that has its place: parts of the game, what others draw, then moved boxes, then the rest. */
	private final int[][] taken;
	private int count;
	private final int[][] others = new int[OTHERS][4];
	/** Where the moved boxes end in that list. */
	private int moved;
	private boolean aroundMoved;
	/** How many of the others the boxes go around in this try, and how many the box that is being placed goes around. */
	private int kept;
	private int around;
	private boolean noRoom;
	/** How far the box that is being placed stays away from the others. */
	private int gap = GAP;
	private int screenWidth;
	private int screenHeight;
	private int hotbarLeft;
	private int chat;
	/** Where the boxes under each other on the left end, and how far to the right they reach. */
	private int columnEnd;
	private int columnRight;
	/** The box the player is dragging. The others do not give way to it until it is dropped. */
	private Box held;
	/** Where {@link #along} wants the dragged box. */
	private int lined;

	public HudLayout(int boxes) {
		this.boxes = new Box[boxes];
		for (int i = 0; i < boxes; i++) this.boxes[i] = new Box();
		taken = new int[boxes + PARTS][4];
	}

	public Box box(int index) {
		return boxes[index];
	}

	/**
	 * Keeps the boxes off what is drawn there where they have room elsewhere, until this is called again for the same thing.
	 * Nothing is kept free without a width. The unit of the place is given in HUD units.
	 */
	public void keepFree(int what, float unit, int left, int top, int right, int bottom) {
		if (left < right) set(others[what], (int) Math.floor(left * unit), (int) Math.floor(top * unit), (int) Math.ceil(right * unit), (int) Math.ceil(bottom * unit));
		else set(others[what], 0, 0, 0, 0);
	}

	/**
	 * Places every box. The game's GUI unit is given in HUD units. The off hand has its slot beside the hotbar, and the attack
	 * indicator can be on the other side.
	 */
	public void place(int screenWidth, int screenHeight, float gameUnit, boolean leftHanded, boolean indicator) {
		this.screenWidth = screenWidth;
		this.screenHeight = screenHeight;
		count = 0;
		int middle = screenWidth / 2;
		int hotbar = Math.round(HOTBAR * gameUnit);
		int offHand = Math.round(OFF_HAND * gameUnit);
		int other = indicator ? Math.round(INDICATOR * gameUnit) : hotbar;
		hotbarLeft = middle - (leftHanded ? other : offHand);
		chat = screenHeight - Math.round(CHAT * gameUnit);
		take(middle - hotbar, screenHeight - Math.round(BARS_HEIGHT * gameUnit), middle + hotbar, screenHeight);
		take(hotbarLeft, screenHeight - Math.round(SIDES_HEIGHT * gameUnit), middle + (leftHanded ? offHand : other), screenHeight);
		for (int[] o : others) take(o[0], o[1], o[2], o[3]);
		// Boxes over each other would be worse than one over the subtitles, or even over the sidebar.
		if (!settle(OTHERS) && !settle(SUBTITLES)) settle(0);
	}

	/** Goes around the first few of what others draw. False if a box found no room at all. It is where it starts out then, whatever is there. */
	private boolean settle(int most) {
		kept = most;
		count = PARTS;
		columnEnd = MARGIN - GAP;
		columnRight = 0;
		noRoom = false;

		for (Box b : boxes) {
			b.placed = !b.on || !b.position.isDefault();
			if (!b.on || !b.placed) continue;
			asSet(b);
			if (b != held) take(b);
		}
		moved = count;
		settle(Anchor.START, Anchor.START);
		settle(Anchor.END, Anchor.START);
		settle(Anchor.CENTER, Anchor.END);
		settle(Anchor.START, Anchor.END);
		for (Box b : boxes) if (!b.placed) asSet(b);
		return !noRoom;
	}

	/** Places the boxes that start out at these edges, from the edge inwards. */
	private void settle(Anchor h, Anchor v) {
		for (Box b; (b = next(h, v)) != null; ) {
			// A box covers what others draw only where there is no other way, and one that the player moved only after that.
			if (settle(b, true, kept) || settle(b, true, Math.min(kept, SUBTITLES)) || settle(b, true, 0) || settle(b, false, 0)) continue;
			noRoom = true;
			asSet(b);
		}
	}

	private Box next(Anchor h, Anchor v) {
		Box out = null;
		for (Box b : boxes) {
			if (b.placed || b.position.h() != h || b.position.v() != v) continue;
			if (out == null || Math.abs(b.position.dy()) < Math.abs(out.position.dy())) out = b;
		}
		return out;
	}

	/**
	 * First where the box starts out, which is below the chat on the left. Then under the boxes on the left, then in the upper right, then beside
	 * the ones on the left. The lower right stays empty.
	 */
	private boolean settle(Box b, boolean aroundMoved, int around) {
		this.aroundMoved = aroundMoved;
		this.around = around;
		int lowest = screenHeight - MARGIN - b.down.full;
		boolean home = switch (b.position.h()) {
			case START -> b.position.v() == Anchor.END && find(b, MARGIN, lowest, true, chat, Anchor.START);
			case CENTER -> find(b, hotbarLeft - MARGIN - b.across.full, lowest, true, chat, Anchor.END);
			case END -> upperRight(b);
		};
		if (home) b.across.anchor = b.position.h();
		return home || column(b) || upperRight(b) || find(b, columnRight + GAP, MARGIN, false, lowest, Anchor.START);
	}

	private boolean column(Box b) {
		if (!find(b, MARGIN, columnEnd + GAP, false, screenHeight, Anchor.START)) return false;
		columnEnd = b.down.from + b.down.full;
		columnRight = Math.max(columnRight, b.across.from + b.across.full);
		return true;
	}

	/** At the edge of the screen, closer to the others if it has to be, or where a sidebar or a map leaves no room there, beside what is there. */
	private boolean upperRight(Box b) {
		int lowest = screenHeight * 2 / 3, edge = screenWidth - MARGIN - b.across.full, last = Math.min(screenHeight / 2, lowest - b.down.full);
		if (find(b, edge, MARGIN, false, last, Anchor.END)) return true;
		gap = 0;
		boolean close = find(b, edge, MARGIN, false, last, Anchor.END);
		gap = GAP;
		if (close) return true;
		for (int right = leftOf(screenWidth - MARGIN, lowest); right - b.across.full > screenWidth / 2; right = leftOf(right, lowest)) {
			if (find(b, right - b.across.full, MARGIN, false, last, Anchor.END)) return true;
		}
		return false;
	}

	/** The next place to the left of this one that is right beside something in the upper part of the screen. */
	private int leftOf(int right, int lowest) {
		int next = 0;
		for (int i = GAME_PARTS; i < count; i++) {
			int[] t = taken[i];
			if (i >= GAME_PARTS + around && i < PARTS || t[1] >= lowest || t[0] - GAP >= right) continue;
			next = Math.max(next, t[0] - GAP);
		}
		return next;
	}

	/** Goes up or down from here until nothing is in the way, but not past {@code last}. False if there is no room. */
	private boolean find(Box b, int left, int top, boolean up, int last, Anchor keeps) {
		int right = left + b.across.full, height = b.down.full;
		if (left < 0 || right > screenWidth) return false;
		for (int[] in; (in = inTheWay(left, top, right, top + height)) != null; ) top = up ? in[1] - gap - height : in[3] + gap;
		if (top < 0 || top + height > screenHeight || (up ? top < last : top > last)) return false;
		b.across.put(left, keeps);
		b.down.put(top, up ? Anchor.END : Anchor.START);
		b.room = room(left, top, right, top + height, keeps);
		b.placed = true;
		take(b);
		return true;
	}

	private int[] inTheWay(int left, int top, int right, int bottom) {
		for (int i = 0; i < count; i++) {
			boolean byPlayer = i >= PARTS && i < moved;
			if (byPlayer && !aroundMoved || i >= GAME_PARTS + around && i < PARTS) continue;
			int gap = byPlayer ? -TOUCH : this.gap;
			int[] t = taken[i];
			if (left < t[2] + gap && t[0] < right + gap && top < t[3] + gap && t[1] < bottom + gap) return t;
		}
		return null;
	}

	/** How far it is to the next thing on the side where the box grows. */
	private int room(int left, int top, int right, int bottom, Anchor keeps) {
		int room = screenWidth - 2 * MARGIN;
		for (int i = 0; i < count; i++) {
			int[] t = taken[i];
			if (t[1] >= bottom || top >= t[3]) continue;
			if (keeps == Anchor.END && t[2] <= left + TOUCH) room = Math.min(room, right - t[2] - GAP);
			if (keeps == Anchor.START && t[0] >= right - TOUCH) room = Math.min(room, t[0] - left - GAP);
		}
		return room;
	}

	/** Where the player or the box itself says, whatever is there. */
	private void asSet(Box b) {
		HudPosition p = b.position;
		b.across.put(p.x(screenWidth, b.across.full, b.across.full), p.keepsX());
		b.down.put(p.y(screenHeight, b.down.full, b.down.full), p.keepsY());
		b.across.anchor = p.h();
		b.down.anchor = p.v();
		b.across.at = p.x(screenWidth, b.across.size, b.across.full);
		b.down.at = p.y(screenHeight, b.down.size, b.down.full);
		b.room = screenWidth;
		b.placed = true;
	}

	private void take(Box b) {
		take(b.across.from, b.down.from, b.across.from + b.across.full, b.down.from + b.down.full);
	}

	private void take(int left, int top, int right, int bottom) {
		set(taken[count++], left, top, right, bottom);
	}

	private static void set(int[] t, int left, int top, int right, int bottom) {
		t[0] = left;
		t[1] = top;
		t[2] = right;
		t[3] = bottom;
	}

	/**
	 * Moves a box to where the player drags it, given by the left and the top edge of the space that is kept free for it. Near
	 * another box it takes the edge of that one, or the usual space beside it, if that is no further away than {@code reach}.
	 * The two then stay together in every window size.
	 */
	public void drag(Box b, int x, int y, int reach) {
		held = b;
		Box beside = along(b, true, x, y, reach);
		if (beside != null) x = lined;
		Box above = along(b, false, y, x, reach);
		if (above != null) y = lined;
		// The middle of the screen must not pull it out of line again.
		HudPosition p = b.position;
		p.moveTo(x, y, screenWidth, screenHeight, b.across.full, b.down.full, beside == null ? reach : 0, above == null ? reach : 0);
		Box h = beside != null || p.snappedX() ? beside : above;
		Box v = above != null || p.snappedY() ? above : beside;
		p.countFrom(h == null ? p.h() : h.across.anchor, v == null ? p.v() : v.down.anchor, screenWidth, screenHeight, b.across.full, b.down.full);
	}

	/**
	 * Moves a box a little with the keyboard. Close to the edge of the screen there are only two places, right at it and with the
	 * usual gap, so there it goes on to the next one.
	 */
	public void nudge(Box b, int dx, int dy) {
		int x = b.left(), y = b.top();
		for (int far = 1; far <= MARGIN + 1; far++) {
			drag(b, x + far * dx, y + far * dy, 0);
			if (b.position.x(screenWidth, b.across.full, b.across.full) != x || b.position.y(screenHeight, b.down.full, b.down.full) != y) break;
		}
		drop();
	}

	/** The player let go of the box. */
	public void drop() {
		held = null;
	}

	/** The box that has the nearest place in line with it, or null. */
	private Box along(Box dragged, boolean sideways, int at, int beside, int reach) {
		Span own = sideways ? dragged.across : dragged.down;
		int depth = (sideways ? dragged.down : dragged.across).full;
		Box best = null;
		int closest = reach + 1;
		for (Box b : boxes) {
			Span s = sideways ? b.across : b.down, other = sideways ? b.down : b.across;
			if (b == dragged || !b.shown() || beside >= other.from + other.full + NEIGHBOR || other.from >= beside + depth + NEIGHBOR) continue;
			// With the anchor of this one, the dragged box keeps this edge. In line with another edge, the texts would soon be out of line.
			Anchor keeps = s.anchor == Anchor.END ? Anchor.END : Anchor.START;
			int end = s.from + s.full;
			// Off its corner, a box is neither beside this one nor above or below it.
			boolean faces = beside < other.from + other.full && other.from < beside + depth;
			for (int i = faces ? 0 : 2; i < 3; i++) {
				if (i == 2 && s.keeps != keeps) continue;
				int place = i == 0 ? s.from - GAP - own.full : i == 1 ? end + GAP : keeps == Anchor.END ? end - own.full : s.from;
				if (Math.abs(place - at) >= closest) continue;
				closest = Math.abs(place - at);
				lined = place;
				best = b;
			}
		}
		return best;
	}
}
