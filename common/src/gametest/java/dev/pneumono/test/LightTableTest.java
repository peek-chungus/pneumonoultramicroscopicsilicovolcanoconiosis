package dev.pneumono.test;

import dev.pneumono.client.LightTable;
import dev.pneumono.client.Modules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LightEngine;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Our table of the light has to end up with the same light as the game's own, in the server and in what the player sees. */
public final class LightTableTest implements FabricClientGameTest {
	private static final int RADIUS = 20;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		try {
			List<byte[]> ours = light(context, true), game = light(context, false);
			for (int i = 0; i < ours.size(); i++) {
				int wrong = 0;
				for (int j = 0; j < ours.get(i).length; j++) if (ours.get(i)[j] != game.get(i)[j]) wrong++;
				if (wrong > 0) throw new AssertionError("in step " + i + ", " + wrong + " of " + ours.get(i).length + " blocks have other light than in the game");
			}
		} finally {
			Modules.FAST_WORLD_LOAD.enabled.reset();
		}
	}

	/** The light after each of a few changes: first in the server, then for the player. */
	private static List<byte[]> light(ClientGameTestContext context, boolean on) {
		Modules.FAST_WORLD_LOAD.enabled.set(on);
		List<byte[]> steps = new ArrayList<>();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("tp @a 8 -58 8");
			world.getServer().runCommand("fill 0 -56 0 15 -56 40 stone");
			Chunks.waitFor(world);
			for (String change : List.of("setblock 8 -58 8 glowstone", "setblock 15 -57 16 torch", "fill 6 -56 6 9 -56 9 air", "setblock 8 -58 8 air", "fill 0 -56 0 15 -56 40 glass")) {
				world.getServer().runCommand(change);
				context.waitTicks(15);
				steps.add(world.getServer().computeOnServer(server -> light(server.overworld(), on)));
				steps.add(context.computeOnClient(mc -> light(mc.level, on)));
			}
		}
		return steps;
	}

	private static byte[] light(Level level, boolean on) {
		byte[] light = new byte[(2 * RADIUS + 1) * 14 * (2 * RADIUS + 1) * 2];
		int i = 0;
		for (LightLayer kind : LightLayer.values()) {
			if (on != ours(level.getLightEngine(), kind)) throw new AssertionError("the table for " + kind + " light is " + (on ? "the game's" : "ours"));
			for (BlockPos pos : BlockPos.betweenClosed(8 - RADIUS, -61, 8 - RADIUS, 8 + RADIUS, -48, 8 + RADIUS)) light[i++] = (byte) level.getBrightness(kind, pos);
		}
		return light;
	}

	private static boolean ours(LevelLightEngine engine, LightLayer kind) {
		LayerLightEventListener listener = engine.getLayerListener(kind);
		if (listener.getDataLayerData(SectionPos.of(0, -4, 0)) == null && kind == LightLayer.SKY) throw new AssertionError("there is no light");
		try {
			Object storage = field(LightEngine.class, "storage").get(listener);
			Object table = field(LayerLightSectionStorage.class, "visibleSectionData").get(storage);
			return field(Class.forName("net.minecraft.world.level.lighting.DataLayerStorageMap"), "map").get(table) instanceof LightTable;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
}
