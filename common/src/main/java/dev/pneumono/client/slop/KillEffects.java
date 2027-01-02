package dev.pneumono.client.slop;

import dev.pneumono.client.gui.KillBanner;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Loudness;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

/** A sound, an emblem and a burst of lava for every kill. They get bigger with each one until the fifth, the ace. Only this player sees and hears them. */
public final class KillEffects extends Module {
	/** So many kills without dying are an ace. */
	public static final int ACE = 5;

	public final Setting.Bool sound = add(new Setting.Bool("sound", "Sound", true));
	public final Setting.Num loudness = add(new Setting.Num("loudness", "Loudness (%)", 60, 10, 100, Loudness.STEP));
	public final Setting.Bool emblem = add(new Setting.Bool("emblem", "Emblem above the hotbar", true));
	public final Setting.Num size = add(new Setting.Num("size", "Emblem size (%)", 100, 50, 150, 10));
	public final Setting.Bool burst = add(new Setting.Bool("burst", "Burst of lava", true));
	public final Setting.Bool mobs = add(new Setting.Bool("mobs", "Monsters count too", false));

	/** Kills since the player died last. */
	private int streak;
	/** The same for the button that shows what it looks like. */
	private int tried;

	public KillEffects() {
		super("kill_effects", "Kill effects", "A sound, an emblem and a burst for every player you kill. Five kills without dying are an ace", Category.GAMEPLAY, false);
	}

	@Override
	public java.util.List<Setting<?>> shownSettings() {
		return settings().stream().filter(s -> (s != loudness || sound.get()) && (s != size || emblem.get())).toList();
	}

	void killed(Entity who) {
		streak++;
		if (!on()) return;
		show(streak);
		if (burst.get() && who != null) burst(who, step(streak));
	}

	void died() {
		streak = 0;
	}

	/** Shows the next step each time, so that the player can see and hear all of them. */
	public void tryIt() {
		show(++tried);
		if (tried == ACE) tried = 0;
	}

	/** From 1 to 5. After an ace it starts again. */
	public static int step(int kills) {
		return (kills - 1) % ACE + 1;
	}

	private void show(int kills) {
		if (sound.get()) Game.playSound(Identifier.fromNamespaceAndPath("pneumono", "kill" + step(kills)), Loudness.strength(loudness.get()));
		if (emblem.get()) KillBanner.show(kills);
	}

	private static void burst(Entity who, int step) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		RandomSource random = level.getRandom();
		double high = who.getBbHeight(), wide = who.getBbWidth();
		int flames = step == ACE ? 45 : 8 + 4 * step;
		for (int i = 0; i < flames; i++) {
			double angle = random.nextDouble() * 2 * Math.PI, fast = 0.04 + 0.1 * random.nextDouble();
			level.addParticle(i % 5 == 0 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME, who.getX() + Math.cos(angle) * wide / 2, who.getY() + high * random.nextDouble(), who.getZ() + Math.sin(angle) * wide / 2,
					Math.cos(angle) * fast, 0.03 + 0.1 * random.nextDouble(), Math.sin(angle) * fast);
		}
		for (int i = 0; i < (step == ACE ? 8 : 2); i++) level.addParticle(ParticleTypes.LAVA, who.getX(), who.getY() + high / 2, who.getZ(), 0, 0, 0);
	}
}
