package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.TextOrder;
import dev.pneumono.core.LeftToRight;
import dev.pneumono.core.UiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The 2D drawing the client needs, in one shape for every Minecraft version. */
public final class Draw {
	private final GuiGraphics graphics;
	private static final Identifier TOTEM = Identifier.withDefaultNamespace("item/totem_of_undying");
	private final Font font = Minecraft.getInstance().font;

	/** How high the game draws a player who stands, in blocks. */
	private static final float CHARACTER = 1.875F;

	private final float scale;

	public Draw(GuiGraphics graphics) {
		this(graphics, 1);
	}

	private Draw(GuiGraphics graphics, float scale) {
		this.graphics = graphics;
		this.scale = scale;
	}

	/** Everything drawn through the result is resized, and its screen size grows to match. Call {@link #pop} when done. */
	public Draw scaled(float scale) {
		push(0, 0, scale);
		return new Draw(graphics, scale);
	}

	public int screenWidth() {
		return UiScale.units(graphics.guiWidth(), scale);
	}

	public int screenHeight() {
		return UiScale.units(graphics.guiHeight(), scale);
	}

	/** How wide a text is once it is drawn. Arabic letters join up then, and joined ones have another width. */
	public static int width(Font font, String text) {
		return LeftToRight.is(text) ? font.width(text) : font.width(TextOrder.of(text));
	}

	public int textWidth(String text) {
		return width(font, text);
	}

	public void text(String text, int x, int y, int color) {
		text(text, x, y, color, true);
	}

	public void plainText(String text, int x, int y, int color) {
		text(text, x, y, color, false);
	}

	private void text(String text, int x, int y, int color, boolean shadow) {
		if (LeftToRight.is(text)) graphics.drawString(font, FormattedCharSequence.forward(text, Style.EMPTY), x, y, color, shadow);
		else graphics.drawString(font, text, x, y, color, shadow);
	}

	public int textWidth(Component text) {
		return font.width(text);
	}

	public void plainText(Component text, int x, int y, int color) {
		graphics.drawString(font, text, x, y, color, false);
	}

	public void centeredText(String text, int x, int y, int color) {
		text(text, x - textWidth(text) / 2, y, color);
	}

	public void fill(int x1, int y1, int x2, int y2, int color) {
		graphics.fill(x1, y1, x2, y2, color);
	}

	/** Turns the colors around that are behind it, as the game's own crosshair does. All of the way in white, and less in gray. */
	public void invert(int x1, int y1, int x2, int y2, int color) {
		graphics.fill(RenderPipelines.GUI_INVERT, x1, y1, x2, y2, color);
	}

	public void outline(int x, int y, int width, int height, int color) {
		graphics.renderOutline(x, y, width, height, color);
	}

	public void item(ItemStack stack, int x, int y) {
		graphics.renderItem(stack, x, y);
	}

