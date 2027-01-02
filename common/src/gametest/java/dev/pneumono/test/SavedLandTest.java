package dev.pneumono.test;

import dev.pneumono.client.Modules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * The game writes every finished chunk again that it has just read. Our client leaves out the ones that did not change, but still has to write
 * a chunk with a new block in it, one that comes from an older version of the game, and one that new light has just come into.
 */
public final class SavedLandTest implements FabricClientGameTest {
	/** How far around the player the land has to be there, and how far it is compared. New land next to it can still change its light. */
	private static final int RADIUS = 4, COMPARED = 3;
	private static final int TIMEOUT = 2400;

	private volatile boolean running;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			// Then only the test changes the land.
			if (running) server.tickRateManager().setFrozen(true);
		});
		running = true;
		try {
			BlockPos middle;
			TestWorldSave save;
			try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> settings.setSeed("8675309")).create()) {
				save = world.getWorldSave();
				middle = loaded(context, world);
			}
			Path folder = save.getSaveDirectory();
			// Once more, so that nothing is left to do that the game does only at the second visit.
			visit(context, save, middle, false, null);
			Set<ChunkPos> game = visit(context, save, middle, false, null);
			BlockPos changed = middle.offset(16, 0, 0), old = middle.offset(-16, 0, 0);
			ChunkPos changedChunk = chunk(changed), oldChunk = chunk(old);
			int version = makeOlder(folder, oldChunk);
			Set<ChunkPos> ours = visit(context, save, middle, true, changed);
			System.out.printf("SAVED LAND the game wrote %d chunks again, our client %d: %s around %s%n", game.size(), ours.size(), ours, middle);
			if (game.size() < 25) throw new AssertionError("the game wrote only " + game.size() + " chunks again, so there is nothing to compare with");
			if (!ours.contains(changedChunk)) throw new AssertionError("a chunk with a new block was not saved");
			if (!ours.contains(oldChunk) || version(folder, oldChunk) != version) throw new AssertionError("a chunk of an older version was not saved");
			if (ours.size() > game.size() / 3) throw new AssertionError("our client wrote " + ours.size() + " chunks again, the game " + game.size());
			try (TestSingleplayerContext world = save.open()) {
				loaded(context, world);
				if (!world.getServer().computeOnServer(server -> server.overworld().getBlockState(changed).is(Blocks.DIAMOND_BLOCK))) throw new AssertionError("the new block is gone");
				world.getServer().runOnServer(server -> lightOfTheLastMoment(server.overworld(), chunk(middle)));
			}
		} finally {
			running = false;
			Modules.FAST_WORLD_LOAD.enabled.reset();
		}
	}

	/**
	 * A lamp next to a chunk that leaves in this moment: its light is there, but the server's thread has not heard about it yet. The chunk
	 * has to be saved with the light, or there would be a dark edge at the next visit.
	 */
	private static void lightOfTheLastMoment(ServerLevel level, ChunkPos place) {
		LevelChunk chunk = level.getChunk(chunkX(place), chunkZ(place));
		ChunkMap files = level.getChunkSource().chunkMap;
		int height = 200;
		try {
			Method save = ChunkMap.class.getDeclaredMethod("save", ChunkAccess.class);
			save.setAccessible(true);
			save.invoke(files, chunk);
			BlockPos lamp = new BlockPos(place.getMaxBlockX() + 1, height, place.getMinBlockZ() + 8);
			level.setBlockAndUpdate(lamp, Blocks.GLOWSTONE.defaultBlockState());
			ThreadedLevelLightEngine light = level.getChunkSource().getLightEngine();
			CompletableFuture<?> done = light.waitForPendingTasks(chunkX(place), chunkZ(place));
			for (int i = 0; i < 2000 && !done.isDone(); i++) {
				light.tryScheduleUpdate();
				Thread.sleep(10);
			}
			if (level.getBrightness(LightLayer.BLOCK, lamp.west()) != 14 || chunk.isUnsaved()) throw new AssertionError("not a good test: the light is not there, or the server knows about it already");
			boolean saved = (boolean) save.invoke(files, chunk);
			boolean lit = false;
			for (Tag tag : files.read(place).join().orElseThrow().getListOrEmpty("sections")) {
				if (tag instanceof CompoundTag section && section.getIntOr("Y", -100) == height >> 4) lit = section.contains("BlockLight");
			}
			if (!saved || !lit) throw new AssertionError("a chunk left without the light that had just come into it");
		} catch (ReflectiveOperationException | InterruptedException e) {
			throw new AssertionError("could not save a chunk", e);
		}
	}

	/** Opens the world, waits for the land, changes a block if there is one to change, and leaves. Returns the chunks around the middle that were written. */
	private static Set<ChunkPos> visit(ClientGameTestContext context, TestWorldSave save, BlockPos middle, boolean on, BlockPos change) {
		Modules.FAST_WORLD_LOAD.enabled.set(on);
		Map<ChunkPos, Integer> before = written(save.getSaveDirectory());
		pause(); // The files only know the second in which a chunk was written.
		try (TestSingleplayerContext world = save.open()) {
			loaded(context, world);
			if (change != null) world.getServer().runOnServer(server -> server.overworld().setBlockAndUpdate(change, Blocks.DIAMOND_BLOCK.defaultBlockState()));
			context.waitTicks(20);
		}
		Set<ChunkPos> again = new HashSet<>();
		written(save.getSaveDirectory()).forEach((chunk, time) -> {
			// The game goes on with chunks that are further away.
			boolean near = Math.max(Math.abs(chunkX(chunk) - (middle.getX() >> 4)), Math.abs(chunkZ(chunk) - (middle.getZ() >> 4))) <= COMPARED;
			if (near && before.containsKey(chunk) && !before.get(chunk).equals(time)) again.add(chunk);
		});
		pause();
		return again;
	}

	/** Waits for the land around the player. Returns where they are. */
	private static BlockPos loaded(ClientGameTestContext context, TestSingleplayerContext world) {
		for (int tick = 0; tick < TIMEOUT; tick++) {
			BlockPos player = world.getServer().computeOnServer(SavedLandTest::player);
			if (player != null && world.getServer().computeOnServer(server -> Land.isThere(server.overworld(), player, RADIUS))) return player;
			context.waitTick();
		}
		throw new AssertionError("the land did not load");
	}

	private static BlockPos player(MinecraftServer server) {
		var players = server.getPlayerList().getPlayers();
		return players.isEmpty() ? null : players.getFirst().blockPosition();
	}

	private static ChunkPos chunk(BlockPos block) {
		return new ChunkPos(block.getX() >> 4, block.getZ() >> 4);
	}

	/** When each chunk was last written, in seconds. That is in the second 4 KB of a region file. */
	private static Map<ChunkPos, Integer> written(Path world) {
		Map<ChunkPos, Integer> times = new HashMap<>();
		try {
			for (Path file : regions(world)) {
				byte[] bytes = Files.readAllBytes(file);
				if (bytes.length < 8192) continue;
				ByteBuffer table = ByteBuffer.wrap(bytes);
				String[] name = file.getFileName().toString().split("\\.");
				int x = Integer.parseInt(name[1]) * 32, z = Integer.parseInt(name[2]) * 32;
				for (int i = 0; i < 1024; i++) {
					if (table.getInt(i * 4) != 0) times.put(new ChunkPos(x + i % 32, z + i / 32), table.getInt(4096 + i * 4));
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return times;
	}

	/** The files with the land of the normal world. The two versions keep them in different folders. */
	private static List<Path> regions(Path world) throws IOException {
		Path newer = world.resolve("dimensions/minecraft/overworld/region");
		try (Stream<Path> files = Files.list(Files.isDirectory(newer) ? newer : world.resolve("region"))) {
			return files.filter(file -> file.toString().endsWith(".mca")).toList();
		}
	}

	private interface Use {
		int apply(RegionFile file) throws IOException;
	}

	private static int with(Path world, ChunkPos chunk, Use use) {
		try {
			String name = "r." + (chunkX(chunk) >> 5) + "." + (chunkZ(chunk) >> 5) + ".mca";
			Path path = regions(world).stream().filter(file -> file.getFileName().toString().equals(name)).findFirst().orElseThrow();
			try (RegionFile file = new RegionFile(new RegionStorageInfo("test", Level.OVERWORLD, "chunk"), path, path.getParent(), false)) {
				return use.apply(file);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static int chunkX(ChunkPos chunk) {
		return chunk.getMinBlockX() >> 4;
	}

	private static int chunkZ(ChunkPos chunk) {
		return chunk.getMinBlockZ() >> 4;
	}

	private static CompoundTag read(RegionFile file, ChunkPos chunk) throws IOException {
		try (DataInputStream in = file.getChunkDataInputStream(chunk)) {
			return NbtIo.read(in);
		}
	}

	private static int version(Path world, ChunkPos chunk) {
		return with(world, chunk, file -> NbtUtils.getDataVersion(read(file, chunk), -1));
	}

	/** Makes a chunk look like one from the version before this one. Returns this version. */
	private static int makeOlder(Path world, ChunkPos chunk) {
		int now = SharedConstants.getCurrentVersion().dataVersion().version();
		return with(world, chunk, file -> {
			CompoundTag data = read(file, chunk);
			if (NbtUtils.getDataVersion(data, -1) != now) throw new AssertionError("the chunk is not of this version");
			data.putInt("DataVersion", now - 1);
			try (DataOutputStream out = file.getChunkDataOutputStream(chunk)) {
				NbtIo.write(data, out);
			}
			return now;
		});
	}

	private static void pause() {
		try {
			Thread.sleep(1100);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
