package dev.pneumono.test;

import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * With -Dpneumono.baseline=true the game must stay as it is without the client, so that it can be compared. The menu still opens
 * there, because it starts the benchmark. This presses everything in it. Only runs with -Pbaseline, and then instead of the others.
 */
public final class BaselineTest implements FabricClientGameTest {
	private static final List<String> TABS = List.of("HUD", "Game", "Boost", "Mods", "Slop");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!PneumonoClient.BASELINE) return;
		check(context.computeOnClient(mc -> Game.screen().getClass() == TitleScreen.class
				&& Game.screen().children().stream().noneMatch(w -> w instanceof Button b && b.getMessage().getString().equals("Client settings"))), "the title screen is not the game's own");
		Path config = FabricLoader.getInstance().getConfigDir();
		try {
			// What the player has from playing without baseline mode.
			for (String name : List.of("pneumono.json", "pneumono-presets.json", "pneumono-tune.json")) Files.writeString(config.resolve(name), "{\"the player's own\": true}");
			Map<String, String> before = saved(context, config);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				context.getInput().pressKey(PneumonoClient.MENU_KEY);
				context.waitForScreen(MenuScreen.class);
				context.takeScreenshot("baseline-menu");
				for (String tab : TABS) {
					List<String> page = open(context, tab);
					for (String button : page) {
						if (TABS.contains(button)) continue;
						List<String> next = open(context, tab, button);
						// Other pages and screens have buttons too.
						if (!next.equals(page)) for (String inner : next) open(context, tab, button, inner);
					}
				}
				open(context, "Boost", "Benchmark");
				check(context.computeOnClient(mc -> Benchmark.running()), "the benchmark does not start");
				context.setScreen(() -> null);
				context.waitTicks(3);
			}
			context.runOnClient(mc -> ClientLifecycleEvents.CLIENT_STOPPING.invoker().onClientStopping(mc));
			Map<String, String> after = saved(context, config);
			check(after.keySet().equals(before.keySet()), "there were the files " + before.keySet() + ", and now there are " + after.keySet());
			for (String name : after.keySet()) check(after.get(name).equals(before.get(name)), name + " changed. It was\n" + before.get(name) + "\nand is\n" + after.get(name));
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	/** Presses these buttons one after another in a new menu, and returns the buttons that are there then. */
	private static List<String> open(ClientGameTestContext context, String... path) {
		context.setScreen(() -> new MenuScreen(null));
		// Stops the benchmark if that was the last button.
		context.waitTick();
		for (String button : path) context.clickScreenButton(button);
		context.waitTick();
		String where = " in baseline mode, after pressing " + String.join(", ", path);
		check(Modules.ALL.stream().noneMatch(Module::on), () -> Modules.ALL.stream().filter(Module::on).map(m -> m.name).toList() + " can do something" + where);
		check(context.computeOnClient(mc -> Game.screen() == null || Game.screen() instanceof MenuScreen), () -> Game.screen().getTitle().getString() + " opens" + where);
		return context.computeOnClient(mc -> Game.screen() == null ? List.of() : Game.screen().children().stream()
				.filter(Button.class::isInstance).map(b -> ((Button) b).getMessage().getString()).toList());
	}

	private static Map<String, String> saved(ClientGameTestContext context, Path config) throws IOException {
		Map<String, String> files = new TreeMap<>();
		try (Stream<Path> all = Files.list(config)) {
			for (Path file : all.filter(f -> f.getFileName().toString().startsWith("pneumono")).toList()) files.put(file.getFileName().toString(), Files.readString(file));
		}
		files.put("options.txt", context.computeOnClient(mc -> {
			mc.options.save();
			return Files.readString(mc.options.getFile().toPath());
		}));
		return files;
	}

	private static void check(boolean ok, String problem) {
		check(ok, () -> problem);
	}

	private static void check(boolean ok, Supplier<String> problem) {
		if (!ok) throw new AssertionError(problem.get());
	}
}
