package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;

/** The Armor tile switches uku's Armor HUD while the game runs, and leaves its settings alone. Only runs next to that mod. */
public final class ArmorTest implements FabricClientGameTest {
	/** Where the four slots are with the settings of our packs, in units of the game's GUI from the middle of the screen. With the numbers above them. */
	private static final int LEFT = 98, WIDE = 82, HIGH = 22 + 9;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE) return;
		if (!Modules.ARMOR.hasTile()) {
			check(!Modules.ARMOR.on(), "the armor is on without the mod that shows it");
			return;
		}
		boolean edge = context.computeOnClient(mc -> mc.options.vignette().get());
		context.runOnClient(mc -> mc.options.vignette().set(false));
		Modules.ARMOR.enabled.reset();
		check(!Modules.ARMOR.on(), "the armor is on although nobody switched it on");
		Modules.ARMOR.enabled.set(true);
		String settings = settings();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			// In a dark box, so that nothing behind the armor moves.
			for (String command : List.of("gamemode survival @a", "fill -3 199 -3 3 204 3 black_concrete hollow", "tp @a 0.5 200 0.5",
					"item replace entity @a weapon.offhand with shield")) world.getServer().runCommand(command);
			context.waitTicks(140);
			BufferedImage without = slots(context, "armor-1-none");
			for (String command : List.of("head with diamond_helmet", "chest with diamond_chestplate", "legs with diamond_leggings", "feet with diamond_boots[damage=425]"))
				world.getServer().runCommand("item replace entity @a armor." + command);
			context.waitTicks(20);
			check(Pictures.differences(without, slots(context, "armor-2-on")) > 0, "the armor does not show next to the hotbar");
			besideTheItems(context, world);
			click(context, InputConstants.MOUSE_BUTTON_LEFT);
			context.setScreen(() -> null);
			context.waitTicks(3);
			check(!Modules.ARMOR.on(), "the tile does not switch it off");
			check(Pictures.differences(without, slots(context, "armor-4-off")) == 0, "something of the armor is left after switching it off");
			click(context, InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(3);
			check(context.computeOnClient(mc -> enabled()), "the mod's own settings say that it is off, although only our tile is");
			context.runOnClient(mc -> Game.screen().onClose());
			context.waitTicks(3);
			check(!context.computeOnClient(mc -> enabled()), "a look at the mod's own settings switched it on");
			click(context, InputConstants.MOUSE_BUTTON_LEFT);
			check(Modules.ARMOR.on(), "the tile does not switch it on again");
			context.setScreen(() -> null);
			context.waitTicks(3);
			check(Pictures.differences(without, slots(context, "armor-5-on-again")) > 0, "nothing shows after switching it on again");
			click(context, InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(3);
			String screen = context.computeOnClient(mc -> Game.screen().getClass().getName());
			check(screen.equals("ru.berdinskiybear.armorhud.config.ArmorHudConfigScreen"), "the settings of the tile open " + screen);
			context.takeScreenshot("armor-6-settings");
			context.runOnClient(mc -> Game.screen().onClose());
			context.waitTicks(3);
			check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "its settings do not go back to our menu");
			check(settings.equals(settings()), "the switch changed the mod's settings from " + settings + " to " + settings());
		} finally {
			context.setScreen(() -> null);
			Modules.ARMOR.enabled.reset();
			Modules.ITEMS.enabled.reset();
			context.runOnClient(mc -> mc.options.vignette().set(edge));
		}
	}

	private static Object config() throws ReflectiveOperationException {
		Object manager = Class.forName("ru.berdinskiybear.armorhud.ArmorHudMod").getMethod("getManager").invoke(null);
		return manager.getClass().getMethod("getConfig").invoke(manager);
	}

	/** What the mod hears from its settings. */
	private static boolean enabled() {
		try {
			Object config = config();
			return (boolean) config.getClass().getMethod("isEnabled").invoke(config);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** On the left of the hotbar, where a player can put it, the armor is where the item counter would be. */
	private static void besideTheItems(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("item replace entity @a inventory.5 with totem_of_undying");
		Modules.ITEMS.enabled.set(true);
		context.runOnClient(mc -> side("LEFT"));
		context.waitTicks(30);
		context.takeScreenshot("armor-3-items");
		check(!overTheArmor(context), "the item counter is over the armor");
		Modules.ARMOR.enabled.set(false);
		context.waitTicks(10);
		check(overTheArmor(context), "without the armor, the item counter is somewhere else too, so this tests nothing");
		context.runOnClient(mc -> side("RIGHT"));
		Modules.ARMOR.enabled.set(true);
		Modules.ITEMS.enabled.set(false);
		context.waitTicks(5);
	}

	/** Not saved. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void side(String side) {
		try {
			Object config = config();
			Class<? extends Enum> sides = (Class<? extends Enum>) config.getClass().getMethod("getSide").getReturnType();
			config.getClass().getMethod("setSide", sides).invoke(config, Enum.valueOf(sides, side));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Whether the item counter is where the armor is. */
	private static boolean overTheArmor(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			HudLayout.Box box = HudRenderer.OWN.box(Modules.ITEMS);
			check(box.shown(), "the item counter does not show");
			float unit = Game.uiScale();
			int right = mc.getWindow().getGuiScaledWidth() / 2 - LEFT, top = mc.getWindow().getGuiScaledHeight() - HIGH;
			return box.left() * unit < right && (box.left() + box.fullWidth()) * unit > right - WIDE && (box.top() + box.fullHeight()) * unit > top;
		});
	}

	/** Uses the real tile. */
	private static void click(ClientGameTestContext context, int button) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Mods");
		MenuTest.settle(context);
		MenuTest.click(context, "Armor", button);
	}

	private static BufferedImage slots(ClientGameTestContext context, String name) {
		BufferedImage image = Pictures.take(context, name);
		int scale = context.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
		// With the warning that is above a slot.
		int left = image.getWidth() / 2 + LEFT * scale, high = (HIGH + 12) * scale;
		return image.getSubimage(left, image.getHeight() - high, WIDE * scale, high);
	}

	private static String settings() {
		try {
			return Files.readString(FabricLoader.getInstance().getConfigDir().resolve("ukus-armor-hud.toml"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
