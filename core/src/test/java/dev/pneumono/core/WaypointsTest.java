package dev.pneumono.core;

import dev.pneumono.core.Waypoint.Spot;
import dev.pneumono.core.Waypoint.Tint;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WaypointsTest {
	private static final String HERE = "minecraft:overworld", NETHER = "minecraft:the_nether";
	private final Waypoints points = new Waypoints();

	private static Spot at(int x, int y, int z) {
		return new Spot(x, y, z);
	}

	/** Holds the key while looking at these. */
	private void drag(Spot... spots) {
		for (Spot s : spots) points.mark(HERE, s);
		points.release();
	}

	@Test void shortPressMarksAndUnmarks() {
		drag(at(0, 64, 0));
		assertEquals(1, points.all().size());
		drag(at(0, 64, 0), at(0, 64, 0), at(0, 64, 0));
		assertTrue(points.all().isEmpty());
	}

	@Test void oneDragIsOneWaypoint() {
		drag(null, at(0, 64, 0), at(0, 65, 0), null, at(0, 67, 0), at(2, 69, 1));
		drag(at(20, 64, 0), at(21, 64, 0));
		assertEquals(2, points.all().size());
		assertEquals(4, points.all().getFirst().spots().size());
		assertNotEquals(points.all().get(0).tint(), points.all().get(1).tint());
		assertEquals(List.of("Waypoint 1", "Waypoint 2"), points.all().stream().map(Waypoint::name).toList());
	}

	@Test void whatIsBehindStaysOut() {
		drag(at(0, 64, 0), at(40, 64, 0), at(0, 65, 0));
		assertEquals(Set.of(at(0, 64, 0), at(0, 65, 0)), points.all().getFirst().spots());
	}

	@Test void dragFromMarkedBlockAdds() {
		drag(at(0, 64, 0));
		drag(at(0, 64, 0), at(0, 65, 0), at(0, 64, 0));
		assertEquals(Set.of(at(0, 64, 0), at(0, 65, 0)), points.all().getFirst().spots());
	}

	@Test void touchingJoinsAndOthersKeepTheirBlocks() {
		drag(at(0, 64, 0));
		drag(at(1, 65, 1));
		assertEquals(1, points.all().size());
		drag(at(4, 64, 0));
		assertEquals(2, points.all().size());
		drag(at(4, 64, 0), at(3, 64, 0), at(1, 65, 1), at(2, 64, 0));
		assertEquals(List.of(2, 3), points.all().stream().map(w -> w.spots().size()).toList());
	}

	@Test void hiddenOnesComeBackInsteadOfGoingAway() {
		drag(at(0, 64, 0));
		points.show(points.all().getFirst(), false);
		drag(at(0, 64, 0));
		assertTrue(points.all().getFirst().shown());
	}

	@Test void dimensionsAreApart() {
		points.mark(HERE, at(0, 64, 0));
		points.mark(NETHER, at(0, 64, 0));
		points.release();
		assertEquals(1, points.in(HERE).size());
		assertEquals(1, points.in(NETHER).size());
	}

	@Test void movesAllBlocks() {
		drag(at(0, 64, 0), at(0, 65, 1));
		Waypoint w = points.all().getFirst();
		assertTrue(points.move(w, at(100, 10, -5)));
		assertEquals(Set.of(at(100, 10, -5), at(100, 11, -4)), w.spots());
		assertFalse(points.move(w, at(Spot.FARTHEST, 10, Spot.FARTHEST)));
		assertFalse(points.move(w, at(0, Integer.MAX_VALUE, 0)));
		assertEquals(at(100, 10, -5), w.at());
	}

	@Test void deletesAndUndoes() {
		drag(at(0, 64, 0));
		drag(at(9, 64, 0));
		points.delete(points.all());
		assertTrue(points.all().isEmpty());
		points.undo();
		assertEquals(2, points.all().size());
		assertFalse(points.canUndo());
	}

	@Test void savesAndLoads() {
		drag(at(-3, -60, 7), at(-3, -59, 7));
		points.edit(points.all().getFirst(), "  Base §c\n\"1\" ", Tint.PINK);
		points.show(points.all().getFirst(), false);
		Waypoint w = Waypoints.load(points.save()).all().getFirst();
		assertEquals("Base c\"1\"", w.name());
		assertEquals(Tint.PINK, w.tint());
		assertFalse(w.shown());
		assertEquals(points.all().getFirst().spots(), w.spots());
	}

	@Test void damagedOnesAreKeptAsTheyWere() {
		drag(at(0, 64, 0));
		String text = points.save().replace("]}]", "]},{\"name\":\"new\",\"color\":\"plaid\"}]");
		Waypoints loaded = Waypoints.load(text);
		assertEquals(1, loaded.all().size());
		assertEquals(text, loaded.save());
		assertThrows(RuntimeException.class, () -> Waypoints.load("\0\0\0"));
	}

	@Test void shapeOfOneBlockAndOfARow() {
		WaypointShape one = new WaypointShape(Set.of(at(0, 0, 0)));
		assertEquals(6, one.sides.length / WaypointShape.SIDE);
		assertEquals(12, one.edges.length / WaypointShape.EDGE);
		for (int axis = 0; axis < 3; axis++) {
			Spot next = at(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
			WaypointShape row = new WaypointShape(Set.of(at(0, 0, 0), next));
			assertEquals(12, row.edges.length / WaypointShape.EDGE);
			assertEquals(10, area(row));
		}
	}

	@Test void shapeHasNothingInside() {
		Set<Spot> cube = new java.util.HashSet<>();
		for (int i = 0; i < 27; i++) cube.add(at(i % 3, i / 3 % 3, i / 9));
		WaypointShape shape = new WaypointShape(cube);
		assertEquals(54, area(shape));
		assertEquals(12, shape.edges.length / WaypointShape.EDGE);
		for (int i = 0; i < shape.edges.length; i += WaypointShape.EDGE) assertEquals(3, shape.edges[i + 4]);
		assertEquals(3, shape.highY);
	}

	private static int area(WaypointShape shape) {
		int area = 0;
		for (int i = 0; i < shape.sides.length; i += WaypointShape.SIDE) area += shape.sides[i + 5];
		return area;
	}
}
