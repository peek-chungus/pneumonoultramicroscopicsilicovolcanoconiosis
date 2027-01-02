package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;

import java.util.ArrayList;
import java.util.List;

/**
 * The game's own "Toggle" options for the sprint and sneak keys, within reach of the menu. Ours are the text on the screen and
 * {@link #always}, which does what holding the sprint key all the time does: the game still decides when the player may sprint.
 */
public final class ToggleSprint extends Module {
	/** A switch in the menu and the game's option. The one that was changed last takes the other along. */
	private static final class Link {
		private final Setting.Bool ours;
		private boolean known;

		private Link(Setting.Bool ours) {
			this.ours = ours;
		}

		/** Returns whether the game's option changed. */
		private boolean sync(OptionInstance<Boolean> game, KeyMapping key) {
			boolean next = game.get() != known ? game.get() : ours.get();
			boolean off = known && !next, changes = game.get() != next;
			known = next;
			ours.set(next);
			if (changes) game.set(next);
			// A key that was switched on would stay down until it is pressed again.
			if (off) key.setDown(false);
			return changes;
		}
	}

	public final Setting.Bool always = add(new Setting.Bool("always", "Always sprint, without pressing the key", false));
	public final Setting.Bool sneak = add(new Setting.Bool("sneak", "Toggle sneak", false));
	public final Setting.Bool status = add(new Setting.Bool("status", "Show on screen if it is on", false));
	private final Link sprintLink = new Link(enabled), sneakLink = new Link(sneak);
	/** Whether {@link #always} was on in the last tick. Null at the start, where everything stays as the player left it. */
	private Boolean wasAlways;
	/** The same for {@link #status}. */
	private Boolean wasStatus;
	private List<Setting<?>> withBackground;

	ToggleSprint() {
		super("sprint_toggle", "Toggle sprint", "Press the sprint key once to keep sprinting. This is the same switch as in Minecraft's own Controls", Category.GAMEPLAY, false);
	}

	/** The text has no tile of its own, so the switch for its background is here, while there is a text. */
	@Override
	public List<Setting<?>> shownSettings() {
		return status.get() ? withBackground() : settings();
	}

	private List<Setting<?>> withBackground() {
		if (withBackground == null) {
			withBackground = new ArrayList<>(settings());
			withBackground.add(Modules.SPRINT_STATUS.background);
		}
		return withBackground;
	}

	/** After a whole setup was taken over, where every switch is as it should be. Nothing switches anything else on then. */
	public void settle() {
		wasAlways = always.get();
		wasStatus = status.get();
	}

	void tick(Minecraft minecraft) {
		if (PneumonoClient.BASELINE) return;
		Options options = minecraft.options;
		// Both would do nothing while the feature is off, so they switch that on as well.
		if (always.get() && Boolean.FALSE.equals(wasAlways) || status.get() && !sneak.get() && Boolean.FALSE.equals(wasStatus)) enabled.set(true);
		wasAlways = always.get();
		wasStatus = status.get();
		// Both, and not only the first that changed.
		if (sprintLink.sync(options.toggleSprint(), options.keySprint) | sneakLink.sync(options.toggleCrouch(), options.keyShift)) options.save();
	}

	/** Whether the sprint key counts as held. Not in a menu, where the game lets go of every key. */
	public boolean holds() {
		return on() && always.get() && Game.screen() == null;
	}
}
