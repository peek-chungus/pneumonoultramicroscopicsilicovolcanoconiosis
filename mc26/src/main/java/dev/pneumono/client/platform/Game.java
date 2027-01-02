package dev.pneumono.client.platform;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.impl.client.rendering.hud.HudElementRegistryImpl;
import net.fabricmc.fabric.impl.client.rendering.hud.HudLayer;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.core.UiScale;
import net.minecraft.client.DeltaTracker;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.client.CameraType;
import org.lwjgl.sdl.SDLMouse;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.Holder;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.nio.file.Path;
import java.util.ArrayList;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Game calls that are named differently between Minecraft versions. */
public final class Game {
	/** Whether the client itself waits between frames for the FPS limit. This version of the game does that well enough. */
	public static final boolean SPACES_FRAMES = false;
	/** The class that works out the HUD. */
	public static final Class<?> HUD = Hud.class;

	/** Long enough to read two sentences. */
	private static final SystemToast.SystemToastId NOTE = new SystemToast.SystemToastId(10_000L);

	private Game() {}

	public static Screen screen() {
		return Minecraft.getInstance().gui.screen();
	}

	public static void setScreen(Screen screen) {
		Minecraft.getInstance().gui.setScreen(screen);
	}

	public static ChatComponent chat() {
		return Minecraft.getInstance().gui.hud.getChat();
	}

	/** What a text says, without its looks. */
	public static String plain(FormattedText text) {
		return text.getString(FormattedText.DEFAULT_MAX_ITERATION);
	}

	/** Goes through the parts of a text with their looks. */
	public static void visit(FormattedText text, FormattedText.StyledContentConsumer<Unit> parts) {
		text.visitUnbounded(parts, Style.EMPTY);
	}

	/** Has the game look again whether VSync should be on. */
	public static void vsyncChanged() {
		Minecraft.getInstance().invalidateSurfaceConfiguration();
	}

	/** Draws all land from scratch. */
	public static void redrawLand() {
		Minecraft.getInstance().levelExtractor.allChanged();
	}

	/** Whether the loading screen with the logo is still up. */
	public static boolean loading() {
		return Minecraft.getInstance().gui.overlay() != null;
	}

	/** Shows a line in chat to this player only, and reads it to players who use the narrator. Nothing is sent. */
	public static void showMessage(String text) {
		Component message = Component.literal(text);
		chat().addClientSystemMessage(message);
		Minecraft.getInstance().getNarrator().saySystemQueued(message);
	}

	/** Shows a note in the corner of the screen, also outside a world, and reads it to players who use the narrator. */
	public static void showNote(String title, String text) {
		Minecraft minecraft = Minecraft.getInstance();
		SystemToast.add(minecraft.gui.toastManager(), NOTE, Component.literal(title), Component.literal(text));
		minecraft.getNarrator().saySystemQueued(Component.literal(title + ". " + text));
	}

	/** Plays one of the client's own sounds, to this player only. */
	public static void playSound(Identifier sound, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(SoundEvent.createVariableRangeEvent(sound)), 1, volume));
	}

	/** Shows a folder in the file manager. */
	public static void openFolder(Path folder) {
		Blaze3D.openPath(folder);
	}

	/** Shows a line above the hotbar for a moment. An empty one takes it away. */
	public static void showStatus(String text) {
		Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(text), false);
	}

	/** Lets the player type for a text box that is not chosen right now. This version only sends letters when asked to. */
	public static void typing(EditBox box, boolean on) {
		Minecraft.getInstance().onTextInputFocusChange(box, on);
	}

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
		Screens.getWidgets(screen).add(widget);
	}

	/** Items get their components from the first world or server. Making a stack before that crashes the game. */
	public static boolean itemsReady() {
		return Items.DIAMOND_CHESTPLATE.builtInRegistryHolder().areComponentsBound();
	}

	public static boolean visible(AbstractWidget widget) {
		return widget.isVisible();
	}

	public static void show(AbstractWidget widget, boolean shown) {
		widget.setVisible(shown);
	}

	/** What the camera is attached to, or null outside a world. */
	public static Entity cameraEntity() {
		return Minecraft.getInstance().gameRenderer.mainCamera().entity();
	}

	public static Vec3 cameraPlace() {
		return Minecraft.getInstance().gameRenderer.mainCamera().position();
	}

	/** The way the camera looks, one block long. */
	public static Vec3 cameraLook() {
		return new Vec3(new Vector3f(Minecraft.getInstance().gameRenderer.mainCamera().forwardVector()));
	}

	/** Whether the player switched the HUD off with F1. */
	public static boolean hudHidden() {
		return Minecraft.getInstance().gui.hud.isHidden();
	}

	/** What F5 does, but to this view. */
	public static void setView(CameraType view) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean first = minecraft.options.getCameraType().isFirstPerson();
		minecraft.options.setCameraType(view);
		if (first != view.isFirstPerson()) minecraft.gameRenderer.checkEntityPostEffect(view.isFirstPerson() ? minecraft.getCameraEntity() : null);
	}

	public static float fov() {
		return Minecraft.getInstance().gameRenderer.mainCamera().getFov();
	}

	/** The key or mouse button the player put this on. */
	public static InputConstants.Key boundKey(KeyMapping mapping) {
		return KeyMappingHelper.getBoundKeyOf(mapping);
	}

	/** Whether the key is down right now, also while a screen is open. */
	public static boolean held(KeyMapping mapping) {
		InputConstants.Key key = boundKey(mapping);
		int value = key.getValue();
		if (key.equals(InputConstants.UNKNOWN)) return false;
		return switch (key.getType()) {
			case MOUSE -> (SDLMouse.SDL_GetMouseState((FloatBuffer) null, null) & 1 << value - 1) != 0;
			case KEYBOARD -> InputConstants.isKeyDown(value);
		};
	}

	/** A command for the chat that the server never hears of. */
	public static void registerCommand(String name, Runnable run) {
		ClientCommandRegistrationCallback.EVENT.register((commands, registries) -> commands.register(ClientCommands.literal(name).executes(context -> {
			run.run();
			return 1;
		})));
	}

	/** Whether a boss is thickening the fog. */
	public static boolean bossFog() {
		return Minecraft.getInstance().gui.hud.getBossOverlay().shouldCreateWorldFog();
	}

	public static void registerKey(KeyMapping key) {
		KeyMappingHelper.registerKeyMapping(key);
	}

	public static void registerHud(Identifier id, Consumer<Draw> hud) {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, graphics -> hud.accept(new Draw(graphics)));
	}

	/** Everything that draws a part of the HUD. Fabric doesn't tell, so this looks into it. */
	public static List<Object> hudParts() {
		List<Object> parts = new ArrayList<>();
		for (HudElementRegistryImpl.RootLayer root : HudElementRegistryImpl.ROOT_ELEMENTS.values()) {
			for (HudLayer layer : root.layers()) if (!layer.isRemoved()) parts.add(layer.element(graphics -> {}));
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
		HudElementRegistry.replaceElement(element, original -> new HudElement() {
			@Override
			public void update(DeltaTracker delta) {
				original.update(delta);
			}

			@Override
			public void extractRenderState(GuiGraphicsExtractor graphics) {
				wrapper.accept(new Draw(graphics), () -> original.extractRenderState(graphics));
			}
		});
	}
}
