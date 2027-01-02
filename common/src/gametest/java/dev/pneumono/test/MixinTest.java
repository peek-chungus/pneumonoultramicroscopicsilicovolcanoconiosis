package dev.pneumono.test;

import com.google.common.util.concurrent.Uninterruptibles;
import com.mojang.authlib.GameProfile;
import de.keksuccino.fancymenu.LogoStandIn;
import dev.pneumono.client.Modules;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.client.gui.ClientTitleScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.visual.Capes;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThrottlingChunkTaskDispatcher;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ChunkPos;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** Checks places where our changes to the game meet its own rules, or another mod that changes the same number. */
public final class MixinTest implements FabricClientGameTest {
	private final List<String> problems = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		try {
			changesByOthers();
			headInText(context, () -> fade(context));
			messages(context);
			title(context);
			otherTitle(context);
			otherLogo(context);
			OtherMod.closeDelay = 50;
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				check(OtherMod.usedDelay == 50, "another mod asked for a loading screen delay of 50 ms, but the game used " + OtherMod.usedDelay);
				Chunks.waitFor(world);
				chat(context);
				capeForOthers(context);
				hiddenCape(context, world);
				pauseMenu(context);
				backAgain(context, world);
			}
			Modules.FAST_WORLD_LOAD.enabled.set(true);
			// EarlyWorldTest has this part.
			Modules.FAST_WORLD_LOAD.warmUp.set(false);
			OtherMod.usedDelay = -1;
			// Only a new world has a delay.
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				check(OtherMod.usedDelay == 0, "Fast world load left a loading screen delay of " + OtherMod.usedDelay + " ms");
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		} finally {
			OtherMod.fade = OtherMod.chatLines = 0;
			OtherMod.closeDelay = 0;
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	/** Land is made in our own way only if no other mod changes how the game does it. */
	private void changesByOthers() {
		check(!OnlyTheGame.unchanged(Screen.class), "nobody notices that another mod changes the game's screens");
		check(OnlyTheGame.unchanged(ThrottlingChunkTaskDispatcher.class), "a mod that only reads something counts as one that changes it");
		if (!FabricLoader.getInstance().isModLoaded("moonrise")) check(OnlyTheGame.MAKES_LAND, "another mod changes how land is made");
	}

	/** Text can have a player's head in it. After everything is loaded again, drawing the old picture of the skin crashes the game. */
	private void headInText(ClientGameTestContext context, Runnable reload) {
		PlayerSkinRenderCache.RenderInfo head = context.computeOnClient(mc ->
				mc.playerSkinRenderCache().getOrDefault(ResolvableProfile.createResolved(new GameProfile(new UUID(1, 2), "Somebody"))));
		check(!context.computeOnClient(mc -> head.textureView().isClosed()), "the head of a player has no picture");
		reload.run();
		check(!context.computeOnClient(mc -> head.textureView().isClosed()), "after a reload, text still draws a player's head with the old picture, which is gone");
	}

	/** Into the next chunk and right back, while all of the game's threads are busy. All land in view has to stay loaded, or come back. */
	private void backAgain(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode spectator @a");
		moveTo(context, world, 8);
		check(landInView(context, world), "some land around the player is never loaded");
		int threads = Runtime.getRuntime().availableProcessors();
		CountDownLatch busy = new CountDownLatch(threads);
		for (int i = 0; i < threads; i++) Util.backgroundExecutor().execute(() -> {
			Uninterruptibles.sleepUninterruptibly(Duration.ofSeconds(2));
			busy.countDown();
		});
		moveTo(context, world, 24);
		moveTo(context, world, 8);
		check(busy.getCount() == threads, "the threads were not busy for long enough, so this tested nothing");
		context.waitFor(mc -> busy.getCount() == 0, 400);
		context.waitTicks(20);
		check(landInView(context, world), "land at the edge of the view is not loaded anymore after going into the next chunk and right back");
	}

	/** Until the server knows it too. It waits for the answer of the game. */
	private static void moveTo(ClientGameTestContext context, TestSingleplayerContext world, int place) {
		world.getServer().runCommand("tp @a " + place + " 100 " + place);
		for (int i = 0; i < 100 && world.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().getFirst().getLastSectionPos().x()) != place >> 4; i++) context.waitTick();
	}

	private static boolean landInView(ClientGameTestContext context, TestSingleplayerContext world) {
		for (int i = 0; i < 40; i++) {
			if (world.getServer().computeOnServer(server -> {
				ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
				List<ChunkPos> chunks = new ArrayList<>();
				player.getChunkTrackingView().forEach(chunks::add);
				return chunks.stream().allMatch(p -> player.level().getChunkSource().chunkMap.getChunkToSend((p.getMinBlockX() >> 4) & 0xFFFFFFFFL | (long) (p.getMinBlockZ() >> 4) << 32) != null);
			})) return true;
			context.waitTicks(10);
		}
		return false;
	}

	/** The thread that downloads resource packs takes its message away, but only the main thread may touch the list of messages. */
	private void messages(ClientGameTestContext context) {
		AtomicReference<Boolean> right = new AtomicReference<>();
		ToastManager list = context.computeOnClient(mc -> new ToastManager(mc, mc.options) {
			@Override
			public <T extends Toast> T getToast(Class<? extends T> kind, Object which) {
				right.set(mc.isSameThread());
				return super.getToast(kind, which);
			}
		});
		new Thread(() -> SystemToast.forceHide(list, new SystemToast.SystemToastId())).start();
		context.waitFor(mc -> right.get() != null, 200);
		check(right.get(), "a thread that downloads resource packs reads the list of messages while the game may be changing it");
	}

	/** The screen with the logo normally takes 2 s to fade. */
	private void fade(ClientGameTestContext context) {
		OtherMod.fade = 50;
		double other = fadeSeconds(context);
		OtherMod.fade = 0;
		Modules.QUICK_START.enabled.set(true);
		double ours = fadeSeconds(context);
		Modules.QUICK_START.enabled.set(false);
		check(other < 1.5, "another mod made the logo fade in 0.1 s, but it took " + other);
		check(ours < 1.5, "with Quick start the logo took " + ours + " s to fade");
	}

	/** Essential draws its menu over what every screen draws. It has to be there on our title screen too. */
	private void title(ClientGameTestContext context) {
		Modules.LOOK.enabled.set(true);
		context.setScreen(TitleScreen::new);
		context.waitTicks(3);
		OtherMod.DRAWN_OVER.clear();
		context.waitTicks(3);
		Screen title = context.computeOnClient(mc -> Game.screen());
		check(title instanceof ClientTitleScreen, "this is not our title screen, so this tests nothing: " + title);
		check(OtherMod.DRAWN_OVER.contains(title), "another mod draws something on every screen, but it is missing on our title screen");
		Modules.LOOK.enabled.set(false);
		context.setScreen(TitleScreen::new);
	}

	/** A mod that shows the game's title screen under another name must not keep ours away, or the button for our settings. */
	private void otherTitle(ClientGameTestContext context) {
		OtherMod.ownTitle = true;
		OtherMod.Title.shown = 0;
		Modules.LOOK.enabled.set(true);
		context.setScreen(TitleScreen::new);
		context.waitTicks(3);
		Screen title = context.computeOnClient(mc -> Game.screen());
		check(OtherMod.Title.shown > 0, "the other mod did not show its title screen, so this tests nothing");
		check(title instanceof ClientTitleScreen, "another mod shows the game's title screen under another name, and ours never comes up, but " + title.getClass().getName());
		Modules.LOOK.enabled.set(false);
		context.setScreen(TitleScreen::new);
		context.waitTicks(3);
		check(context.computeOnClient(mc -> Game.screen() instanceof OtherMod.Title && Game.screen().children().stream().anyMatch(c -> c instanceof AbstractWidget w && w.getMessage().getString().equals("Client settings"))),
				"another mod shows the game's title screen under another name, and the button for our settings is missing there");
		OtherMod.ownTitle = false;
		context.setScreen(TitleScreen::new);
	}

	/** FancyMenu draws the game's logo, splash text and version as widgets, right over the name and the version on our title screen. */
	private void otherLogo(ClientGameTestContext context) {
		OtherMod.logo = true;
		for (boolean ours : new boolean[] {true, false}) {
			OtherMod.logos = 0;
			Modules.LOOK.enabled.set(ours);
			context.setScreen(TitleScreen::new);
			context.waitTicks(3);
			context.takeScreenshot("mixin-other-logo-" + ours);
			boolean there = context.computeOnClient(mc -> Game.screen().children().stream().anyMatch(LogoStandIn.class::isInstance));
			check(OtherMod.logos > 0, "the other mod did not add the game's logo, so this tests nothing");
			check(there != ours, ours ? "another mod has a widget draw the game's logo, and it lies over the name on our title screen" : "another mod's logo is gone from the game's own title screen");
		}
		OtherMod.logo = false;
		context.setScreen(TitleScreen::new);
	}

	/** Our button goes next to the options, and all of the game's buttons stay where they are without us, whatever small buttons are further down. */
	private void pauseMenu(ClientGameTestContext context) {
		OtherMod.smallButton = true;
		context.setScreen(() -> new PauseScreen(true));
		context.waitTicks(3);
		context.takeScreenshot("mixin-pause-menu");
		String where = context.computeOnClient(mc -> {
			AbstractWidget ours = null, options = null, leave = null, small = null;
			int lowest = 0;
			for (GuiEventListener child : Game.screen().children()) {
				if (!(child instanceof AbstractWidget w)) continue;
				switch (w.getMessage().getString()) {
					case "Client settings" -> ours = w;
					case "Options..." -> options = w;
					case "Save and Quit to Title" -> leave = w;
					case "W" -> small = w;
					default -> lowest = Math.max(lowest, w.getBottom());
				}
			}
			if (ours == null || options == null || leave == null || small == null) return "is missing";
			if (leave.getY() != Math.max(lowest, options.getBottom()) + 4) return "moved the one that leaves the world to " + leave.getY();
			return ours.getY() == options.getY() && ours.getX() >= leave.getRight() && ours.getRight() <= Game.screen().width && ours.getWidth() == ours.getHeight() ? "" : "is at " + ours.getX() + "," + ours.getY() + " and " + ours.getWidth() + " wide";
		});
		check(where.isEmpty(), "our button in the pause menu " + where);
		OtherMod.smallButton = false;
		context.setScreen(() -> null);
	}

	private static double fadeSeconds(ClientGameTestContext context) {
		long[] loaded = {0};
		context.runOnClient(mc -> mc.reloadResourcePacks().thenRun(() -> loaded[0] = System.nanoTime()));
		context.waitFor(mc -> loaded[0] != 0 && !Game.loading(), 2400);
		return (System.nanoTime() - loaded[0]) / 1e9;
	}

	/** The game keeps 100 lines, we keep 1000 and some mods more. The longest history should win. */
	private void chat(ClientGameTestContext context) throws ReflectiveOperationException {
		OtherMod.chatLines = 2000;
		int other = chatLinesAfter(context, 150);
		Modules.SIDEBAR_AND_CHAT.history.set(true);
		Modules.SIDEBAR_AND_CHAT.enabled.set(true);
		int both = chatLinesAfter(context, 1100);
		OtherMod.chatLines = 0;
		int ours = chatLinesAfter(context, 1);
		Modules.SIDEBAR_AND_CHAT.enabled.set(false);
		int none = chatLinesAfter(context, 1);
		check(other >= 150 && both >= 1250 && ours == 1000 && none == 100,
				"lines kept of at least 150 with another mod's 2000: " + other + ", of 1250 with ours too: " + both + ", ours alone: " + ours + ", neither: " + none);
	}

	private static int chatLinesAfter(ClientGameTestContext context, int more) throws ReflectiveOperationException {
		return context.computeOnClient(mc -> {
			for (int i = 0; i < more; i++) Game.showMessage("line " + i);
			return ((List<?>) field(ChatComponent.class, "allMessages").get(Game.chat())).size();
		});
	}

	/** Without "Also on elytra", the wings must look as they do without our cape. The game shows no cape there if the player hid it. */
	private void hiddenCape(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		world.getServer().runCommand("item replace entity @a armor.chest with elytra");
		context.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			PlayerInfo info = mc.player.connection.getPlayerInfo(mc.player.getUUID());
			PlayerSkin skin = info.getSkin();
			ClientAsset.Texture own = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("pneumono", "cape/frost"));
			PlayerSkin withCape = new PlayerSkin(skin.body(), own, null, skin.model(), skin.secure());
			field(PlayerInfo.class, "skinLookup").set(info, (Supplier<PlayerSkin>) () -> withCape);
		});
		Modules.CAPES.design.set(Capes.Design.VOLCANO);
		Modules.CAPES.elytra.set(false);
		for (boolean shown : new boolean[] {true, false}) {
			context.runOnClient(mc -> {
				mc.options.setModelPart(PlayerModelPart.CAPE, shown);
				mc.options.broadcastOptions();
			});
			context.waitFor(mc -> mc.player.isModelPartShown(PlayerModelPart.CAPE) == shown);
			String without = wings(context, "mixin-wings-" + shown);
			Modules.CAPES.enabled.set(true);
			String with = wings(context, "mixin-wings-" + shown + "-capes");
			Modules.CAPES.enabled.set(false);
			check(with.equals(without), "with the player's own cape " + (shown ? "shown" : "hidden") + ", Capes changed the wings from " + without + " to " + with);
		}
		context.runOnClient(mc -> {
			mc.options.setModelPart(PlayerModelPart.CAPE, true);
			mc.options.broadcastOptions();
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	/** Wavey Capes and others draw the cape that the player has. They ask for it in every frame. */
	private void capeForOthers(ClientGameTestContext context) {
		PlayerSkin own = context.computeOnClient(mc -> mc.player.getSkin());
		Modules.CAPES.enabled.set(true);
		Modules.CAPES.animated.set(false); // VisualTest looks at the moving ones
		for (Capes.Design design : Capes.Design.values()) {
			Modules.CAPES.design.set(design);
			PlayerSkin worn = context.computeOnClient(mc -> mc.player.getSkin());
			String cape = worn.cape() == null ? "none" : worn.cape().id().toString();
			check(cape.equals("pneumono:cape/" + design.name().toLowerCase()) && worn.body().equals(own.body()) && worn.model() == own.model(), "the cape " + design + " is " + cape + " for other mods");
			check(context.computeOnClient(mc -> mc.player.getSkin() == worn && Modules.CAPES.dress(worn, true) == worn), "each question for the cape makes a new skin");
		}
		Modules.CAPES.animated.reset();
		Modules.CAPES.enabled.set(false);
		check(context.computeOnClient(mc -> mc.player.getSkin()).equals(own), "other mods still see a cape after Capes was switched off");
	}

	/** The texture the game picks for the player's elytra. */
	private static String wings(ClientGameTestContext context, String screenshot) throws ReflectiveOperationException {
		context.waitTicks(5);
		context.takeScreenshot(screenshot);
		return context.computeOnClient(mc -> {
			Method texture = WingsLayer.class.getDeclaredMethod("getPlayerElytraTexture", HumanoidRenderState.class);
			texture.setAccessible(true);
			Object id = texture.invoke(null, mc.getEntityRenderDispatcher().extractEntity(mc.player, 1));
			return id == null ? "minecraft:textures/entity/equipment/wings/elytra.png" : id.toString();
		});
	}

	private static Field field(Class<?> type, String name) throws NoSuchFieldException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private void check(boolean ok, String problem) {
		if (!ok) problems.add(problem);
	}
}
