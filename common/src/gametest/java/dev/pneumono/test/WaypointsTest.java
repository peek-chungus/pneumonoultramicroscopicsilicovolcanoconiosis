package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.WaypointScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.waypoint.WaypointMarks;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Waypoint;
import dev.pneumono.core.Waypoint.Spot;
import dev.pneumono.core.Waypoint.Tint;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;

import java.awt.image.BufferedImage;
import java.util.List;

/** The key that lights blocks up, what is drawn, the page in the menu, and that everything is still there after leaving the world. */
public final class WaypointsTest implements FabricClientGameTest {
	private static final WaypointMarks MARKS = Modules.WAYPOINTS;
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		List<Boolean> before = Modules.ALL.stream().map(m -> m.enabled.get()).toList();
		context.runOnClient(mc -> Modules.ALL.forEach(m -> {
			m.enabled.set(m == MARKS);
			m.settings().forEach(Setting::reset);
		}));
		context.getInput().resizeWindow(1280, 720);
		try {
			outside();
			TestWorldSave save;
			List<Waypoint> left;
			try (TestSingleplayerContext first = context.worldBuilder().create()) {
				world = first;
				save = first.getWorldSave();
				Chunks.waitFor(first);
				build();
				tap();
				drag();
				walls();
				clearKey();
				page();
				nether();
				left = all();
			}
			check(MARKS.points() == null && MARKS.here().isEmpty(), "the waypoints stay after leaving the world");
			try (TestSingleplayerContext again = save.open()) {
				world = again;
				Chunks.waitFor(again);
				check(describe(all()).equals(describe(left)), "after joining again there are " + describe(all()) + " and not " + describe(left));
			}
			try (TestSingleplayerContext other = context.worldBuilder().create()) {
				world = other;
				check(all().isEmpty(), "a new world has the waypoints of another one: " + describe(all()));
			}
		} finally {
			context.getInput().releaseKey(PneumonoClient.WAYPOINT_KEY);
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(mc -> {
				Modules.ALL.forEach(m -> m.settings().forEach(Setting::reset));
				for (int i = 0; i < before.size(); i++) Modules.ALL.get(i).enabled.set(before.get(i));
			});
		}
	}

	private void outside() {
		context.setScreen(() -> MenuScreen.waypoints(null));
		MenuTest.settle(context);
		context.takeScreenshot("waypoints-no-world");
		context.setScreen(() -> null);
	}

	/** A tree on a flat floor, and a wall with a gold block behind it. */
	private void build() {
		run("gamemode creative @a", "time set noon", "fill -14 199 -14 14 199 14 grass_block", "fill -14 200 -14 14 215 14 air", "fill -2 203 6 2 204 10 oak_leaves[persistent=true]",
				"fill -1 205 7 1 206 9 oak_leaves[persistent=true]", "fill 0 200 8 0 205 8 oak_log", "fill -14 200 -8 14 206 -8 stone", "setblock 3 201 -11 gold_block", "tp @a 0.5 200 0.5 0 40");
		context.waitTicks(40);
		Chunks.waitFor(world);
	}

	private void tap() {
		BufferedImage before = Pictures.take(context, "waypoints-before");
		press();
		check(all().size() == 1 && all().getFirst().spots().size() == 1, "one press on a block makes " + describe(all()));
		Spot at = all().getFirst().at();
		check(at.y() == 199 && at.x() == 0, "the press marked " + at);
		BufferedImage lit = Pictures.take(context, "waypoints-one-block");
		int changed = Pictures.differences(before, lit);
		check(changed > 2000, "the block does not light up, only " + changed + " dots are different");
		press();
		check(all().isEmpty(), "the second press left " + describe(all()));
		check(Pictures.differences(before, Pictures.take(context, "waypoints-none")) < changed / 20, "the light stays after the second press");
		MARKS.enabled.set(false);
		press();
		MARKS.enabled.set(true);
		context.waitTicks(2);
		check(all().isEmpty(), "the key marks blocks while the feature is off");
	}

	private void drag() {
		look(0, 8);
		context.getInput().holdKey(PneumonoClient.WAYPOINT_KEY);
		// Up the trunk, then left and right over the leaves, as a hand does it.
		for (int pitch = 8; pitch >= -40; pitch -= 2) look(pitch > -22 ? 0 : (pitch & 2) == 0 ? 16 : -16, pitch);
		context.getInput().releaseKey(PneumonoClient.WAYPOINT_KEY);
		context.waitTicks(2);
		check(all().size() == 1, "holding the key over a tree made " + all().size() + " waypoints");
		Waypoint tree = all().getFirst();
		check(tree.spots().size() > 15, "only " + tree.spots().size() + " blocks of the tree are marked");
		check(tree.spots().stream().noneMatch(s -> s.y() == 199), "the ground is marked as well");
		look(0, -15);
		context.waitTicks(5);
		context.takeScreenshot("waypoints-tree");
		// Something further away is another one.
		look(70, 35);
		press();
		check(all().size() == 2, "a block away from the tree is in the same waypoint: " + describe(all()));
		check(all().get(0).tint() != all().get(1).tint(), "two waypoints have the same color");
	}

	private void walls() {
		look(180, 0);
		MARKS.points().create(WaypointMarks.OVERWORLD, "Gold", Tint.YELLOW, new Spot(3, 201, -11));
		context.waitTicks(10);
		BufferedImage through = Pictures.take(context, "waypoints-through-wall");
		MARKS.throughWalls.set(false);
		BufferedImage not = Pictures.take(context, "waypoints-behind-wall");
		MARKS.enabled.set(false);
		BufferedImage off = Pictures.take(context, "waypoints-off");
		MARKS.enabled.set(true);
		MARKS.throughWalls.set(true);
		check(Pictures.differences(through, off) > 300, "nothing shows through the wall");
		check(Pictures.differences(not, off) < 100, "it shows through the wall with that switched off");
		// One that is far away stays as big as it needs to be to find it.
		Waypoint far = MARKS.points().create(WaypointMarks.OVERWORLD, "Far", Tint.CYAN, new Spot(5000, 230, -9000));
		look(209, -3);
		context.waitTicks(5);
		BufferedImage there = Pictures.take(context, "waypoints-far");
		MARKS.points().delete(List.of(far));
		check(Pictures.differences(there, Pictures.take(context, "waypoints-far-gone")) > 100, "one that is 10 000 blocks away can't be seen");
	}

	private void clearKey() {
		int count = all().size();
		context.getInput().pressKey(PneumonoClient.CLEAR_WAYPOINTS_KEY);
		context.waitTicks(3);
		context.takeScreenshot("waypoints-sure");
		check(all().size() == count, "one press of the key deletes everything");
		context.getInput().pressKey(PneumonoClient.CLEAR_WAYPOINTS_KEY);
		context.waitTicks(3);
		check(all().isEmpty(), "two presses leave " + describe(all()));
		openPage();
		context.clickScreenButton("Undo");
		check(all().size() == count, "Undo brought back " + describe(all()));
		context.setScreen(() -> null);
	}

	private void page() {
		run("tp @a 0.5 200 0.5 180 0");
		context.waitTicks(5);
		openPage();
		context.takeScreenshot("waypoints-page");
		click("New waypoint");
		context.waitForScreen(WaypointScreen.class);
		context.waitTicks(10);
		check(typed("X").equals("0") && typed("Y").equals("200") && typed("Z").equals("0"), "a new one starts at " + typed("X") + " " + typed("Y") + " " + typed("Z") + ", not where the player is");
		type("Name", "Home base");
		type("X", "12x");
		click("Save");
		check(context.computeOnClient(mc -> Game.screen() instanceof WaypointScreen), "12x is a coordinate");
		context.takeScreenshot("waypoints-wrong-number");
		type("X", "-7");
		type("Y", "201");
		type("Z", "9");
		context.waitTicks(10);
		context.takeScreenshot("waypoints-new");
		click("Save");
		context.waitForScreen(MenuScreen.class);
		Waypoint home = all().getLast();
		check(home.name().equals("Home base") && home.at().equals(new Spot(-7, 201, 9)) && home.shown(), "typing made " + describe(List.of(home)));
		// Edit that one with the keyboard: a click on its row does the same.
		focus("Home base, -7, 201, 9, shown");
		context.getInput().pressKey(InputConstants.KEY_LEFT);
		context.waitTicks(2);
		check(!home.shown(), "the left arrow does not hide it");
		context.takeScreenshot("waypoints-hidden");
		context.getInput().pressKey(InputConstants.KEY_RIGHT);
		context.waitTicks(2);
		check(home.shown(), "the right arrow does not show it");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitForScreen(WaypointScreen.class);
		Tint was = home.tint();
		focus("Color: " + was.name().charAt(0) + was.name().substring(1).toLowerCase());
		context.getInput().pressKey(InputConstants.KEY_RIGHT);
		type("Name", "Base");
		type("Z", "10");
		click("Save");
		context.waitForScreen(MenuScreen.class);
		check(home.name().equals("Base") && home.tint() != was && home.at().equals(new Spot(-7, 201, 10)), "editing made " + describe(List.of(home)));
		mouse(home);
		for (int[] size : new int[][] {{640, 480}, {854, 480}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			openPage();
			context.takeScreenshot("waypoints-page-" + size[0]);
			context.getInput().resizeWindow(1280, 720);
		}
		context.setScreen(() -> null);
	}

	/** The switch of a row hides it, and the rest of the row opens it. */
	private void mouse(Waypoint home) {
		openPage();
		int[] row = context.computeOnClient(mc -> {
			AbstractWidget w = widget("Base, -7, 201, 10, shown");
			double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
			return new int[] {(int) ((w.getRight() - 20) * scale), (int) ((w.getX() + 60) * scale), (int) ((w.getY() + w.getHeight() / 2) * scale)};
		});
		context.getInput().setCursorPos(row[0], row[2]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		check(!home.shown(), "a click on its switch does not hide it");
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		check(home.shown(), "a second click on its switch does not show it");
		context.getInput().setCursorPos(row[1], row[2]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitForScreen(WaypointScreen.class);
		click("Delete");
		context.waitForScreen(MenuScreen.class);
		check(!all().contains(home), "Delete left it");
		click("Undo");
		check(all().contains(home), "Undo did not bring it back");
	}

	private void nether() {
		run("execute in the_nether run tp @a 0.5 150 0.5", "execute in the_nether run fill -3 149 -3 3 155 6 air", "execute in the_nether run fill -3 149 -3 3 149 6 netherrack");
		context.waitFor(mc -> mc.level != null && MARKS.dimension().equals(WaypointMarks.NETHER), 400);
		context.waitTicks(20);
		Chunks.waitFor(world);
		check(MARKS.here().isEmpty(), "waypoints of the Overworld are in the Nether");
		look(0, 50);
		press();
		check(MARKS.here().size() == 1, "a press in the Nether made " + describe(MARKS.here()));
		// Another menu starts where the player is.
		openPage();
		context.takeScreenshot("waypoints-nether");
		check(has(MARKS.here().getFirst().name()) && !has("Gold"), "the page does not start with the Nether");
		click("Overworld, ");
		check(has("Gold"), "the Overworld's section does not show its waypoints");
		click("The End");
		context.waitTicks(10);
		context.takeScreenshot("waypoints-end");
		context.setScreen(() -> null);
	}

	private void openPage() {
		context.setScreen(() -> null);
		context.setScreen(() -> MenuScreen.waypoints(null));
		MenuTest.settle(context);
	}

	private void press() {
		context.getInput().pressKey(PneumonoClient.WAYPOINT_KEY);
		context.waitTicks(3);
	}

	private void look(float yaw, float pitch) {
		context.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
		});
		context.waitTick();
	}

	private static List<Waypoint> all() {
		return List.copyOf(MARKS.points().all());
	}

	private static List<String> describe(List<Waypoint> waypoints) {
		return waypoints.stream().map(w -> w.name() + " " + w.dimension + " " + w.tint() + " " + w.shown() + " " + w.at() + " " + w.spots().size()).toList();
	}

	private static String says(AbstractWidget w) {
		return w.getClass().getSimpleName().equals("KeyStop") ? KeyboardTest.says(w) : w.getMessage().getString();
	}

	/** The one whose name starts with this. */
	private static AbstractWidget widget(String name) {
		return Game.screen().children().stream().filter(c -> c instanceof AbstractWidget w && says(w).startsWith(name)).map(AbstractWidget.class::cast).findFirst()
				.orElseThrow(() -> new AssertionError("no " + name + " on the screen, only " + Game.screen().children().stream().map(c -> c instanceof AbstractWidget w ? says(w) : "").toList()));
	}

	private boolean has(String name) {
		return context.computeOnClient(mc -> Game.screen().children().stream().anyMatch(c -> c instanceof AbstractWidget w && says(w).startsWith(name)));
	}

	private void focus(String name) {
		context.runOnClient(mc -> Game.screen().setFocused(widget(name)));
		context.waitTick();
	}

	private void click(String name) {
		double[] at = context.computeOnClient(mc -> {
			AbstractWidget w = widget(name.stripTrailing().replaceAll(",$", ""));
			double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
			return new double[] {(w.getX() + w.getWidth() / 2.0) * scale, (w.getY() + w.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	private String typed(String box) {
		return context.computeOnClient(mc -> ((EditBox) widget(box)).getValue());
	}

	private void type(String box, String text) {
		context.runOnClient(mc -> ((EditBox) widget(box)).setValue(""));
		focus(box);
		context.getInput().typeChars(text);
		context.waitTick();
	}

	private void run(String... commands) {
		for (String command : commands) world.getServer().runCommand(command);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
