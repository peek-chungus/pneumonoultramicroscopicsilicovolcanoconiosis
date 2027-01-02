package dev.pneumono.client.hud;

import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.List;

/** Where the player is, as "XYZ: 120 64 -80". */
public final class CoordinatesHud extends TextHud {
	private static final String[] DIRECTIONS = {"Facing south", "Facing west", "Facing north", "Facing east"};
	private static final List<String> SAMPLE = List.of("XYZ: 120 64 -80", "Facing north");

	public final Setting.Bool facing = add(new Setting.Bool("facing", "Show which way you face", true));

	CoordinatesHud() {
		super("coordinates", "Coordinates", "Where you are and which way you face", false, Anchor.START, Anchor.START, 4, 55, SAMPLE, mc -> List.of());
	}

	@Override
	List<String> content(Minecraft mc) {
		if (mc.player == null || mc.showOnlyReducedInfo()) return List.of();
		// Spectating someone moves the camera along with them, but not always the player's own body.
		Entity eyes = mc.getCameraEntity() == null ? mc.player : mc.getCameraEntity();
		String place = "XYZ: " + eyes.getBlockX() + " " + eyes.getBlockY() + " " + eyes.getBlockZ();
		return facing.get() ? List.of(place, DIRECTIONS[Math.floorMod(Math.round(eyes.getViewYRot(1) / 90), 4)]) : List.of(place);
	}

	@Override
	List<String> sample() {
		return facing.get() ? SAMPLE : SAMPLE.subList(0, 1);
	}

	/** Some servers forbid coordinates. */
	@Override
	public boolean possible() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null || !mc.showOnlyReducedInfo();
	}
}
