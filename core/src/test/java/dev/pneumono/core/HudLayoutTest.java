package dev.pneumono.core;

import dev.pneumono.core.HudPosition.Anchor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the layout with boxes like the client's in every window size people use, and in thousands they don't. */
class HudLayoutTest {
	/** Name, default place, and the size it usually has and the most it has. */
	private record Kind(String name, Anchor h, Anchor v, int dx, int dy, int width, int height, int fullWidth, int fullHeight) {}

	private static final List<Kind> KINDS = List.of(
			new Kind("fps", Anchor.START, Anchor.START, 4, 4, 48, 14, 92, 14),
			new Kind("cps", Anchor.END, Anchor.START, -4, 96, 52, 14, 58, 14),
			new Kind("coordinates", Anchor.START, Anchor.START, 4, 55, 100, 24, 136, 24),
			new Kind("ping", Anchor.START, Anchor.START, 4, 21, 34, 14, 40, 14),
			new Kind("tps", Anchor.START, Anchor.START, 4, 38, 52, 14, 52, 14),
			new Kind("clock", Anchor.END, Anchor.START, -4, 79, 32, 14, 32, 14),
			new Kind("keystrokes", Anchor.END, Anchor.START, -4, 4, 62, 72, 62, 72),
			new Kind("items", Anchor.CENTER, Anchor.END, -210, -4, 42, 20, 114, 20),
			new Kind("sprint", Anchor.START, Anchor.END, 4, -4, 58, 14, 64, 14));
	private static final int ALL = (1 << KINDS.size()) - 1;
	private static final int[][] WINDOWS = {{854, 480}, {1024, 768}, {1280, 720}, {1280, 800}, {1280, 1024}, {1366, 768}, {1440, 900}, {1600, 900}, {1680, 1050},
			{1920, 1017}, {1920, 1080}, {1920, 1200}, {2560, 1080}, {2560, 1377}, {2560, 1440}, {2560, 1600}, {3440, 1440}, {3840, 2160}, {960, 1080}, {720, 1280}};

	private final HudPosition[] positions = KINDS.stream().map(k -> new HudPosition(k.h, k.v, k.dx, k.dy)).toArray(HudPosition[]::new);
	private final double[] scales = new double[KINDS.size()];
	private final HudLayout layout = new HudLayout(KINDS.size());
	private int width;
	private int height;
	private int gameWidth;
	private int gameHeight;
	private float unit;
	private boolean leftHanded;
	private boolean indicator;

	HudLayoutTest() {
		Arrays.fill(scales, 1);
	}

	private void window(int[] size, int guiScale) {
		int auto = Math.max(1, Math.min(size[0] / 320, size[1] / 240));
		int gui = guiScale == 0 ? auto : Math.min(guiScale, auto);
		float ui = UiScale.of(gui, size[0], size[1]);
		gameWidth = (size[0] + gui - 1) / gui;
		gameHeight = (size[1] + gui - 1) / gui;
		width = UiScale.units(gameWidth, ui);
		height = UiScale.units(gameHeight, ui);
		unit = 1 / ui;
	}

	/** Lays out the boxes whose bit is set, at the size they usually have or at the most they can have. */
	private void place(int on, boolean full) {
		for (int i = 0; i < KINDS.size(); i++) {
			Kind k = KINDS.get(i);
			if ((on >> i & 1) == 0) layout.box(i).hide();
			else layout.box(i).show(positions[i], scales[i], full ? k.fullWidth : k.width, full ? k.fullHeight : k.height, k.fullWidth, k.fullHeight);
		}
		layout.place(width, height, unit, leftHanded, indicator);
	}

	private HudLayout.Box box(String name) {
		for (int i = 0; i < KINDS.size(); i++) if (KINDS.get(i).name.equals(name)) return layout.box(i);
		throw new AssertionError(name);
	}

