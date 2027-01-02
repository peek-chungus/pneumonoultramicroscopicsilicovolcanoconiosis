package dev.pneumono.client.camera;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;

/** Flies the camera away while the player stays where they are. {@link OwnCamera} does the work. */
public final class Freecam extends Module {
	/** Creative mode flies at about 11. */
	public final Setting.Num speed = add(new Setting.Num("speed", "Speed (blocks per second)", 12, 2, 60, 1));
	/** Also on servers, which the owner of the client decided. */
	public final Setting.Bool blocks = add(new Setting.Bool("blocks", "Fly through blocks", true));
	public final Setting.Bool hurt = add(new Setting.Bool("hurt", "Come back when you get hurt", true));

	public Freecam() {
		super("freecam", "Freecam", "Fly around with the camera while your character stays where it is. Many servers do not allow it", Category.GAMEPLAY, false);
	}
}
