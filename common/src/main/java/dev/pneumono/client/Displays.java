package dev.pneumono.client;

import com.mojang.math.Transformation;
import dev.pneumono.client.mixin.FrustumAccessor;
import dev.pneumono.client.platform.DisplayParts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.client.renderer.entity.state.DisplayEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Servers build signs, statues and floating texts out of "displays". They rarely say how large those are, and then the game draws every one
 * of them, also those behind your back. This works out how far each one reaches, and leaves out what doesn't reach into the view. Render
 * thread only.
 */
public final class Displays {
	/** A display, which remembers how far it reaches. */
	public interface Measured {
		Reach pneumono$reach();

		void pneumono$reach(Reach reach);
	}

	/** Something that sometimes draws in another place than it says. */
	public interface Elsewhere {
		boolean pneumono$elsewhere();
	}

	/** Where everything is that a display draws. */
	public static final class Reach {
		/** What it was worked out for. The game makes new ones with every change. */
		private final Display.RenderState look;
		private final Object content, models;
		private final int fonts, until;
		/** Nothing is farther from its place than this many blocks. Infinite if nobody knows. */
		private final float far;
		/** The middle of it all, seen from its place, and how far it reaches from there. Infinite if it moves or turns by itself. */
		private final float x, y, z, near;
		/** Which way it was turned for that. */
		private final float yaw, pitch;

		/** @param size everything that it draws, before it is moved, turned and stretched. Null if nobody knows. */
		private Reach(Display display, AABB size) {
			look = display.renderState();
			content = content(display);
			models = DisplayParts.models();
			fonts = Texts.fonts;
			until = TickCache.tick + AGAIN + (display.getId() & 7);
			yaw = display.getYRot();
			pitch = display.getXRot();
			Vector3f middle = size == null ? new Vector3f() : size.getCenter().toVector3f();
			float far = Float.POSITIVE_INFINITY, near = far;
			// A shadow is drawn on the ground, which can be far below.
			if (size != null && look != null && look.shadowRadius().get(0) <= 0 && look.shadowRadius().get(1) <= 0) {
				Transformation from = look.transformation().get(0), to = look.transformation().get(1);
				float stretch = SPARE * Math.max(DisplayParts.stretch(from), DisplayParts.stretch(to));
				float half = (float) Math.sqrt(Mth.square(size.getXsize()) + Mth.square(size.getYsize()) + Mth.square(size.getZsize())) / 2;
				far = Math.max(DisplayParts.away(from), DisplayParts.away(to)) + stretch * (middle.length() + half);
				if (look.billboardConstraints() == Display.BillboardConstraints.FIXED && from.equals(to)) {
					near = stretch * half;
					// As the game turns it.
					from.getMatrix().transformPosition(middle).rotate(new Quaternionf().rotationYXZ(-yaw * Mth.DEG_TO_RAD, pitch * Mth.DEG_TO_RAD, 0));
				}
			}
			// Broken numbers are not smaller than anything.
			this.far = far < MOST ? far : Float.POSITIVE_INFINITY;
			this.near = near < MOST ? near : Float.POSITIVE_INFINITY;
			x = middle.x;
			y = middle.y;
			z = middle.z;
		}

		private boolean fits(Display display) {
			return look == display.renderState() && content == content(display) && until - TickCache.tick > 0 && fonts == Texts.fonts && models == DisplayParts.models();
		}

		private static Object content(Display display) {
			if (display instanceof Display.ItemDisplay item) return item.itemRenderState();
			if (display instanceof Display.TextDisplay text) return text.textRenderState();
			return display instanceof Display.BlockDisplay block ? block.blockRenderState() : null;
		}
	}

	/** Another mod could draw more than the game does, or see more, like for a picture of everything around. */
	private static final boolean CHANGED = OtherMods.change(Frustum.class) || OtherMods.change(DisplayRenderer.class) || OtherMods.change(DisplayRenderer.ItemDisplayRenderer.class)
			|| OtherMods.change(DisplayRenderer.TextDisplayRenderer.class) || OtherMods.change(DisplayRenderer.BlockDisplayRenderer.class);
	/** Items can change their model by themselves, like a clock. So everything is measured again after this many ticks, and not all at once. */
	private static final int AGAIN = 10;
	/** A little more than needed, for rounding. */
	private static final float SPARE = 1.05f;
	private static final float MOST = 10_000;
	/** Walking moves the picture a little without telling where the view ends: some blocks, and more for what is farther away. */
	private static final float STEPS = 0.25f, STEPS_FAR = 0.02f;
	/** The size of a display that draws nothing. */
	public static final AABB NOTHING = new AABB(0, 0, 0, 0, 0, 0);

	private static Frustum view;
	private static int tick, leftOut;
	private static boolean bent;

	private Displays() {}

	public static boolean on() {
		return !PneumonoClient.BASELINE && !BackFaces.SHADERS && !CHANGED && Modules.FAST_DRAWING.on();
	}

	/** How many were left out so far. For the tests. */
	public static int leftOut() {
		return leftOut;
	}

	/** How much larger a display makes things at most. Infinite if its turns stretch them too, because servers can send any numbers. */
	public static float stretch(Quaternionfc left, Vector3fc scale, Quaternionfc right) {
		if (Math.abs(left.lengthSquared() - 1) > 0.01f || Math.abs(right.lengthSquared() - 1) > 0.01f) return Float.POSITIVE_INFINITY;
		return Math.max(Math.abs(scale.x()), Math.max(Math.abs(scale.y()), Math.abs(scale.z())));
	}

