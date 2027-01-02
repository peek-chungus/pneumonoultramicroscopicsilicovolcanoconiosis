package dev.pneumono.client.hud;

import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudPosition.Anchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/** Says whether the game's "Toggle" options keep a key down, also while the player stands still. It belongs to that feature, which also has the switch for it. */
public final class SprintHud extends TextHud {
	private static final List<String> OFF = List.of("Walking"), ON = List.of("Sprinting"), HUNGRY = List.of("Too hungry"), SNEAK = List.of("Sneaking");
	private static final int GREEN = 0xFF55FF55, GOLD = 0xFFFFAA00;

	public SprintHud() {
		super("sprint_status", "Sprint status", "Shows whether the sprint toggle is on", true, Anchor.START, Anchor.END, 4, -4, OFF, "Too hungry", null);
	}

	@Override
	List<String> content(Minecraft mc) {
		if (!Modules.SPRINT_TOGGLE.status.get() || mc.player == null) return List.of();
		// The game lets go of every key in a menu or the chat, and takes them back after it.
		if (Game.screen() != null && !lines().isEmpty()) return lines();
		boolean sprints = Modules.SPRINT_TOGGLE.holds() || mc.options.toggleSprint().get() && mc.options.keySprint.isDown();
		boolean sneaks = mc.options.toggleCrouch().get() && mc.options.keyShift.isDown();
		if (sneaks) return SNEAK;
		if (sprints) return tooHungry(mc.player) ? HUNGRY : ON;
		return Modules.SPRINT_TOGGLE.on() ? OFF : List.of();
	}

	/** The game does not let a player sprint with three drumsticks or less. */
	private static boolean tooHungry(LocalPlayer player) {
		return !player.getFoodData().hasEnoughFood() && !player.getAbilities().mayfly && !player.isPassenger();
	}

	/** The editor has nothing to move while the text is off. */
	@Override
	public void prepare(boolean editing) {
		super.prepare(editing && Modules.SPRINT_TOGGLE.status.get());
	}

	@Override
	int color() {
		return lines() == ON || lines() == SNEAK ? GREEN : lines() == HUNGRY ? GOLD : TEXT;
	}

	@Override
	public boolean hasTile() {
		return false;
	}
}
