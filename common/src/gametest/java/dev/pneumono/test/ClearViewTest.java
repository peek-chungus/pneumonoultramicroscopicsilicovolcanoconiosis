package dev.pneumono.test;

import dev.pneumono.client.ClearView;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

/** Every part of "Clear view" does what it says in the real game, and nothing while it is off. */
public final class ClearViewTest implements FabricClientGameTest {
	private static final ClearView VIEW = Modules.CLEAR_VIEW;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		check(!VIEW.enabled.defaultValue, "the clear view is on for new players");
		// Another test may have switched everything on, and the next ones want that back.
		List<Boolean> before = Modules.ALL.stream().map(m -> m.enabled.get()).toList();
		context.runOnClient(mc -> Modules.ALL.forEach(m -> {
			m.enabled.set(false);
			m.settings().forEach(Setting::reset);
		}));
		context.getInput().resizeWindow(1280, 720);
		try {
			// Also in a game that had no world yet, where items don't work.
			menu(context);
			context.getInput().resizeWindow(1280, 720);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				run(world, "time set noon", "gamemode creative @a", "fill -9 199 -9 9 199 9 stone", "fill -9 200 9 9 209 9 stone", "tp @a 0.5 200 0.5 0 0");
				context.waitTicks(40);
				shield(context, world);
				totem(context, world);
				sparks(context);
				quiet(context);
				explosions(context, world);
				fire(context, world);
			}
		} finally {
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(mc -> {
				Modules.ALL.forEach(m -> m.settings().forEach(Setting::reset));
				for (int i = 0; i < before.size(); i++) Modules.ALL.get(i).enabled.set(before.get(i));
			});
		}
	}

	private static void shield(ClientGameTestContext context, TestSingleplayerContext world) {
		BufferedImage without = Pictures.take(context, "clear-view-no-shield");
		run(world, "item replace entity @a weapon.offhand with shield", "item replace entity @a weapon.mainhand with diamond_sword");
		context.waitTicks(20);
		BufferedImage[] pictures = offAndOn(context, "clear-view-shield", 0);
		// On the left, where the sword isn't.
		int normal = differentLeft(without, pictures[0]), smaller = differentLeft(without, pictures[1]);
		check(smaller > 500 && smaller < normal * 0.85, "the shield is not smaller: " + smaller + " dots, and " + normal + " without the feature");
		int longSword = differentRight(without, pictures[0]), shortSword = differentRight(without, pictures[1]);
		check(shortSword > 500 && shortSword < longSword * 0.85, "the sword is not smaller: " + shortSword + " dots, and " + longSword + " without the feature");
		context.getInput().holdKey(o -> o.keyUse);
		context.waitTicks(10);
		offAndOn(context, "clear-view-shield-up", 0);
		context.getInput().releaseKey(o -> o.keyUse);
		run(world, "clear @a");
		context.waitTicks(20);
	}

	/** Halfway through, it is the closest. */
	private static void totem(ClientGameTestContext context, TestSingleplayerContext world) {
		int[] gold = new int[2];
		for (int i = 0; i < 2; i++) {
			VIEW.enabled.set(i == 1);
			world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().forEach(p -> p.level().broadcastEntityEvent(p, (byte) 35)));
			context.waitTicks(20);
			// Some sparks are as yellow as the totem.
			context.runOnClient(mc -> mc.particleEngine.clearParticles());
			context.waitTick();
			BufferedImage picture = Pictures.take(context, "clear-view-totem-" + (i == 1));
			for (int y = 0; y < 720; y++) for (int x = 400; x < 860; x++) {
				int c = picture.getRGB(x, y), red = c >> 16 & 255, green = c >> 8 & 255, blue = c & 255;
				if (red > 90 && red >= green && red > blue + 40) gold[i]++;
			}
			context.waitTicks(100);
		}
		VIEW.enabled.set(false);
		check(gold[1] > 500 && gold[1] < gold[0] * 0.5, "the totem is not smaller: " + gold[1] + " golden dots, and " + gold[0] + " without the feature");
	}

	private static void sparks(ClientGameTestContext context) {
		double normal = sparkSize(context);
		VIEW.enabled.set(true);
		double smaller = sparkSize(context);
		VIEW.enabled.set(false);
		check(Math.abs(smaller / normal - 0.5) < 0.1, "the particles of a totem have " + smaller / normal + " of their size, not half of it");
	}

	private static double sparkSize(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			double sum = 0;
			for (int i = 0; i < 1000; i++) sum += ((SingleQuadParticle) mc.particleEngine.createParticle(ParticleTypes.TOTEM_OF_UNDYING, 0, 250, 0, 0, 0, 0)).getQuadSize(0);
			mc.particleEngine.clearParticles();
			return sum;
		});
	}

	private static void explosions(ClientGameTestContext context, TestSingleplayerContext world) {
		int[] most = new int[2];
		for (int i = 0; i < 2; i++) {
			VIEW.enabled.set(i == 1);
			run(world, "fill -3 200 5 3 201 7 dirt", "kill @e[type=item]");
			context.waitTicks(20);
			context.runOnClient(mc -> mc.particleEngine.clearParticles());
			run(world, "summon tnt 0.5 202 6 {fuse:1}");
			for (int tick = 0; tick < 12; tick++) {
				context.waitTick();
				most[i] = Math.max(most[i], particles(context));
				if (tick == 5) Pictures.take(context, "clear-view-explosion-" + (i == 1));
			}
			check(world.getServer().computeOnServer(server -> server.overworld().getBlockState(new BlockPos(0, 201, 6)).isAir()), "nothing exploded");
			context.waitTicks(60);
		}
		VIEW.enabled.set(false);
		check(most[0] > 20 && most[1] == 0, "an explosion has " + most[1] + " particles, and " + most[0] + " without the feature");
	}

	private static void fire(ClientGameTestContext context, TestSingleplayerContext world) {
		run(world, "effect give @a fire_resistance infinite 0 true", "gamemode survival @a", "tp @a 0.5 200 0.5 0 -20", "setblock 0 199 0 netherrack", "setblock 0 200 0 fire");
		context.waitFor(mc -> mc.player.isOnFire(), 200);
		int[] burning = new int[2];
		// The flames flicker.
		for (int shot = 0; shot < 5; shot++) {
			BufferedImage[] pictures = offAndOn(context, "clear-view-fire-" + shot, 4);
			for (int i = 0; i < 2; i++) for (int y = 0; y < 600; y++) for (int x = 0; x < 1280; x++) {
				int c = pictures[i].getRGB(x, y);
				if ((c >> 16 & 255) > 180 && (c & 255) < 90) burning[i]++;
			}
		}
		check(burning[1] < burning[0] * 0.7, "the fire is not lower: " + burning[1] + " dots, and " + burning[0] + " without the feature");
	}

	/** The picture next to the settings, also in a small window. */
	private static void menu(ClientGameTestContext context) {
		for (int[] size : new int[][] {{1920, 1080}, {854, 480}, {640, 480}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.setScreen(() -> new MenuScreen(null));
			context.clickScreenButton("Game");
			MenuTest.settle(context);
			if (size[0] == 1920) context.takeScreenshot("clear-view-tiles");
			MenuTest.pressTile(context, "Clear view settings");
			MenuTest.settle(context);
			context.takeScreenshot("clear-view-settings-" + size[0]);
			context.setScreen(() -> null);
		}
	}

	private static BufferedImage[] offAndOn(ClientGameTestContext context, String name, int wait) {
		BufferedImage[] pictures = new BufferedImage[2];
		for (int i = 0; i < 2; i++) {
			VIEW.enabled.set(i == 1);
			context.waitTicks(wait);
			pictures[i] = Pictures.take(context, name + "-" + (i == 1));
		}
		VIEW.enabled.set(false);
		return pictures;
	}

	private static int differentLeft(BufferedImage a, BufferedImage b) {
		int count = 0;
		for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth() * 0.4; x++) if (!Pictures.same(a.getRGB(x, y), b.getRGB(x, y))) count++;
		return count;
	}

	private static int differentRight(BufferedImage a, BufferedImage b) {
		int count = 0;
		for (int y = 0; y < a.getHeight(); y++) for (int x = (int) (a.getWidth() * 0.75); x < a.getWidth(); x++) if (!Pictures.same(a.getRGB(x, y), b.getRGB(x, y))) count++;
		return count;
	}

	/** Both are off at first, also when the tile goes on. */
	private static void quiet(ClientGameTestContext context) {
		check(!VIEW.noExplosionSounds.get() && !VIEW.noParticles.get(), "one click takes away sounds or all particles");
		for (boolean on : new boolean[] {false, true}) {
			VIEW.enabled.set(true);
			VIEW.noExplosionSounds.set(on);
			VIEW.noParticles.set(on);
			context.runOnClient(mc -> {
				for (SoundEvent sound : List.of(SoundEvents.GENERIC_EXPLODE.value(), SoundEvents.DRAGON_FIREBALL_EXPLODE, SoundEvents.TOTEM_USE)) {
					boolean played = mc.getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.BLOCKS, 1, 1, RandomSource.create(), 0, 200, 0)) == SoundEngine.PlayResult.STARTED;
					check(played == (!on || sound == SoundEvents.TOTEM_USE), sound.location() + (played ? " plays" : " does not play") + " with the switch " + (on ? "on" : "off"));
				}
				mc.getSoundManager().stop();
				mc.particleEngine.clearParticles();
				for (int i = 0; i < 50; i++) mc.particleEngine.createParticle(ParticleTypes.CRIT, 0, 205, 4, 0, 0, 0);
			});
			context.waitTick();
			int particles = particles(context);
			check(on ? particles == 0 : particles > 0, particles + " particles with the switch " + (on ? "on" : "off"));
		}
		VIEW.enabled.set(false);
		VIEW.noExplosionSounds.reset();
		VIEW.noParticles.reset();
		context.runOnClient(mc -> mc.particleEngine.clearParticles());
	}

	private static int particles(ClientGameTestContext context) {
		return context.computeOnClient(mc -> Arrays.stream(mc.particleEngine.countParticles().split("\\D+")).filter(n -> !n.isEmpty()).mapToInt(Integer::parseInt).sum());
	}

	private static void run(TestSingleplayerContext world, String... commands) {
		for (String command : List.of(commands)) world.getServer().runCommand(command);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
