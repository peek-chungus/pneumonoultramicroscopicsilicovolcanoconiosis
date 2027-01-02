package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The Saturation tile switches the mod AppleSkin while the game runs, and leaves its settings alone. Only runs next to that mod. */
public final class AppleSkinTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE) return;
		if (!Modules.SATURATION.hasTile()) {
			check(!Modules.SATURATION.on(), "saturation is on without the mod that shows it");
			return;
		}
		boolean edge = context.computeOnClient(mc -> mc.options.vignette().get());
		context.runOnClient(mc -> mc.options.vignette().set(false));
		Modules.SATURATION.enabled.reset();
		check(!Modules.SATURATION.on(), "saturation is on although nobody switched it on");
		Modules.SATURATION.enabled.set(true);
		String settings = settings();
		Map<Field, Boolean> parts = parts();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			// In a dark box, so that nothing behind the hunger bar moves. Hungry and hurt enough for every part of AppleSkin, but not full enough to heal.
			for (String command : List.of("gamemode survival @a", "fill -3 199 -3 3 204 3 black_concrete hollow", "tp @a 0.5 200 0.5",
					"item replace entity @a weapon.mainhand with cooked_beef 5")) world.getServer().runCommand(command);
			world.getServer().runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				player.setHealth(9);
				FoodData food = player.getFoodData();
				food.setFoodLevel(12);
				food.setSaturation(3.5F);
				food.addExhaustion(2);
			});
			// Long enough for the light, the name of the held item and the advancement pop-up.
			context.waitTicks(140);
			check(context.computeOnClient(mc -> mc.player.getFoodData().getSaturationLevel()) == 3.5F, "AppleSkin does not know the saturation in the player's own world");
			set(parts, false);
			BufferedImage without = bars(context, "appleskin-1-all-its-settings-off");
			parts.forEach((part, own) -> {
				if (part.getName().endsWith("Always") || part.getName().equals("showVanillaAnimationsOverlay") || part.getName().endsWith("Offhand") || part.getName().equals("showFoodValuesInTooltip")) return;
				set(part, true);
				// The food in the hand lights up and goes out again about once in 32 ticks.
				boolean shows = false;
				for (int i = 0; i < 20 && !shows; i++) {
					shows = Pictures.differences(without, bars(context, "appleskin-2-" + part.getName())) > 0;
					context.waitTicks(3);
				}
				check(shows, "this scene does not show what " + part.getName() + " is for");
				set(part, false);
			});
			set(parts, true);
			check(described(context) == 2, "AppleSkin adds " + (described(context) - 1) + " lines to the description of food");
			context.runOnClient(mc -> F3.pin(mc, Set.of("food_stats")));
			context.waitTicks(3);
			check(inF3(context), "AppleSkin's numbers are not in F3 for a player who put them there");
			context.takeScreenshot("appleskin-3-on");
			click(context);
			check(!Modules.SATURATION.on(), "the tile does not switch it off");
			for (int i = 0; i < 12; i++) {
				check(Pictures.differences(without, bars(context, "appleskin-4-off")) == 0, "something of AppleSkin is left on the bars after switching it off");
				context.waitTicks(3);
			}
			check(described(context) == 1, "something of AppleSkin is left in the description of food after switching it off");
			check(!inF3(context), "AppleSkin's numbers are left in F3 after switching it off");
			click(context);
			check(Modules.SATURATION.on() && described(context) == 2 && inF3(context), "the tile does not switch it on again");
			check(Pictures.differences(without, bars(context, "appleskin-5-on-again")) > 0, "nothing shows after switching it on again");
			parts.forEach((part, own) -> check(get(part), part.getName() + " of AppleSkin changed"));
			check(settings.equals(settings()), "the switch changed AppleSkin's settings from " + settings + " to " + settings());
		} finally {
			parts.forEach(AppleSkinTest::set);
			Modules.SATURATION.enabled.reset();
			context.runOnClient(mc -> {
				mc.options.vignette().set(edge);
				F3.reset(mc);
			});
		}
	}

	private static boolean inF3(ClientGameTestContext context) {
		return context.computeOnClient(mc -> F3.pieces(mc).stream().anyMatch(piece -> piece.toString().contains("3.5")));
	}

	/** Uses the real tile. */
	private static void click(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Mods");
		MenuTest.settle(context);
		MenuTest.click(context, "Saturation", InputConstants.MOUSE_BUTTON_LEFT);
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	/** The hearts and the hunger bar. */
	private static BufferedImage bars(ClientGameTestContext context, String name) {
		BufferedImage image = Pictures.take(context, name);
		int scale = context.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
		return image.getSubimage(image.getWidth() / 2 - 91 * scale, image.getHeight() - 40 * scale, 182 * scale, 11 * scale);
	}

	private static int described(ClientGameTestContext context) {
		return context.computeOnClient(mc -> new ItemStack(Items.COOKED_BEEF).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).size());
	}

	/** Everything that AppleSkin's own settings can switch, and how it is now. */
	private static Map<Field, Boolean> parts() {
		Map<Field, Boolean> parts = new LinkedHashMap<>();
		for (Field field : settingsObject().getClass().getFields()) if (field.getType() == boolean.class) parts.put(field, get(field));
		return parts;
	}

	private static Object settingsObject() {
		try {
			return Class.forName("squeek.appleskin.ModConfig").getField("INSTANCE").get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static boolean get(Field part) {
		try {
			return part.getBoolean(settingsObject());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void set(Map<Field, Boolean> parts, boolean on) {
		parts.keySet().forEach(part -> set(part, on));
	}

	private static void set(Field part, boolean on) {
		try {
			part.setBoolean(settingsObject(), on);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static String settings() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("appleskin.json5");
		try {
			return Files.readString(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
