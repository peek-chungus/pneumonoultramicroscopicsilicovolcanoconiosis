package dev.pneumono.client;

import dev.pneumono.client.mixin.KeyMappingAccess;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.ClickTimer;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks for the player at a farm. It adds a click to the game's own attack or use key, at most one per tick, and the game does the
 * rest, so all that a server gets is what a click of the player sends. It never aims. The owner of the client asked for the random
 * range around the pause. It stays that simple: nothing here copies how people click or reacts to an anticheat.
 */
public final class AutoClicker extends Module {
	public enum Click { LEFT, RIGHT }

	/** A tool with fewer uses left than this counts as nearly broken. */
	private static final int LAST_USES = 10;
	private static final long MINUTE = 60_000_000_000L;

	public final Setting.Choice<Click> click = add(new Setting.Choice<>("click", "Mouse button", Click.LEFT));
	/** A little more than a sword needs to get back to full strength. */
	public final Setting.Num pause = add(new Setting.Num("pause", "Seconds between clicks", 0.65, 0.05, 10, 0.05));
	public final Setting.Num spread = add(new Setting.Num("spread", "Random, up to +/- seconds", 0, 0, 5, 0.05));
	public final Setting.Bool fullStrength = add(new Setting.Bool("full_strength", "Wait until a hit has full strength", false));
	public final Setting.Bool hold = add(new Setting.Bool("hold", "Only while I hold the key", false));
	public final Setting.Bool tabbedOut = add(new Setting.Bool("tabbed_out", "Keep going while tabbed out", true));
	public final Setting.Num minutes = add(new Setting.Num("minutes", "Stop after minutes (0 is never)", 0, 0, 240, 5));
	public final Setting.Bool saveTool = add(new Setting.Bool("save_tool", "Stop before my tool breaks", true));
	public final Setting.Bool stopHurt = add(new Setting.Bool("stop_hurt", "Stop when I get hurt", false));

	private final ClickTimer timer = new ClickTimer();
	private boolean running;
	/** Whether the key was down in the last tick. After it stopped by itself, a key that is still held must not start it again. */
	private boolean held;
	private long started;
	private int hurtTime;
	/** Where it was started. A server that closes often moves its players to another world, where nobody wants to click. */
	private Level level;
	private final ServerWarning warning = new ServerWarning("Many servers do not allow auto clickers. Check the rules of this one first");

	AutoClicker() {
		super("auto_clicker", "Auto clicker", "Clicks by itself at a farm", Category.GAMEPLAY, false);
	}

	@Override
	public List<Setting<?>> shownSettings() {
		return click.get() == Click.LEFT ? settings() : settings().stream().filter(s -> s != fullStrength).toList();
	}

	public boolean running() {
		return running && on();
	}

	/** Whether the game should not open its pause menu just because the player is in another window. */
	public boolean ignoresLostFocus() {
		return running() && tabbedOut.get();
	}

	/** At the end of every tick: starts and stops. */
	void tick(Minecraft mc) {
		boolean pressed = false;
		while (PneumonoClient.AUTO_CLICK_KEY.consumeClick()) pressed = true;
		boolean before = held;
		held = PneumonoClient.AUTO_CLICK_KEY.isDown();
		LocalPlayer player = mc.player;
		if (player == null || !on()) {
			end();
			return;
		}
		if (hold.get() ? held && !before && !running : pressed && !running) {
			KeyMapping other = OwnKeys.takenBy(PneumonoClient.AUTO_CLICK_KEY);
			if (other == null) start(mc, player);
			else Game.showStatus(OwnKeys.taken(PneumonoClient.AUTO_CLICK_KEY, other) + ". Pick another key for the auto clicker");
		} else if (hold.get() ? !held && running : pressed) {
			end();
			Game.showStatus("Auto clicker off");
		}
		if (!running) return;
		String why = whyStop(player);
		hurtTime = player.hurtTime;
		if (why == null) return;
		end();
		// In chat, because the player may only look much later.
		Game.showMessage("Auto clicker stopped: " + why);
	}

	private void start(Minecraft mc, LocalPlayer player) {
		running = true;
		started = System.nanoTime();
		hurtTime = player.hurtTime;
		level = player.level();
		timer.restart();
		String key = PneumonoClient.AUTO_CLICK_KEY.getTranslatedKeyMessage().getString();
		Game.showStatus(hold.get() ? "Auto clicker on" : "Auto clicker on. " + key + " stops it");
		warning.show(mc);
	}

	private void end() {
		running = false;
		level = null;
	}

	private String whyStop(LocalPlayer player) {
		if (player.isDeadOrDying()) return "you died";
		if (player.level() != level) return "you are in another world";
		if (stopHurt.get() && player.hurtTime > hurtTime) return "you got hurt";
		if (saveTool.get() && (nearlyBroken(player.getMainHandItem()) || click.get() == Click.RIGHT && nearlyBroken(player.getOffhandItem()))) return "your tool is nearly broken";
		if (minutes.asInt() > 0 && System.nanoTime() - started >= minutes.asInt() * MINUTE) return minutes.asInt() + " minutes are over";
		return null;
	}

	private static boolean nearlyBroken(ItemStack stack) {
		return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() < LAST_USES;
	}

	/** Right before the game looks at its keys. It only does that while no menu is open. */
	public void beforeKeys(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (!running() || player == null) return;
		boolean left = click.get() == Click.LEFT;
		KeyMapping key = left ? mc.options.keyAttack : mc.options.keyUse;
		// Nobody can click a button that is already down. The game drops clicks while the player eats or blocks.
		boolean allowed = !key.isDown() && !player.isUsingItem() && !player.isSpectator()
				&& !(left && (atPlayer(mc) || fullStrength.get() && player.getAttackStrengthScale(0) < 1));
		if (!timer.tick(allowed, pause.get(), spread.get(), ThreadLocalRandom.current())) return;
		KeyMappingAccess clicks = (KeyMappingAccess) key;
		clicks.pneumono$setClickCount(clicks.pneumono$clickCount() + 1);
		(left ? Clicks.LEFT : Clicks.RIGHT).click(System.nanoTime());
	}

	/** This is for farms and not for fights, so a player who walks in front of it does not get hit. */
	private static boolean atPlayer(Minecraft mc) {
		return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Player;
	}
}
