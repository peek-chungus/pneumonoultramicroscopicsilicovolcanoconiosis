package dev.pneumono.test;

import com.deathmotion.marlowcrystal.MarlowCrystal;
import com.misterpemodder.shulkerboxtooltip.api.PreviewType;
import com.misterpemodder.shulkerboxtooltip.api.ShulkerBoxTooltipApi;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.KeptHud;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.mods.OtherMod;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import main.walksy.lib.core.WalksyLib;
import main.walksy.lib.core.network.ServerControlPayload;
import main.walksy.lib.core.network.ServerOptOuts;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** The tiles of the mods that come with our packs. With all of them off, the game looks and says the same as without them. Only runs next to those that are there. */
public final class PackModsTest implements FabricClientGameTest {
	/** The mods that tell servers about themselves, and how the names of their channels start. */
	private static final Map<OtherMod, String> TELL = Map.of(PackMods.CRYSTALS, "marlowcrystal:", PackMods.FOOD, "walksylib:", PackMods.SHIELDS, "walksylib:");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE) return;
		List<OtherMod> there = PackMods.ALL.stream().filter(OtherMod::hasTile).toList();
		for (OtherMod mod : PackMods.ALL) {
			mod.enabled.reset();
			check(!mod.on(), mod.name + " is on although nobody switched it on");
		}
		if (there.isEmpty()) return;
		boolean edge = context.computeOnClient(mc -> mc.options.vignette().get());
		context.runOnClient(mc -> mc.options.vignette().set(false));
		List<Boolean> boxes = Modules.HUD.stream().map(Module::on).toList();
		Modules.HUD.forEach(box -> box.enabled.set(false));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			// In a bright box, so that nothing behind the HUD moves.
			run(world, "gamemode survival @a", "fill -3 199 -3 3 204 3 white_concrete hollow", "fill -2 203 -2 2 203 2 light", "tp @a 0.5 200 0.5 0 0", "difficulty peaceful",
					"item replace entity @a weapon.mainhand with shulker_box[container=[{slot:0,item:{id:\"minecraft:diamond\",count:3}}]]");
			context.waitTicks(140);
			tiles(context, there);
			servers(context);
			if (PackMods.SHIELDS.hasTile()) Walksy.popups(context);
			if (PackMods.CRYSTALS.hasTile()) Marlow.line(context);
			ownSwitches(context, there);
			if (PackMods.SHULKERS.hasTile()) shulkers(context);
			run(world, "clear @a");
			context.waitTicks(60);
			// Only the inside of the picture in the corner, because the potion's bubbles fly around the player.
			if (PackMods.EFFECTS.hasTile()) shows(context, world, PackMods.EFFECTS, "effect give @a speed 3000 1", i -> new Rectangle(i.getWidth() - 46, 6, 40, 40));
			run(world, "effect clear @a");
			if (PackMods.TOTEMS.hasTile()) shows(context, world, PackMods.TOTEMS, "item replace entity @a hotbar.4 with totem_of_undying", i -> new Rectangle(i.getWidth() / 4, i.getHeight() * 3 / 4, i.getWidth() / 2, i.getHeight() / 4));
			run(world, "clear @a");
			if (PackMods.SHIELDS.hasTile()) shows(context, world, PackMods.SHIELDS, "item replace entity @a weapon.offhand with shield", i -> new Rectangle(0, 0, i.getWidth(), i.getHeight()));
			run(world, "clear @a", "summon armor_stand 0.5 200 2.5 {NoGravity:1b}");
			if (PackMods.HITBOXES.hasTile()) {
				shows(context, world, PackMods.HITBOXES, "time set noon", i -> new Rectangle(0, 0, i.getWidth(), i.getHeight()));
				check(!context.computeOnClient(mc -> mc.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)), "the game's hitboxes stay on after switching them off");
				// Somebody who had them on before still has them on after that.
				context.runOnClient(mc -> Game.showHitboxes(true));
				for (boolean on : new boolean[] {true, false}) {
					PackMods.HITBOXES.enabled.set(on);
					context.waitTicks(3);
				}
				check(context.computeOnClient(mc -> Game.hitboxes()), "switching the hitboxes on and off took the game's own ones away");
				context.runOnClient(mc -> Game.showHitboxes(false));
			}
			if (PackMods.SKINS.hasTile()) {
				run(world, "kill @e[type=armor_stand]");
				context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
				for (boolean on : new boolean[] {false, true}) {
					PackMods.SKINS.enabled.set(on);
					context.waitTicks(10);
					context.takeScreenshot("pack-mods-skins-" + (on ? "on" : "off"));
				}
				context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			}
		} finally {
			context.setScreen(() -> null);
			for (int i = 0; i < boxes.size(); i++) Modules.HUD.get(i).enabled.set(boxes.get(i));
			PackMods.ALL.forEach(mod -> mod.enabled.reset());
			context.waitTicks(3);
			context.runOnClient(mc -> mc.options.vignette().set(edge));
		}
	}

	/** Every one has a tile that switches it, and the dots on it open the mod's own settings. */
	private static void tiles(ClientGameTestContext context, List<OtherMod> there) {
		for (OtherMod mod : there) {
			click(context, mod, InputConstants.MOUSE_BUTTON_LEFT);
			check(mod.on(), "the tile does not switch on " + mod.name);
		}
		context.takeScreenshot("pack-mods-tiles");
		for (OtherMod mod : there) {
			click(context, mod, InputConstants.MOUSE_BUTTON_LEFT);
			check(!mod.on(), "the tile does not switch off " + mod.name);
		}
		for (OtherMod mod : List.of(PackMods.TOTEMS, PackMods.SHULKERS, PackMods.SKINS, PackMods.SHIELDS, PackMods.SHIELD_FIXES)) {
			if (!mod.hasTile()) continue;
			click(context, mod, InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(mod == PackMods.SHIELDS || mod == PackMods.SHIELD_FIXES ? 20 : 3);
			check(context.computeOnClient(mc -> !(Game.screen() instanceof MenuScreen)), "the settings of " + mod.name + " do not open");
			context.takeScreenshot("pack-mods-settings-" + mod.id);
			context.runOnClient(mc -> Game.screen().onClose());
			// Walksy's page fades in and out.
			context.waitTicks(mod == PackMods.SHIELDS || mod == PackMods.SHIELD_FIXES ? 20 : 3);
			check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "the settings of " + mod.name + " do not go back to our menu");
		}
		// These open in our own menu.
		for (OtherMod mod : List.of(PackMods.CRYSTALS, PackMods.HITBOXES)) {
			if (!mod.hasTile()) continue;
			click(context, mod, InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(3);
			MenuTest.settle(context);
			context.takeScreenshot("pack-mods-settings-" + mod.id);
			// The first one is the switch of the whole mod.
			double[] row = context.computeOnClient(mc -> {
				AbstractWidget stop = Game.screen().children().stream().filter(w -> w.getClass().getSimpleName().equals("KeyStop")).skip(1).map(AbstractWidget.class::cast).findFirst()
						.orElseThrow(() -> new AssertionError("the settings of " + mod.name + " do not open"));
				double scale = (double) mc.getWindow().getGuiScale() * Game.uiScale();
				return new double[] {(stop.getX() + stop.getWidth() / 2.0) * scale, (stop.getY() + stop.getHeight() / 2.0) * scale};
			});
			context.getInput().setCursorPos(row[0], row[1]);
			context.waitTick();
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(3);
			check(!mod.settings().getFirst().isDefault(), "a click does not change a setting of " + mod.name);
			mod.settings().forEach(Setting::reset);
		}
		if (PackMods.HITBOXES.hasTile()) hitboxSettings(context);
		context.setScreen(() -> null);
	}

	/** No arrow where somebody looks unless the player wants it, and the mod's own settings and ours are always the same. */
	private static void hitboxSettings(ClientGameTestContext context) {
		try {
			Class<?> type = Class.forName("me.truewulf.box.Config");
			Object config = type.getMethod("getInstance").invoke(null);
			Field look = type.getField("renderLookDir"), width = type.getField("line1"), color = type.getField("hitBoxColor");
			context.waitTicks(2);
			check(!look.getBoolean(config), "the hitboxes have an arrow where somebody looks");
			check(width.getFloat(config) == 2.5F && color.getInt(config) == -1, "the hitboxes look different from the mod's own");
			PackMods.HITBOXES.look.set(true);
			context.waitTicks(2);
			check(look.getBoolean(config), "our setting does not bring the arrow back");
			context.runOnClient(mc -> look.setBoolean(config, false));
			context.waitTicks(2);
			check(!PackMods.HITBOXES.look.get() && !look.getBoolean(config), "the mod's own setting does not reach ours");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void click(ClientGameTestContext context, OtherMod mod, int button) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Mods");
		MenuTest.settle(context);
		MenuTest.click(context, mod.name, button);
	}

	/** The names of all channels that a server gets to see. */
	private static void servers(ClientGameTestContext context) {
		check(told(context).isEmpty(), "servers hear of " + told(context) + " with everything off");
		TELL.forEach((mod, start) -> {
			if (!mod.hasTile()) return;
			mod.enabled.set(true);
			context.waitTicks(3);
			Set<String> told = told(context);
			check(!told.isEmpty() && told.stream().allMatch(name -> name.startsWith(start)), "with " + mod.name + " on, servers hear of " + told);
			mod.enabled.set(false);
			context.waitTicks(3);
			check(told(context).isEmpty(), "servers still hear of " + told(context) + " after switching off " + mod.name);
		});
	}

	/** Only there with the mod. */
	private static final class Marlow {
		static void line(ClientGameTestContext context) {
			PackMods.CRYSTALS.enabled.set(true);
			context.runOnClient(mc -> Game.chat().clearMessages(true));
			check(!context.computeOnClient(mc -> MarlowCrystal.get().serverSession().isOptedOut()), "the crystal optimizer is off although no server asked for it");
			List<Object> answers = new ArrayList<>();
			context.runOnClient(mc -> MarlowCrystal.get().serverSession().optOutReceived(mc, answers::add));
			// Its line comes two seconds later.
			context.waitTicks(60);
			check(context.computeOnClient(mc -> MarlowCrystal.get().serverSession().isOptedOut()), "the crystal optimizer does not do what the server wants");
			check(answers.size() == 1, "the server got " + answers.size() + " answers");
			check(context.computeOnClient(mc -> lines()) == 0, "there is a line in chat about the server and the crystal optimizer");
			context.runOnClient(mc -> MarlowCrystal.get().serverSession().disconnected());
			PackMods.CRYSTALS.enabled.set(false);
		}

		private static int lines() {
			try {
				var field = ChatComponent.class.getDeclaredField("allMessages");
				field.setAccessible(true);
				return ((List<?>) field.get(Game.chat())).size();
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	/** Only there with the mods. */
	private static final class Walksy {
		static void popups(ClientGameTestContext context) {
			List<String> mods = PackMods.FOOD.hasTile() ? List.of("shieldstatus", "consumableoptimizer") : List.of("shieldstatus");
			for (boolean off : new boolean[] {true, false}) {
				context.runOnClient(mc -> ask(off ? mods : List.of()));
				context.waitTicks(3);
				for (String mod : mods) {
					check(context.computeOnClient(mc -> WalksyLib.getInstance().getServerOptOuts().of(mod).isAnythingDisabled()) == off, mod + " does not do what the server wants");
					check(!context.computeOnClient(mc -> WalksyLib.getInstance().getToastManager().isShowing("walksylib:server-opt-out:" + mod)), "there is a popup about the server and " + mod);
				}
			}
			check(repeated(context) > 0, "no frame shows the last HUD again, so this tests nothing");
			context.runOnClient(mc -> WalksyLib.getInstance().getToastManager().info("A popup"));
			context.waitTicks(10);
			context.takeScreenshot("pack-mods-popup");
			check(repeated(context) == 0, "popups of Walksy's mods are missing in frames that show the last HUD again");
			context.runOnClient(mc -> WalksyLib.getInstance().getToastManager().dismissAll());
			context.waitTicks(40);
			check(repeated(context) > 0, "the last HUD is not shown again after a popup is gone");
		}

		/** What a server sends to switch them off. */
		private static void ask(List<String> mods) {
			try {
				Method apply = ServerOptOuts.class.getDeclaredMethod("apply", ServerControlPayload.class);
				apply.setAccessible(true);
				apply.invoke(WalksyLib.getInstance().getServerOptOuts(), new ServerControlPayload(true, mods.stream().map(mod -> new ServerControlPayload.Entry(mod, true, "",
						mod.equals("shieldstatus") ? List.of(new ServerControlPayload.Feature("other-player-shields", "")) : List.of())).toList(), List.of()));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}

		/** How many of three frames in a row show the last HUD again. */
		private static int repeated(ClientGameTestContext context) {
			return context.computeOnClient(mc -> {
				long usual = KeptHud.nanos;
				KeptHud.nanos = 10_000_000_000L;
				int before = KeptHud.repeated;
				for (int i = 0; i < 3; i++) Frames.draw(mc);
				KeptHud.nanos = usual;
				return KeptHud.repeated - before;
			});
		}
	}

	private static Set<String> told(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			Set<String> names = new TreeSet<>();
			ClientPlayNetworking.getGlobalReceivers().forEach(id -> names.add(id.toString()));
			ClientPlayNetworking.getReceived().forEach(id -> names.add(id.toString()));
			names.removeIf(name -> name.startsWith("fabric") || name.startsWith("appleskin:") || name.startsWith("c:"));
			return names;
		});
	}

	/** Walksy's mods and Combat Hitboxes+ have a switch of their own, which is always the same as our tile. */
	private static void ownSwitches(ClientGameTestContext context, List<OtherMod> there) {
		Map<OtherMod, String> fields = Map.of(PackMods.FOOD, "walksy.consumableoptimizer.config.ConsumableOptimizerConfig", PackMods.SHIELD_FIXES, "walksy.shieldfixes.config.ShieldFixesConfig",
				PackMods.SHIELDS, "walksy.shieldstatus.config.ShieldStatusConfig");
		fields.forEach((mod, type) -> {
			if (!there.contains(mod)) return;
			try {
				var field = Class.forName(type).getField("modEnabled");
				check(!field.getBoolean(null), mod.name + " works although our tile is off");
				mod.enabled.set(true);
				context.waitTicks(2);
				check(field.getBoolean(null), mod.name + " does not work although our tile is on");
				context.runOnClient(mc -> field.setBoolean(null, false));
				context.waitTicks(2);
				check(!mod.on(), "switching off " + mod.name + " in its own settings leaves our tile on");
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static void shulkers(ClientGameTestContext context) {
		List<String> off = described(context);
		check(off.stream().anyMatch(line -> line.contains("Diamond")), "without the mod, the game lists what is in a shulker box, but here it says " + off);
		check(!preview(context), "the preview shows although our tile is off");
		PackMods.SHULKERS.enabled.set(true);
		context.waitTicks(3);
		check(!described(context).equals(off), "nothing changes in the description of a shulker box after switching the preview on");
		context.getInput().holdKey(InputConstants.KEY_LALT);
		context.waitTicks(3);
		check(preview(context), "there is no preview with Alt");
		check(context.computeOnClient(mc -> ShulkerBoxTooltipApi.getCurrentPreviewType(true)) == PreviewType.FULL, "Alt alone does not show everything in a shulker box");
		context.getInput().releaseKey(InputConstants.KEY_LALT);
		PackMods.SHULKERS.enabled.set(false);
		context.waitTicks(3);
		check(described(context).equals(off), "switched off again, a shulker box says " + described(context) + " and not " + off);
	}

	private static boolean preview(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.player.getMainHandItem().getTooltipImage().isPresent());
	}

	private static List<String> described(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			ItemStack box = mc.player.getMainHandItem();
			return box.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(line -> line.getString()).toList();
		});
	}

	/** Something shows only while the tile is on. */
	private static void shows(ClientGameTestContext context, TestSingleplayerContext world, OtherMod mod, String command, Function<BufferedImage, Rectangle> where) {
		run(world, command);
		context.waitTicks(60);
		BufferedImage without = part(context, mod.id + "-1-off", where);
		mod.enabled.set(true);
		context.waitTicks(5);
		check(Pictures.differences(without, part(context, mod.id + "-2-on", where)) > 0, "nothing shows after switching on " + mod.name);
		mod.enabled.set(false);
		context.waitTicks(5);
		int left = Pictures.differences(without, part(context, mod.id + "-3-off-again", where));
		check(left == 0, left + " pixels are left after switching off " + mod.name);
	}

	private static BufferedImage part(ClientGameTestContext context, String name, Function<BufferedImage, Rectangle> where) {
		BufferedImage image;
		if (name.startsWith(PackMods.HITBOXES.id)) {
			// Fabric's screenshots leave out the game's debug shapes, because they are not collected like in a real frame.
			CompletableFuture<BufferedImage> drawn = context.computeOnClient(mc -> {
				Frames.drawWithShapes(mc);
				return Pictures.drawn(mc);
			});
			context.waitFor(mc -> drawn.isDone());
			image = drawn.join();
			Pictures.save(image, "pack-mods-" + name);
		} else {
			image = Pictures.take(context, "pack-mods-" + name);
		}
		Rectangle at = where.apply(image);
		return image.getSubimage(at.x, at.y, at.width, at.height);
	}

	private static void run(TestSingleplayerContext world, String... commands) {
		for (String command : commands) world.getServer().runCommand(command);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
