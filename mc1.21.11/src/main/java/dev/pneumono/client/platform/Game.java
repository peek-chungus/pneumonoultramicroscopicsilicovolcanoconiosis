package dev.pneumono.client.platform;

import dev.pneumono.client.Benchmark;
import dev.pneumono.client.ZoomState;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.impl.client.rendering.hud.HudElementRegistryImpl;
import net.fabricmc.fabric.impl.client.rendering.hud.HudLayer;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.core.UiScale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.client.CameraType;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import net.minecraft.world.entity.player.ChatVisiblity;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Game calls that are named differently between Minecraft versions. */
public final class Game {
	/** Whether the client itself waits between frames for the FPS limit. */
	public static final boolean SPACES_FRAMES = true;
	/** The class that works out the HUD. */
	public static final Class<?> HUD = Gui.class;

	/** Long enough to read two sentences. */
	private static final SystemToast.SystemToastId NOTE = new SystemToast.SystemToastId(10_000L);

	private Game() {}

	public static Screen screen() {
		return Minecraft.getInstance().screen;
	}

	public static void setScreen(Screen screen) {
		Minecraft.getInstance().setScreen(screen);
	}

	public static ChatComponent chat() {
		return Minecraft.getInstance().gui.getChat();
	}

	/** What a text says, without its looks. */
	public static String plain(FormattedText text) {
		return text.getString();
	}

	/** Goes through the parts of a text with their looks. */
	public static void visit(FormattedText text, FormattedText.StyledContentConsumer<Unit> parts) {
		text.visit(parts, Style.EMPTY);
	}

	/** Has the game look again whether VSync should be on. A benchmark runs without it, whatever the player has set. */
	public static void vsyncChanged() {
		Minecraft.getInstance().getWindow().updateVsync(Benchmark.vsync());
	}

	/** Draws all land from scratch. */
	public static void redrawLand() {
		Minecraft.getInstance().levelRenderer.allChanged();
	}

	/** Whether the loading screen with the logo is still up. */
	public static boolean loading() {
		return Minecraft.getInstance().getOverlay() != null;
	}

	/**
	 * Shows a line in chat to this player only, and reads it to players who use the narrator. Nothing is sent. With the chat set to
	 * "Hidden", this version would hide it as well, so it becomes a note in the corner then.
	 */
	public static void showMessage(String text) {
		if (Minecraft.getInstance().options.chatVisibility().get() == ChatVisiblity.HIDDEN) {
			showNote("Client", text);
			return;
		}
		Component message = Component.literal(text);
		chat().addMessage(message);
		Minecraft.getInstance().getNarrator().saySystemQueued(message);
	}