	/** What covers what, or nothing. */
	private List<String> problems() {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < KINDS.size(); i++) {
			HudLayout.Box a = layout.box(i);
			if (!a.shown()) continue;
			if (a.x() < 0 || a.y() < 0 || a.x() + a.width() > width || a.y() + a.height() > height) out.add(KINDS.get(i).name + " leaves the screen");
			if (hits(a, -91, 91, 50) || hits(a, leftHanded ? 91 : -120, leftHanded ? 120 : -91, 24)) out.add(KINDS.get(i).name + " covers the hotbar");
			if (indicator && hits(a, leftHanded ? -113 : 97, leftHanded ? -95 : 115, 20)) out.add(KINDS.get(i).name + " covers the attack indicator");
			for (int j = 0; j < i; j++) {
				HudLayout.Box b = layout.box(j);
				if (b.shown() && a.x() < b.x() + b.width() && b.x() < a.x() + a.width() && a.y() < b.y() + b.height() && b.y() < a.y() + a.height()) {
					out.add(KINDS.get(i).name + " covers " + KINDS.get(j).name);
				}
			}
		}
		return out;
	}

	/** Whether a box covers a part of the game's own HUD, given in the game's units from the middle of the screen. One unit off is rounding. */
	private boolean hits(HudLayout.Box a, int from, int to, int high) {
		double middle = width / 2.0;
		return a.x() < middle + to * unit - 1 && a.x() + a.width() > middle + from * unit + 1 && a.y() + a.height() > height - high * unit + 1;
	}

	private String where(int on) {
		return width + "x" + height + " units, " + Integer.toBinaryString(on) + ", left-handed " + leftHanded + ", indicator " + indicator;
	}

	@Test void nothingCoversAnythingInAnyUsualWindow() {
		for (int[] size : WINDOWS) {
			for (int gui = 0; gui <= 4; gui++) {
				window(size, gui);
				for (int on = 0; on <= ALL; on++) {
					place(on, true);
					assertEquals(List.of(), problems(), size[0] + "x" + size[1] + " with GUI scale " + gui + ": " + where(on));
				}
			}
		}
	}

	private int bits(String... names) {
		int out = 0;
		for (String name : names) out |= 1 << KINDS.indexOf(KINDS.stream().filter(k -> k.name.equals(name)).findFirst().orElseThrow());
		return out;
	}

	@Test void leftHandedPlayersAndTheHotbarIndicatorGetRoomToo() {
		for (int option = 1; option < 4; option++) {
			leftHanded = (option & 1) == 1;
			indicator = (option & 2) == 2;
			for (int[] size : WINDOWS) {
				window(size, 0);
				for (int on = 0; on <= ALL; on++) {
					place(on, true);
					assertEquals(List.of(), problems(), size[0] + "x" + size[1] + ": " + where(on));
				}
			}
		}
	}

	@Test void aTinyWindowHasRoomForTheUsualBoxes() {
		window(new int[] {640, 480}, 0);
		for (int on = 0; on <= ALL; on++) {
			place(on, true);
			assertEquals(List.of(), problems(), where(on));
		}
	}

	@Test void biggerBoxesPushTheOthersAway() {
		Random random = new Random(7);
		for (int i = 0; i < 20_000; i++) {
			window(new int[] {2560, 1440}, 0);
			for (int k = 0; k < scales.length; k++) scales[k] = 0.5 + random.nextInt(21) * 0.05;
			int on = random.nextInt(ALL + 1);
			place(on, true);
			assertEquals(List.of(), problems(), where(on) + " at " + Arrays.toString(scales));
		}
	}

	/** Xaero's Minimap and others draw a map in a corner, 70 to 100 of the game's units wide and with a line of text. */
	@Test void aMinimapInAnyCornerStaysFree() {
		for (int[] size : WINDOWS) {
			for (int gui = 0; gui <= 4; gui++) {
				window(size, gui);
				int wide = Math.round(75 * unit), high = Math.round(87 * unit);
				for (int corner = 0; corner < 4; corner++) {
					int left = corner % 2 == 0 ? 0 : width - wide, top = corner < 2 ? 0 : height - high;
					layout.keepFree(HudLayout.MINIMAP, 1, left, top, left + wide, top + high);
					for (int on : new int[] {bits("fps"), bits("fps", "clock", "keystrokes", "sprint"), bits("fps", "cps", "ping", "coordinates", "clock")}) {
						place(on, true);
						assertEquals(List.of(), problems(), size[0] + "x" + size[1] + " with GUI scale " + gui + ", map in corner " + corner + ": " + where(on));
						for (int i = 0; i < KINDS.size(); i++) {
							HudLayout.Box b = layout.box(i);
							assertFalse(b.shown() && b.x() < left + wide && left < b.x() + b.width() && b.y() < top + high && top < b.y() + b.height(),
									KINDS.get(i).name + " is on the map in corner " + corner + " in " + size[0] + "x" + size[1] + " with GUI scale " + gui + ": " + where(on));
						}
					}
				}
			}
		}
		// Without the map everything is back in its place.
		window(new int[] {1920, 1080}, 0);
		layout.keepFree(HudLayout.MINIMAP, 1, 0, 0, 0, 0);
		place(bits("fps"), true);
		assertEquals(4, box("fps").x());
		assertEquals(4, box("fps").y());
	}

	/**
	 * Uku's Armor HUD on the left of the hotbar is right where the item counter would be. Our packs put it on the right.
	 */
	@Test void theOthersGoAroundTheArmor() {
		for (int[] size : WINDOWS) {
			for (int gui = 0; gui <= 4; gui++) {
				for (boolean right : new boolean[] {false, true}) {
					window(size, gui);
					int middle = gameWidth / 2;
					int[] armor = right ? new int[] {middle + 98, gameHeight - 31, middle + 180, gameHeight} : new int[] {middle - 209, gameHeight - 22, middle - 98, gameHeight};
					layout.keepFree(HudLayout.ARMOR, unit, armor[0], armor[1], armor[2], armor[3]);
					place(right ? ALL : bits("fps", "items", "sprint", "clock"), true);
					String where = size[0] + "x" + size[1] + " with GUI scale " + gui + (right ? ", right" : ", left");
					assertEquals(List.of(), problems(), where);
					assertEquals(List.of(), over(armor), "over the armor at " + where);
				}
			}
		}
	}

	/** Pinned lines of the F3 screen on both sides, MiniHUD below ours or FPS Display in the corner, in the game's units. */
	@Test void linesOfOthersStayFree() {
		int[][] places = new int[HudLayout.FPS_DISPLAY + 1][];
		for (int[] size : WINDOWS) {
			window(size, 0);
			places[HudLayout.LINES_LEFT] = new int[] {0, 0, 150, 30};
			places[HudLayout.LINES_RIGHT] = new int[] {gameWidth - 130, 0, gameWidth, 20};
			places[HudLayout.MINIHUD] = new int[] {4, 4, 90, 40};
			places[HudLayout.FPS_DISPLAY] = new int[] {2, 2, 48, 11};
			for (int what = 0; what < places.length; what++) {
				int[] at = places[what];
				layout.keepFree(what, unit, at[0], at[1], at[2], at[3]);
				for (int on : new int[] {bits("fps"), bits("fps", "clock", "keystrokes", "sprint"), bits("fps", "cps", "ping", "coordinates", "clock")}) {
					place(on, true);
					assertEquals(List.of(), problems(), size[0] + "x" + size[1] + ", text " + what + ": " + where(on));
					assertEquals(List.of(), over(at), "over text " + what + " at " + size[0] + "x" + size[1] + ": " + where(on));
				}
				layout.keepFree(what, unit, 0, 0, 0, 0);
			}
		}
		place(bits("fps"), true);
		assertEquals(4, box("fps").x());
		assertEquals(4, box("fps").y());
	}

	/** With the arrow keys, a box gets from one corner to the other and back, and never stays where it is. */
	@Test void arrowKeysMoveABoxEverywhere() {
		window(new int[] {1920, 1080}, 0);
		int on = bits("fps");
		place(on, true);
		HudLayout.Box fps = box("fps");
		for (int way = 1; way >= -1; way -= 2) {
			int steps = 0;
			for (int last = Integer.MIN_VALUE; fps.left() != last; steps++) {
				last = fps.left();
				layout.nudge(fps, way, 0);
				place(on, true);
				assertTrue((fps.left() - last) * way >= 0, "went back from " + last + " to " + fps.left());
				assertTrue(Math.abs(fps.left() - last) <= 5, "jumped from " + last + " to " + fps.left());
			}
			assertEquals(way > 0 ? width - fps.fullWidth() : 0, fps.left(), "stuck after " + steps + " steps");
			for (int last = Integer.MIN_VALUE; fps.top() != last; ) {
				last = fps.top();
				layout.nudge(fps, 0, way);
				place(on, true);
			}
			assertEquals(way > 0 ? height - fps.fullHeight() : 0, fps.top(), "stuck on the way up or down");
		}
	}

	/** A minimap with its line of text where it starts out, and the longest sidebar that a server can have, in the game's units. */
	private int[][] mapAndSidebar() {
		int[][] both = {{0, 0, 75, 87}, new int[4]};
		new SidebarPlace(0, 0, 1).covers(both[1], gameWidth, gameHeight, 15);
		layout.keepFree(HudLayout.MINIMAP, unit, 0, 0, 75, 87);
		layout.keepFree(HudLayout.SIDEBAR, unit, both[1][0], both[1][1], both[1][2], both[1][3]);
		return both;
	}

	/** Which boxes cover this. One unit off is rounding. */
	private List<String> over(int[] other) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < KINDS.size(); i++) {
			HudLayout.Box b = layout.box(i);
			if (b.shown() && b.x() < other[2] * unit && other[0] * unit < b.x() + b.width() && b.y() + 1 < other[3] * unit && other[1] * unit < b.y() + b.height()) out.add(KINDS.get(i).name);
		}
		return out;
	}

	@Test void nothingCoversTheSidebarOrAMinimapWhereThereIsRoom() {
		for (int[] size : new int[][] {{1280, 720}, {1366, 768}, {1600, 900}, {1920, 1080}, {2560, 1440}, {3440, 1440}, {3840, 2160}}) {
			window(size, 0);
			int[][] others = mapAndSidebar();
			for (int on = 0; on <= ALL; on++) {
				place(on, true);
				assertEquals(List.of(), problems(), size[0] + "x" + size[1] + ": " + where(on));
				// Any six boxes have room beside both. With more of them, one can end up over the end of a sidebar this long.
				if (Integer.bitCount(on) > 6) continue;
				assertEquals(List.of(List.of(), List.of()), List.of(over(others[0]), over(others[1])), "over the map and over the sidebar at " + size[0] + "x" + size[1] + ": " + where(on));
			}
		}
	}

	/** In the launcher's small window there is not enough room for everything. Boxes over each other would be the worst of all. */
	@Test void inASmallWindowTheOtherBoxesCountMoreThanTheSidebar() {
		window(new int[] {854, 480}, 0);
		int[][] others = mapAndSidebar();
		for (int on = 0; on <= ALL; on++) {
			place(on, true);
			assertEquals(List.of(), problems(), where(on));
		}
		for (int on : new int[] {bits("fps", "cps", "ping", "coordinates"), bits("fps", "coordinates", "keystrokes", "clock"), bits("fps", "ping", "tps", "clock", "cps")}) {
			place(on, true);
			assertEquals(List.of(List.of(), List.of()), List.of(over(others[0]), over(others[1])), "over the map and over the sidebar: " + where(on));
		}
		layout.keepFree(HudLayout.MINIMAP, 1, 0, 0, 0, 0);
		for (int on = 0; on <= ALL; on++) {
			if (Integer.bitCount(on) > 4) continue;
			place(on, true);
			assertEquals(List.of(), over(others[1]), "over the sidebar, although any four boxes have room beside it: " + where(on));
		}
	}

	/** The game shows the icons of good potions in the upper right corner, and those of bad ones in a row below. */
	@Test void theKeysGoBelowThePotions() {
		for (int[] size : WINDOWS) {
			for (int gui = 0; gui <= 4; gui++) {
				for (int high : new int[] {25, 51}) {
					window(size, gui);
					int[] icons = {gameWidth - 50, 0, gameWidth, high};
					layout.keepFree(HudLayout.POTIONS, unit, icons[0], icons[1], icons[2], icons[3]);
					place(bits("fps", "ping", "keystrokes", "cps", "clock"), true);
					String where = size[0] + "x" + size[1] + " with GUI scale " + gui;
					assertEquals(List.of(), problems(), where);
					assertEquals(List.of(), over(icons), "over the potions at " + where);
					assertEquals(List.of(width - 4, Math.max((int) Math.ceil(high * unit) + 3, 4)), List.of(box("keystrokes").x() + 62, box("keystrokes").y()), "right below them at " + where);
				}
			}
		}
		window(new int[] {2560, 1440}, 0);
		layout.keepFree(HudLayout.POTIONS, unit, gameWidth - 25, 0, gameWidth, 25);
		place(bits("keystrokes", "cps", "clock"), true);
		int below = (int) Math.ceil(25 * unit) + 3;
		assertEquals(List.of(below, below + 75, below + 92), List.of(box("keystrokes").y(), box("clock").y(), box("cps").y()), "below each other");
	}

	/** A sidebar in the middle of the right edge often leaves too little room above it for the keys. They are beside the others then, and not on the left. */
	@Test void theKeysStayOnTheRightNextToASidebar() {
		for (int gui = 0; gui <= 4; gui++) {
			for (int lines : new int[] {4, 7, 11, 15}) {
				for (int high : new int[] {0, 25, 51}) {
					window(new int[] {2560, 1440}, gui);
					int[] sidebar = new int[4], icons = {gameWidth - 50, 0, gameWidth, high};
					new SidebarPlace(0, 0, 1).covers(sidebar, gameWidth, gameHeight, lines);
					layout.keepFree(HudLayout.SIDEBAR, unit, sidebar[0], sidebar[1], sidebar[2], sidebar[3]);
					layout.keepFree(HudLayout.POTIONS, unit, icons[0], icons[1], high == 0 ? 0 : icons[2], icons[3]);
					place(bits("fps", "ping", "keystrokes", "cps", "clock"), true);
					String where = "GUI scale " + gui + ", " + lines + " lines, potions " + high;
					assertEquals(List.of(), problems(), where);
					assertEquals(List.of(List.of(), List.of()), List.of(over(sidebar), high == 0 ? List.of() : over(icons)), where);
					for (String name : List.of("keystrokes", "cps", "clock")) {
						assertTrue(box(name).x() > width / 2 && box(name).y() <= height / 2 && box(name).y() + box(name).height() <= height * 2 / 3, name + " is at " + box(name).x() + ", " + box(name).y() + " of " + width + "x" + height + " with " + where);
					}
				}
			}
		}
	}

	/** The place of five of the game's subtitles, as wide as most of them are, in the game's units. */
	private int[] subtitles() {
		int[] area = {gameWidth - 120, gameHeight - 80, gameWidth, gameHeight - 30};
		layout.keepFree(HudLayout.SUBTITLES, unit, area[0], area[1], area[2], area[3]);
		return area;
	}

	@Test void subtitlesStayFreeButNotAtTheCostOfTheSidebar() {
		for (int[] size : WINDOWS) {
			window(size, 0);
			String at = " at " + size[0] + "x" + size[1];
			layout.keepFree(HudLayout.MINIMAP, 1, 0, 0, 0, 0);
			layout.keepFree(HudLayout.SIDEBAR, 1, 0, 0, 0, 0);
			int[] subtitles = subtitles();
			for (int on = 0; on <= ALL; on++) {
				place(on, true);
				assertEquals(List.of(), problems(), where(on) + at);
				assertEquals(List.of(), over(subtitles), "over the subtitles: " + where(on) + at);
			}
			int[] covered = new int[2];
			int[][] others = mapAndSidebar();
			for (int with = 0; with < 2; with++) {
				if (with == 1) subtitles();
				else layout.keepFree(HudLayout.SUBTITLES, 1, 0, 0, 0, 0);
				for (int on = 0; on <= ALL; on++) {
					place(on, true);
					assertEquals(List.of(), problems(), where(on) + at);
					covered[with] += over(others[0]).size() + over(others[1]).size();
				}
			}
			assertTrue(covered[1] <= covered[0], "with subtitles, boxes cover the map or the sidebar " + covered[1] + " times instead of " + covered[0] + at);
		}
	}

	@Test void aMinimapDoesNotMoveWhatThePlayerPutThere() {
		window(new int[] {2560, 1440}, 0);
		int on = bits("fps", "ping");
		place(on, false);
		drag("fps", 60, 60);
		layout.drop();
		mapAndSidebar();
		place(on, false);
		assertEquals(List.of(60, 60), List.of(box("fps").x(), box("fps").y()));
		assertEquals(Math.ceil(87 * unit) + 3, box("ping").y(), "under the map, like a box under another one");
	}

	/** A longer text or one more potion moves the free edge of its own box, and nothing else. */
	@Test void nothingJumpsWhenABoxShowsMore() {
		for (int[] size : WINDOWS) {
			window(size, 0);
			for (int on = 0; on <= ALL; on++) {
				place(on, false);
				int[][] before = new int[KINDS.size()][];
				for (int i = 0; i < before.length; i++) {
					HudLayout.Box b = layout.box(i);
					before[i] = new int[] {b.x(), b.y(), b.x() + b.width(), b.y() + b.height()};
				}
				place(on, true);
				for (int i = 0; i < before.length; i++) {
					HudLayout.Box b = layout.box(i);
					if (!b.shown()) continue;
					assertTrue(b.x() == before[i][0] || b.x() + b.width() == before[i][2], KINDS.get(i).name + " jumped sideways in " + where(on));
					assertTrue(b.y() == before[i][1] || b.y() + b.height() == before[i][3], KINDS.get(i).name + " jumped up or down in " + where(on));
				}
			}
		}
	}

	/** The user wants nothing there, and that also holds where a server's sidebar, potions and a minimap leave little room elsewhere. */
	@Test void theLowerRightStaysEmpty() {
		for (int[] size : WINDOWS) {
			for (int gui = 0; gui <= 4; gui++) {
				window(size, gui);
				for (int around = 0; around < 3; around++) {
					if (around == 1) layout.keepFree(HudLayout.POTIONS, unit, gameWidth - 50, 0, gameWidth, 51);
					if (around == 2) mapAndSidebar();
					for (int on = 0; on <= ALL; on++) {
						place(on, true);
						assertEquals(List.of(), problems(), size[0] + "x" + size[1] + " with GUI scale " + gui + ": " + where(on));
						for (int i = 0; i < KINDS.size(); i++) {
							HudLayout.Box b = layout.box(i);
							assertFalse(b.shown() && b.x() > width / 2 && b.y() + b.height() > height * 2 / 3, KINDS.get(i).name + " is in the lower right: " + where(on) + ", " + around);
						}
					}
				}
				for (int what : new int[] {HudLayout.POTIONS, HudLayout.MINIMAP, HudLayout.SIDEBAR}) layout.keepFree(what, 1, 0, 0, 0, 0);
			}
		}
	}

	@Test void aBoxStaysWhereThePlayerDropsItEvenOnItsDefaultPlace() {
		window(new int[] {640, 480}, 0);
		int on = bits("clock");
		layout.keepFree(HudLayout.LINES_RIGHT, 1, width / 2, 0, width, height * 2 / 3);
		place(on, false);
		HudLayout.Box clock = box("clock");
		assertEquals(4, clock.x(), "no room in the corner, so it starts out on the left");
		int x = width - 4 - clock.width();
		HudPosition position = positions[KINDS.stream().map(Kind::name).toList().indexOf("clock")];
		position.moveTo(x, 4, width, height, clock.fullWidth(), clock.fullHeight(), 4, 4);
		place(on, false);
		assertEquals(List.of(x, 4), List.of(clock.x(), clock.y()));
		position.reset();
		place(on, false);
		assertEquals(4, clock.x());
	}

	@Test void aColumnHasNoEmptyRowsForBoxesThatAreOff() {
		window(new int[] {2560, 1440}, 0);
		place(bits("fps", "tps", "coordinates"), true);
		assertEquals(List.of(4, 21, 38), List.of(box("fps").y(), box("tps").y(), box("coordinates").y()));
		// The keys, the time and the clicks have the right side, in this order.
		place(bits("fps", "keystrokes", "cps", "clock"), true);
		for (String name : List.of("keystrokes", "cps", "clock")) assertEquals(width - 4, box(name).x() + box(name).width(), name);
		assertEquals(List.of(4, 79, 96), List.of(box("keystrokes").y(), box("clock").y(), box("cps").y()));
		place(bits("fps", "clock", "cps"), true);
		assertEquals(List.of(4, 21), List.of(box("clock").y(), box("cps").y()));
		place(bits("items"), true);
		assertEquals(height - 4, box("items").y() + box("items").height());
	}

	/** The chat is 320 of the game's units wide. In a window with room for it, no box is where its lowest three lines are. */
	@Test void theLowestChatLinesStayFree() {
		for (int[] size : WINDOWS) {
			for (int gui = 0; gui <= 6; gui++) {
				window(size, gui);
				if (height < 360) continue;
				for (int on = 0; on <= ALL; on++) {
					if ((on & bits("keystrokes")) != 0) continue;
					place(on, true);
					for (String name : List.of("items", "sprint")) {
						HudLayout.Box b = box(name);
						assertFalse(b.shown() && b.x() < 320 * unit && b.y() + b.height() > height - 67 * unit + 1 && b.y() < height - 40 * unit - 1,
								name + " is under the chat: " + size[0] + "x" + size[1] + " with GUI scale " + gui + ": " + where(on));
					}
				}
			}
		}
	}

	private void drag(String name, int x, int y) {
		layout.drag(box(name), x, y, 4);
	}

	/** How far one box reaches over the space of another. */
	private static int overlap(HudLayout.Box a, HudLayout.Box b) {
		return Math.min(Math.min(a.left() + a.fullWidth() - b.left(), b.left() + b.fullWidth() - a.left()), Math.min(a.top() + a.fullHeight() - b.top(), b.top() + b.fullHeight() - a.top()));
	}

	@Test void boxesGoAroundTheOnesThePlayerMoved() {
		Random random = new Random(11);
		// A box that was never shown has no place to be dragged from.
		window(WINDOWS[0], 0);
		place(ALL, false);
		for (int i = 0; i < 50_000; i++) {
			window(WINDOWS[random.nextInt(WINDOWS.length)], 0);
			if (height < 360) continue;
			int on = random.nextInt(ALL + 1), moved = 0;
			place(on, false);
			for (int n = 0; n < 2; n++) {
				int k = random.nextInt(KINDS.size());
				layout.drag(layout.box(k), random.nextInt(width), random.nextInt(height), 4);
				layout.drop();
				moved |= 1 << k;
			}
			place(on, true);
			for (int a = 0; a < KINDS.size(); a++) {
				for (int m = 0; m < KINDS.size(); m++) {
					if ((on >> a & on >> m & 1) == 0 || (moved >> a & 1) == 1 || (moved >> m & 1) == 0) continue;
					int depth = overlap(layout.box(a), layout.box(m));
					assertTrue(depth <= 6, KINDS.get(a).name + " covers " + KINDS.get(m).name + " by " + depth + ", which the player put there: " + where(on));
				}
			}
			for (HudPosition p : positions) p.reset();
		}
	}

	/** Found by hand: the clock dragged to the lower left corner, and then the sprint toggle switched on. */
	@Test void aNewBoxDoesNotCoverAMovedOne() {
		window(new int[] {854, 480}, 0);
		place(bits("clock"), true);
		drag("clock", 4, height - 18);
		layout.drop();
		place(bits("clock", "sprint"), true);
		assertEquals(height - 18, box("clock").y());
		assertEquals(height - 18 - 3 - 14, box("sprint").y());
	}

	@Test void nobodyRunsAwayFromABoxInTheHand() {
		window(new int[] {2560, 1440}, 0);
		int on = bits("fps", "ping", "clock");
		place(on, true);
		drag("clock", 6, 6);
		place(on, true);
		assertEquals(List.of(4, 21, 4), List.of(box("fps").y(), box("ping").y(), box("clock").y()));
		layout.drop();
		place(on, true);
		assertEquals(List.of(21, 38, 4), List.of(box("fps").y(), box("ping").y(), box("clock").y()), "once dropped, it has the place");
	}

	@Test void aBoxDroppedALittleOverAnotherDoesNotPushItAway() {
		window(new int[] {2560, 1440}, 0);
		int on = bits("fps", "ping", "clock");
		place(on, false);
		drag("clock", 90, 4);
		layout.drop();
		place(on, false);
		assertEquals(List.of(4, 21), List.of(box("fps").y(), box("ping").y()));
		assertEquals(90, box("clock").x());
	}

	/** At 2560x1440: FPS at 4, 4 with room for 92 by 14 units, ping right under it with room for 40. */
	@Test void aDraggedBoxLinesUpWithItsNeighbors() {
		window(new int[] {2560, 1440}, 0);
		place(bits("fps", "ping", "clock"), false);
		assertArrayEquals(new int[] {99, 4}, lineUp(97, 7), "beside it, on the same line");
		assertArrayEquals(new int[] {99, 4}, lineUp(102, 1));
		assertArrayEquals(new int[] {47, 21}, lineUp(44, 23), "beside one, on the line of the other");
		assertArrayEquals(new int[] {4, 38}, lineUp(6, 41), "under both");
		assertArrayEquals(new int[] {106, 60}, lineUp(106, 60), "too far away for either");
		assertArrayEquals(new int[] {40, 38}, lineUp(40, 38), "exactly on a line is not pulled to another one");
		assertArrayEquals(new int[] {150, 22}, lineUp(150, 22), "far beside it is not next to it");
	}

	private int[] lineUp(int x, int y) {
		drag("clock", x, y);
		place(bits("fps", "ping", "clock"), false);
		return new int[] {box("clock").x(), box("clock").y()};
	}

	/** On the left and in the middle texts start on one line, on the right they end on one, whatever they say. */
	@Test void whatIsLinedUpStaysLinedUp() {
		window(new int[] {2560, 1440}, 0);
		int on = bits("fps", "ping", "tps");
		for (int left : new int[] {60, 250, 290, 500}) {
			boolean right = left == 500;
			int end = left + 92;
			place(on, false);
			drag("fps", left, 100);
			place(on, false);
			drag("ping", (right ? end - 40 : left) + 3, 119);
			place(on, false);
			drag("tps", (right ? end - 52 : left) - 2, 132);
			for (boolean full : new boolean[] {false, true}) {
				place(on, full);
				for (String name : List.of("fps", "ping", "tps")) assertEquals(right ? end : left, box(name).x() + (right ? box(name).width() : 0), name + " at " + left);
				assertEquals(List.of(100, 117, 134), List.of(box("fps").y(), box("ping").y(), box("tps").y()));
			}
			for (HudPosition p : positions) p.reset();
		}
	}

	/** Where ping and tps are, seen from FPS. */
	private List<Integer> together() {
		HudLayout.Box fps = box("fps"), ping = box("ping"), tps = box("tps");
		return List.of(ping.left() - fps.left(), ping.top() - fps.top(), tps.left() - fps.left(), tps.top() - fps.top());
	}

	/** Found by an in-game test: a box dropped off the corner of another one went along with it, and its text jumped to the right. */
	@Test void aBoxOffTheCornerOfAnotherOneStaysOnItsOwn() {
		window(new int[] {1280, 720}, 0);
		int on = bits("fps", "keystrokes");
		place(on, false);
		drag("keystrokes", 440, 150);
		layout.drop();
		place(on, false);
		drag("fps", 440 - 94, 150 - 20);
		layout.drop();
		place(on, false);
		assertEquals(List.of(346, 130), List.of(box("fps").x(), box("fps").y()));
		// Right beside it it is another matter.
		drag("fps", 440 - 94, 160);
		layout.drop();
		place(on, false);
		assertEquals(440 - 3, box("fps").x() + box("fps").width());
	}

	/** The item counter grows to the left, but goes along with the middle of the screen. A dragged box can't do both, so only their distance is kept. */
	@Test void noTextLinesUpWithOneThatGrowsTheOtherWay() {
		window(new int[] {1280, 720}, 0);
		int on = bits("ping", "items");
		place(on, false);
		HudLayout.Box items = box("items");
		drag("ping", items.left() + 2, items.top() - 20);
		layout.drop();
		place(on, false);
		assertEquals(List.of(items.left() + 2, items.top() - 17), List.of(box("ping").left(), box("ping").top()));
	}

	/** Found by hand: three boxes under each other had another order after the window got smaller. */
	@Test void whatIsLinedUpStaysTogetherInEveryWindow() {
		int on = bits("fps", "ping", "tps");
		for (int[] from : new int[][] {{1280, 720}, {854, 480}, {2560, 1440}}) {
			for (int percent = 0; percent <= 100; percent += 5) {
				window(from, 0);
				int left = (width - 92) * percent / 100, top = (height - 48) * percent / 100;
				place(on, false);
				drag("fps", left, top);
				layout.drop();
				place(on, false);
				drag("ping", box("fps").left() + 2, box("fps").top() + 19);
				layout.drop();
				place(on, false);
				drag("tps", box("ping").left() + 60, box("ping").top() - 1);
				layout.drop();
				place(on, true);
				List<Integer> before = together();
				assertEquals(17, before.get(1));
				assertEquals(17, before.get(3));
				for (int[] to : new int[][] {{854, 480}, {1280, 720}, {1920, 1080}, {2560, 1440}}) {
					window(to, 0);
					place(on, true);
					assertEquals(before, together(), percent + "% from " + from[0] + " to " + to[0]);
				}
				for (HudPosition p : positions) p.reset();
			}
		}
	}
}