	/** One of the game's pictures for menus, like that of its buttons. */
	public void sprite(Identifier sprite, int x, int y, int width, int height) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height);
	}

	/** Draws a part of a picture this big. The part and the whole picture are given in the picture's own dots. */
	public void picture(Identifier picture, int x, int y, int width, int height, int left, int top, int partWidth, int partHeight, float wholeWidth, float wholeHeight) {
		graphics.blit(picture, x, y, x + width, y + height, left / wholeWidth, (left + partWidth) / wholeWidth, top / wholeHeight, (top + partHeight) / wholeHeight);
	}

	/** A strip of the fire that the game shows to who burns, from {@code from} to {@code to} of its width. It burns as in the game, also with a resource pack. */
	public void fire(int x1, int y1, int x2, int y2, float from, float to) {
		TextureAtlasSprite fire = Minecraft.getInstance().getAtlasManager().get(ModelBakery.FIRE_1);
		graphics.blit(fire.atlasLocation(), x1, y1, x2, y2, fire.getU(from), fire.getU(to), fire.getV0(), fire.getV1());
	}

	/** The picture of a totem. Before the first world the game can't make items yet, so this doesn't ask for one. */
	public void totem(int x, int y, int size) {
		TextureAtlasSprite totem = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.ITEMS).getSprite(TOTEM);
		graphics.blit(totem.atlasLocation(), x, y, x + size, y + size, totem.getU0(), totem.getU1(), totem.getV0(), totem.getV1());
	}

	/**
	 * A whole player in 3D. The game has one place for this, so only one of them can be on a screen.
	 *
	 * @param x    its middle, and the same for y
	 * @param high from the feet to the top of the head
	 * @param turn how far it is turned to its left, in degrees, and the same for the head on top of that
	 * @param tilt how far the viewer looks down on it
	 * @param down how far it looks down
	 * @param age  in seconds, for its breath
	 */
	public void character(PlayerSkin skin, float x, float y, float high, float turn, float headTurn, float tilt, float down, float age) {
		Options options = Minecraft.getInstance().options;
		AvatarRenderState state = new AvatarRenderState();
		state.entityType = EntityType.PLAYER;
		state.boundingBoxWidth = 0.6F;
		state.boundingBoxHeight = CHARACTER;
		state.eyeHeight = 1.62F;
		state.skin = skin;
		state.ageInTicks = age * 20;
		state.bodyRot = 180 + turn;
		state.yRot = headTurn;
		state.xRot = down;
		state.showHat = options.isModelPartEnabled(PlayerModelPart.HAT);
		state.showJacket = options.isModelPartEnabled(PlayerModelPart.JACKET);
		state.showLeftPants = options.isModelPartEnabled(PlayerModelPart.LEFT_PANTS_LEG);
		state.showRightPants = options.isModelPartEnabled(PlayerModelPart.RIGHT_PANTS_LEG);
		state.showLeftSleeve = options.isModelPartEnabled(PlayerModelPart.LEFT_SLEEVE);
		state.showRightSleeve = options.isModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
		state.showCape = Modules.CAPES.on() || options.isModelPartEnabled(PlayerModelPart.CAPE);
		Quaternionf viewer = new Quaternionf().rotateX((float) Math.toRadians(tilt)), whole = new Quaternionf().rotateZ((float) Math.PI).mul(viewer);
		// The game takes the place in its own units, whatever the size of this.
		float unit = graphics.pose().m00(), middleX = unit * x + graphics.pose().m20(), middleY = unit * y + graphics.pose().m21(), side = unit * high;
		int left = Math.round(middleX - side * 0.5F), top = Math.round(middleY - side * 0.62F);
		graphics.submitEntityRenderState(state, side / CHARACTER, new Vector3f(0, CHARACTER / 2, 0), whole, viewer, left, top, left + Math.round(side), top + Math.round(side * 1.24F));
	}

	public void clip(int x1, int y1, int x2, int y2) {
		graphics.enableScissor(x1, y1, x2, y2);
	}

	public void unclip() {
		graphics.disableScissor();
	}

	/** How many dots of the monitor a unit has. */
	public float dots() {
		return graphics.pose().m00() * Minecraft.getInstance().getWindow().getGuiScale();
	}

	/** Where everything begins right now, in dots of the monitor. */
	public float left() {
		return graphics.pose().m20() * Minecraft.getInstance().getWindow().getGuiScale();
	}

	public float top() {
		return graphics.pose().m21() * Minecraft.getInstance().getWindow().getGuiScale();
	}

	/** Lets {@link dev.pneumono.client.gui.GlassPane} work on everything that was drawn so far. At most once in a frame. */
	public void glass() {
		graphics.nextStratum();
		graphics.blurBeforeThisStratum();
	}

	/** @param scale how many units a step in the places of these is */
	public void quads(Quads quads, float scale) {
		Matrix3x2f pose = new Matrix3x2f(graphics.pose()).scale(scale, scale);
		((ClippedElements) graphics).pneumono$add(clip -> quads.at(pose, clip));
	}

	public void push(float x, float y, float scale) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
	}

	public void pop() {
		graphics.pose().popMatrix();
	}
}
