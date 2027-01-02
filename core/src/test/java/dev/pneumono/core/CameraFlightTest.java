package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CameraFlightTest {
	private static CameraFlight after(int ticks, int forward, int left, int up, float yaw) {
		CameraFlight flight = new CameraFlight();
		for (int i = 0; i < ticks; i++) flight.steer(forward, left, up, yaw, 0.5);
		return flight;
	}

	@Test void fliesWhereTheGameSaysForwardIs() {
		assertEquals(0.5, after(30, 1, 0, 0, 0).z, 1e-6);
		assertEquals(-0.5, after(30, 1, 0, 0, 90).x, 1e-6);
		assertEquals(-0.5, after(30, 1, 0, 0, 180).z, 1e-6);
		assertEquals(0.5, after(30, 0, 1, 0, 0).x, 1e-6);
		assertEquals(0.5, after(30, 0, 0, 1, 45).y, 1e-6);
	}

	@Test void isNotFasterDiagonally() {
		CameraFlight flight = after(30, 1, -1, 0, 30);
		assertEquals(0.5, Math.hypot(flight.x, flight.z), 1e-6);
	}

	@Test void comesToRest() {
		CameraFlight flight = after(30, 1, 1, -1, 70);
		for (int i = 0; i < 15; i++) flight.steer(0, 0, 0, 70, 0.5);
		assertEquals(0, Math.abs(flight.x) + Math.abs(flight.y) + Math.abs(flight.z));
	}
}
