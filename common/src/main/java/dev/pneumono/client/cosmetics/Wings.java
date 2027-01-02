package dev.pneumono.client.cosmetics;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import org.joml.Matrix4f;

import java.util.Locale;
import java.util.function.BiConsumer;

/** Wings on the player's back, on this screen only. Nothing about them is sent anywhere. */
public final class Wings extends Module {
	public enum Design {
		MAGMA(0.5F), ANGEL(0.4F), CRYSTAL(0), BUTTERFLY(0);

		/** How far the outer half bends, in parts of a full turn of the wing. */
		private final float bends;
		/** Made when they are first worn. */
		private Shape[] inner;
		private Shape[] outer;

		Design(float bends) {
			this.bends = bends;
		}

		private void make() {
			if (inner != null) return;
			String picture = "wings/" + name().toLowerCase(Locale.ROOT);
			outer = both(Shape.plate(picture, JOINT, 64, ROOT, DOT, THICK));
			inner = both(Shape.plate(picture, 0, JOINT, ROOT, DOT, THICK));
		}

		private static Shape[] both(Shape wing) {
			return new Shape[] {wing.mirrored(), wing};
		}
	}

	/** In dots of the picture: where the wing grows out of the back, and where it bends. See tools/wing_pictures.py. */
	private static final int ROOT = 26, JOINT = 21;
	private static final float DOT = 0.5F / 16, THICK = 0.5F / 16;

	public final Setting.Choice<Design> design = add(new Setting.Choice<>("design", "Design", Design.MAGMA));
	public final Setting.Num size = add(new Setting.Num("size", "Size (%)", 100, 50, 150, 5));
	public final Setting.Bool flap = add(new Setting.Bool("flap", "Move them", true));

	public Wings() {
		super("wings", "Wings", "Puts wings on your back. Only you can see them, other players don't", Category.VISUAL, false);
	}

	/**
	 * Gives both halves of both wings with their places on the body.
	 * @param age in ticks
	 * @param speed how fast the player walks, from 0 to 1
	 */
	void place(float age, float speed, BiConsumer<Shape, Matrix4f> to) {
		Design d = design.get();
		d.make();
		float beat = flap.get() ? age * 0.11F : 0, wide = flap.get() ? 10 + 8 * Math.min(1, speed) : 0, scale = size.get().floatValue() / 100;
		float open = 20 + wide * (float) Math.sin(beat), bend = d.bends * (18 + wide * 1.3F * (float) Math.sin(beat - 0.9F));
		for (int i = 0; i < 2; i++) {
			int side = i * 2 - 1;
			Matrix4f at = new Matrix4f().translate(side * 1F / 16, 4F / 16, 2.6F / 16).scale(scale).rotateY((float) Math.toRadians(-open * side));
			to.accept(d.inner[i], at);
			to.accept(d.outer[i], new Matrix4f(at).translate(side * JOINT * DOT, 0, 0).rotateY((float) Math.toRadians(-bend * side)));
		}
	}
}