	/** Shows a note in the corner of the screen, also outside a world, and reads it to players who use the narrator. */
	public static void showNote(String title, String text) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.getToastManager().addToast(SystemToast.multiline(minecraft, NOTE, Component.literal(title), Component.literal(text)));
		minecraft.getNarrator().saySystemQueued(Component.literal(title + ". " + text));
	}

	/** Plays one of the client's own sounds, to this player only. */
	public static void playSound(Identifier sound, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(sound), 1, volume));
	}

	/** Shows a folder in the file manager. */
	public static void openFolder(Path folder) {
		Util.getPlatform().openPath(folder);
	}

	/** Shows a line above the hotbar for a moment. An empty one takes it away. */
	public static void showStatus(String text) {
		Minecraft.getInstance().gui.setOverlayMessage(Component.literal(text), false);
	}

	/** Lets the player type for a text box that is not chosen right now. This version always sends letters. */
	public static void typing(EditBox box, boolean on) {}

	/** Whether the F3 screen is open. It fills the corners, so the HUD makes way. Hitboxes and chunk borders alone do not. */
	public static boolean debugScreen() {
		return Minecraft.getInstance().debugEntries.isOverlayVisible();
	}

	/** Whether the player has the boxes on that {@link #showHitboxes} switches. */
	public static boolean hitboxes() {
		return Minecraft.getInstance().debugEntries.getStatus(DebugScreenEntries.ENTITY_HITBOXES) == DebugScreenEntryStatus.ALWAYS_ON;
	}

	/** The boxes around everything that moves, the same as F3 and B. The game saves this. */
	public static void showHitboxes(boolean show) {
		Minecraft.getInstance().debugEntries.setStatus(DebugScreenEntries.ENTITY_HITBOXES, show ? DebugScreenEntryStatus.ALWAYS_ON : DebugScreenEntryStatus.NEVER);
	}

	/** The size of the client's menus and HUD next to the game's own GUI. */
	public static float uiScale() {
		Window window = Minecraft.getInstance().getWindow();
		return UiScale.of(window.getGuiScale(), window.getWidth(), window.getHeight());
	}

	/** Adds a widget to a screen that isn't the client's. */
	public static void addWidget(Screen screen, AbstractWidget widget) {
		Screens.getButtons(screen).add(widget);
	}

	/** Items are always complete in this version. */
	public static boolean itemsReady() {
		return true;
	}

	public static boolean visible(AbstractWidget widget) {
		return widget.visible;
	}

	public static void show(AbstractWidget widget, boolean shown) {
		widget.visible = shown;
	}

	/** What the camera is attached to, or null outside a world. */
	public static Entity cameraEntity() {
		return Minecraft.getInstance().gameRenderer.getMainCamera().entity();
	}

	public static Vec3 cameraPlace() {
		return Minecraft.getInstance().gameRenderer.getMainCamera().position();
	}

	/** The way the camera looks, one block long. */
	public static Vec3 cameraLook() {
		return new Vec3(new Vector3f(Minecraft.getInstance().gameRenderer.getMainCamera().forwardVector()));
	}

	/** Whether the player switched the HUD off with F1. */
	public static boolean hudHidden() {
		return Minecraft.getInstance().options.hideGui;
	}

	/** What F5 does, but to this view. */
	public static void setView(CameraType view) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean first = minecraft.options.getCameraType().isFirstPerson();
		minecraft.options.setCameraType(view);
		if (first != view.isFirstPerson()) minecraft.gameRenderer.checkEntityPostEffect(view.isFirstPerson() ? minecraft.getCameraEntity() : null);
		minecraft.levelRenderer.needsUpdate();
	}

	public static float fov() {
		return ZoomState.lastFov();
	}

	/** The key or mouse button the player put this on. */
	public static InputConstants.Key boundKey(KeyMapping mapping) {
		return KeyBindingHelper.getBoundKeyOf(mapping);
	}

	/** Whether the key is down right now, also while a screen is open. */
	public static boolean held(KeyMapping mapping) {
		InputConstants.Key key = boundKey(mapping);
		int value = key.getValue();
		if (key.equals(InputConstants.UNKNOWN)) return false;
		return switch (key.getType()) {
			case MOUSE -> GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), value) == GLFW.GLFW_PRESS;
			case KEYSYM -> InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), value);
			default -> false;
		};
	}

	/** A command for the chat that the server never hears of. */
	public static void registerCommand(String name, Runnable run) {
		ClientCommandRegistrationCallback.EVENT.register((commands, registries) -> commands.register(ClientCommandManager.literal(name).executes(context -> {
			run.run();
			return 1;
		})));
	}

	/** Whether a boss is thickening the fog. */
	public static boolean bossFog() {
		return Minecraft.getInstance().gui.getBossOverlay().shouldCreateWorldFog();
	}

	public static void registerKey(KeyMapping key) {
		KeyBindingHelper.registerKeyBinding(key);
	}

	public static void registerHud(Identifier id, Consumer<Draw> hud) {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, (graphics, delta) -> hud.accept(new Draw(graphics)));
	}

	/** Everything that draws a part of the HUD. Fabric doesn't tell, so this looks into it. */
	@SuppressWarnings("deprecation")
	public static List<Object> hudParts() {
		List<Object> parts = new ArrayList<>();
		for (HudElementRegistryImpl.RootLayer root : HudElementRegistryImpl.ROOT_ELEMENTS.values()) {
			for (HudLayer layer : root.layers()) if (!layer.isRemoved()) parts.add(layer.element((graphics, delta) -> {}));
		}
		try {
			Field listeners = HudRenderCallback.EVENT.getClass().getDeclaredField("handlers");
			listeners.setAccessible(true);
			parts.addAll(List.of((Object[]) listeners.get(HudRenderCallback.EVENT)));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		return parts;
	}

	/** The wrapper decides how, and whether, the game's sidebar is drawn. */
	public static void wrapSidebar(BiConsumer<Draw, Runnable> wrapper) {
		wrap(VanillaHudElements.SCOREBOARD, wrapper);
	}

	/** Like {@link #wrapSidebar}, for the chat while the chat box is closed. */
	public static void wrapChat(BiConsumer<Draw, Runnable> wrapper) {
		wrap(VanillaHudElements.CHAT, wrapper);
	}

	private static void wrap(Identifier element, BiConsumer<Draw, Runnable> wrapper) {
		HudElementRegistry.replaceElement(element, original -> (graphics, delta) -> wrapper.accept(new Draw(graphics), () -> original.render(graphics, delta)));
	}
}
