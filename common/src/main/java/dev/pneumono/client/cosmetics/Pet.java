package dev.pneumono.client.cosmetics;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import org.joml.Matrix4f;

/** A small animal that sits on the player's shoulder, on this screen only. Nothing about it is sent anywhere. */
public final class Pet extends Module {
	public enum Shoulder { LEFT, RIGHT }

	public final Setting.Choice<Shoulder> shoulder = add(new Setting.Choice<>("shoulder", "Shoulder", Shoulder.LEFT));
	public final Setting.Num size = add(new Setting.Num("size", "Size (%)", 100, 50, 150, 5));
	/** Made when it is first there. */
	private Shape shape;

	public Pet() {
		super("pet", "Pet", "A red panda sits on your shoulder. Only you can see it, other players don't", Category.VISUAL, false);
	}

	Shape shape() {
		if (shape == null) shape = Shape.boxes("pet/red_panda.json", "pet/red_panda");
		return shape;
	}

	/** Where it is on the body. It breathes a little. */
	Matrix4f place(float age) {
		float scale = 0.78F * size.get().floatValue() / 100, breath = 1 + 0.02F * (float) Math.sin(age * 0.12F);
		// Models of blocks have up where bodies have down.
		return new Matrix4f().translate((shoulder.get() == Shoulder.LEFT ? 7 : -7) / 16F, 0, 0).scale(-scale, -scale * breath, scale).translate(-8F / 16, 0, -6.5F / 16);
	}
}