	/** Whether what draws a chest, a shield and so on says where all of it is. What other mods add may move, and the game has a mistake there. */
	public static boolean exact(SpecialModelRenderer<?> special) {
		return special.getClass().getName().startsWith("net.minecraft.") && !OtherMods.change(special.getClass()) && !(special instanceof Elsewhere banner && banner.pneumono$elsewhere());
	}

	/** Whether nothing of a display can be seen. */
	public static boolean outOfView(Display display, Frustum view) {
		if (display.tickCount == 0 || view.getClass() != Frustum.class || !on()) return false;
		Reach reach = ((Measured) display).pneumono$reach();
		if (reach == null || reach.far == Float.POSITIVE_INFINITY || !reach.fits(display)) return false;
		if (view != Displays.view || tick != TickCache.tick) look(view);
		if (bent) return false;

		// It is drawn somewhere between its last place and this one.
		double dx = display.getX() - display.xOld, dy = display.getY() - display.yOld, dz = display.getZ() - display.zOld;
		float x = (float) (display.getX() - dx / 2 - view.getCamX()), y = (float) (display.getY() - dy / 2 - view.getCamY()), z = (float) (display.getZ() - dz / 2 - view.getCamZ());
		float more = (float) (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)) / 2 + STEPS;
		boolean still = reach.near < reach.far && display.getYRot() == reach.yaw && display.yRotO == reach.yaw && display.getXRot() == reach.pitch && display.xRotO == reach.pitch;
		if (still) {
			x += reach.x;
			y += reach.y;
			z += reach.z;
		}
		more += (still ? reach.near : reach.far) + (Math.abs(x) + Math.abs(y) + Math.abs(z)) * STEPS_FAR;
		if (((FrustumAccessor) view).pneumono$sides().testSphere(x, y, z, more)) return false;

		// These draw more: a name, an outline, flames. And a minecart carries things to a place of its own.
		Minecraft minecraft = Minecraft.getInstance();
		if (display.shouldShowName() || minecraft.shouldEntityAppearGlowing(display) || display.displayFireAnimation() || display.getVehicle() instanceof AbstractMinecart) return false;
		// Its next move starts from where the game drew it last.
		display.calculateInterpolationProgress(minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(!display.level().tickRateManager().isEntityFrozen(display)));
		leftOut++;
		return true;
	}

	/** The game tilts or bends the picture at times, and what it takes for the view doesn't know of that. Every frame has a new view. */
	private static void look(Frustum view) {
		Displays.view = view;
		tick = TickCache.tick;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		bent = player == null || player.portalEffectIntensity > 0 || player.oPortalEffectIntensity > 0 || player.hasEffect(MobEffects.NAUSEA)
				|| minecraft.getCameraEntity() instanceof LivingEntity eyes && (eyes.hurtTime > 0 || eyes.isDeadOrDying());
	}

	/** Works out how far a display reaches, if that isn't known yet. The game has just found out what to draw. */
	public static void measure(EntityRenderer<?, ?> renderer, Display display, EntityRenderState drawn) {
		if (!on()) return;
		Measured measured = (Measured) display;
		Reach reach = measured.pneumono$reach();
		if (reach == null || !reach.fits(display)) measured.pneumono$reach(new Reach(display, size(renderer, drawn)));
	}

	private static AABB size(EntityRenderer<?, ?> renderer, EntityRenderState drawn) {
		if (drawn instanceof DisplayEntityRenderState display && !display.hasSubState()) return NOTHING;
		if (renderer.getClass() == DisplayRenderer.ItemDisplayRenderer.class && drawn instanceof ItemDisplayEntityRenderState item) return size(item.item);
		if (renderer.getClass() == DisplayRenderer.TextDisplayRenderer.class && drawn instanceof TextDisplayEntityRenderState text) return size(text);
		return renderer.getClass() == DisplayRenderer.BlockDisplayRenderer.class && drawn instanceof BlockDisplayEntityRenderState block ? DisplayParts.size(block) : null;
	}

	private static AABB size(ItemStackRenderState item) {
		AABB.Builder box = new AABB.Builder();
		ItemSize.parts = 0;
		ItemSize.unknown = 0;
		item.visitExtents(box::include);
		if (ItemSize.parts == 0 || ItemSize.unknown > 0) return null;
		AABB size = box.build();
		// The game turns items around before it draws them here.
		return new AABB(-size.maxX, size.minY, -size.maxZ, -size.minX, size.maxY, -size.minZ);
	}

	private static AABB size(TextDisplayEntityRenderState drawn) {
		Display.TextDisplay.CachedInfo text = drawn.cachedInfo;
		Font font = Minecraft.getInstance().font;
		int width = text.width(), height = text.lines().size() * 10 - 1, y = 0;
		// The background.
		int left = -1, top = -1, right = width, bottom = height;
		for (Display.TextDisplay.CachedLine line : text.lines()) {
			// These letters are others in every frame.
			if (!line.contents().accept((at, style, letter) -> !style.isObfuscated())) return null;
			ScreenRectangle letters = font.prepareText(line.contents(), 0, y, -1, true, false, 0).bounds();
			if (letters != null) {
				left = Math.min(left, letters.left());
				top = Math.min(top, letters.top());
				// Shorter lines can start farther to the right.
				right = Math.max(right, letters.right() + width - line.width());
				bottom = Math.max(bottom, letters.bottom());
			}
			y += 10;
		}
		// As the game does it.
		Matrix4f place = new Matrix4f().rotate(Mth.PI, 0, 1, 0).scale(-0.025f).translate(1 - width / 2f, -height, 0);
		Vector3f a = place.transformPosition(new Vector3f(left, top, 0)), b = place.transformPosition(new Vector3f(right, bottom, 0));
		return new AABB(a.x, a.y, a.z, b.x, b.y, b.z);
	}
}
