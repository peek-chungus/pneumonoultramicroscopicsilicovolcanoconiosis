package dev.pneumono.client.camera;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;

/** Looks around the player from behind while they keep facing the same way. {@link OwnCamera} does the work. */
public final class Freelook extends Module {
	public final Setting.Bool toggle = add(new Setting.Bool("toggle", "Press once instead of holding the key", false));

	public Freelook() {
		super("freelook", "Freelook", "Look around while your character keeps facing the same way. Some servers do not allow it", Category.GAMEPLAY, false);
	}
}
