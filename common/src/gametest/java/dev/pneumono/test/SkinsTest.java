package dev.pneumono.test;

import com.mojang.blaze3d.platform.NativeImage;
import dev.pneumono.client.BackFaces;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.Skins;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

import java.awt.image.BufferedImage;

/** Checks that player heads and players look exactly the same when they are all drawn from one big picture, and that they really are. */
public final class SkinsTest implements FabricClientGameTest {
	private static final int BLOCKS = 48, SHOWN = 16, STANDS = 16, PLAYERS = 16, ALL = BLOCKS + SHOWN + STANDS + PLAYERS, NEW = 5;
	/** Turned, stretched and mirrored in one or all directions. */
	private static final String[] SHAPES = {
			"left_rotation:[0f,0f,0f,1f],scale:[1f,1f,1f]",
			"left_rotation:[0.36f,0.48f,0f,0.8f],scale:[1f,1f,1f]",
			"left_rotation:[0f,0.6f,0f,0.8f],scale:[-1f,1f,1f]",
			"left_rotation:[0.6f,0f,0.8f,0f],scale:[0.4f,1.6f,0.8f]"};
	private int together;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(m == Modules.FAST_DRAWING);
		context.runOnClient(mc -> SkinFiles.write(mc, 0, ALL + NEW));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.getInput().resizeWindow(854, 480);
			Chunks.waitFor(world);
			for (String c : new String[]{"gamemode spectator @a", "fill -14 100 9 14 112 9 white_concrete", "fill -14 99 -6 14 99 9 stone"}) command(world, c);
			build(world);
			String[] eyes = {"0.1 104.1 -7 1 6", "-9 101 1 -65 10", "3 103 7 160 20"};
			for (int i = 0; i < eyes.length; i++) {
				command(world, "tp @a " + eyes[i]);
				context.waitTicks(60);
				if (i == 0) command(world, "tick freeze"); // Players never hold their arms quite still.
				crack(world, true);
				compare(context, "view-" + i, i == 0 ? together : 1);
			}
			inHand(context, world, eyes[0]);
			if (!BackFaces.SHADERS) packWithShaders(context);
			compare(context, "after-reload", together);
			changed(context, world);
			full(context, world);
			crack(world, false);
			context.waitTicks(5);
		} finally {
			for (Module m : Modules.ALL) m.enabled.reset();
		}
	}

	private void build(TestSingleplayerContext world) {
		for (int i = 0; i < ALL; i++) {
			String profile = "profile:" + SkinFiles.profile(i), head = "{id:\"minecraft:player_head\",count:1,components:{" + profile + "}}";
			String more = i % 5 == 0 ? ",Glowing:1b" : "", hidden = i % 7 != 0 ? "" : ",Invisible:1b,active_effects:[{id:\"minecraft:invisibility\",duration:-1,show_particles:0b}]";
			SkinFiles.Kind kind = SkinFiles.kind(i);
			if (kind != SkinFiles.Kind.VISOR && (kind != SkinFiles.Kind.VEIL || i < BLOCKS + SHOWN + STANDS)) together++;
			int n = i;
			if (n < BLOCKS) {
				String block = n % 3 == 0 ? "player_wall_head[facing=" + new String[]{"north", "east", "south", "west"}[n / 3 % 4] + "]" : "player_head[rotation=" + n % 16 + "]";
				command(world, "setblock " + (n % 16 - 8) + " " + (107 + n / 16) + " 8 " + block + "{" + profile + "}");
			} else if ((n -= BLOCKS) < SHOWN) {
				command(world, "summon item_display " + (n - 7.5) + " 105.7 7 {item:" + head + ",transformation:{translation:[0f,0f,0f],right_rotation:[0f,0f,0f,1f]," + SHAPES[n % SHAPES.length] + "}" + more + "}");
			} else if ((n -= SHOWN) < STANDS) {
				command(world, "summon armor_stand " + (n - 7.5) + " 102.8 6 {Small:1b,NoGravity:1b,Rotation:[" + n * 25 + "f,0f],equipment:{head:" + head + "}" + more + hidden + "}");
			} else {
				n -= STANDS;
				command(world, "summon mannequin " + (n - 7.5) + " 100 " + (4 - n % 2 * 2) + " {" + profile + ",immovable:1b,Rotation:[" + (180 + n * 25) + "f,20f],equipment:{" + (n % 3 == 0 ? "chest:{id:\"minecraft:iron_chestplate\",count:1}" : "") + "}" + more + hidden + "}");
				if (i % 7 == 0) together--; // To a spectator, an invisible player looks like a ghost.
			}
		}
		// Things that you can see through, in front of them and behind them.
		command(world, "fill -8 107 5 -6 109 5 blue_stained_glass");
		for (String place : new String[]{"4 108.5 5.5", "6.5 102.5 5", "1.5 101 5"}) command(world, "summon item_display " + place + " {item:{id:\"minecraft:red_stained_glass\",count:1}}");
		command(world, "summon slime -2 100 1 {NoAI:1b,Size:1}");
		command(world, "summon text_display 1.5 107 6 {text:\"in front\",background:1610612991}");
		command(world, "summon text_display -5 105.4 8 {text:\"behind\",background:1610678016,Rotation:[180f,0f]}");
	}

	/** Somebody is breaking two of the heads. The game takes such cracks along into the next world, so the test takes them away at its end. */
	private static void crack(TestSingleplayerContext world, boolean there) {
		world.getServer().runOnServer(server -> {
			for (int i = 0; i < 2; i++) server.overworld().destroyBlockProgress(1000 + i, new BlockPos(i, 107 + i, 8), there ? 5 + i : -1);
		});
	}

	/** Heads in the hand, in the hotbar and in a chest. */
	private void inHand(ClientGameTestContext context, TestSingleplayerContext world, String eye) {
		command(world, "gamemode creative @a");
		for (int i = 0; i < 9; i++) command(world, "item replace entity @a hotbar." + i + " with player_head[profile=" + SkinFiles.profile(i) + "]");
		command(world, "setblock 0 99 -7 stone");
		command(world, "tp @a 0.1 100 -7 1 6");
		context.waitTicks(40);
		compare(context, "hand", 1);
		command(world, "clear @a");
		command(world, "gamemode spectator @a");
		command(world, "tp @a " + eye);
		context.waitTicks(30);
	}

	/** Such a pack can look at the size of a picture to find out whether it is a player. */
	private void packWithShaders(ClientGameTestContext context) {
		String shader = "shaders/core/entity.fsh";
		Packs.write("pneumono-skins", shader, Packs.read(context, shader) + "\n// Not the game's own.\n");
		Packs.use(context, "pneumono-skins");
		if (together(context) > 0) throw new AssertionError("players are drawn from one picture although a pack has its own shaders");
		Packs.use(context, null);
	}

	/** Another mod can change a picture after the game has read it. Then the one on the disk is not what the game shows. */
	private void changed(ClientGameTestContext context, TestSingleplayerContext world) {
		int other = ALL + 8;
		context.runOnClient(mc -> {
			SkinFiles.write(mc, other, other + 1);
			Modules.FAST_DRAWING.enabled.set(false);
		});
		head(world, "0 104 8", other);
		context.waitTicks(40);
		context.runOnClient(mc -> SkinFiles.mixUp(mc, other));
		compare(context, "changed", together);
		context.waitTicks(20);
		exactly(context, "changed-later", together);
		if (BackFaces.SHADERS) return;
		// Or it gives the game a new one under the same name, twice, and then the old one again.
		for (int picture : new int[] {8, 8, 0}) {
			context.runOnClient(mc -> {
				try (NativeImage image = SkinFiles.image(picture)) {
					Skins.look(SkinFiles.name(0), image);
				}
			});
			int count = together(context);
			if (count != together - (picture == 0 ? 0 : 1)) throw new AssertionError(count + " are drawn from the big picture, although the copy of one is " + (picture == 0 ? "right again" : "wrong"));
		}
	}

	/** If there is no room left, those that nobody has seen for a while have to go. Until then the game draws the new ones itself. */
	private void full(ClientGameTestContext context, TestSingleplayerContext world) {
		int most = Skins.most, rest = Skins.rest;
		try {
			context.runOnClient(mc -> {
				Skins.most = Skins.placed();
				Skins.rest = 1_000_000;
			});
			head(world, "0 104 8", ALL);
			context.waitTicks(40);
			exactly(context, "full", together);
			// The first heads leave, and new ones get all of their places but one.
			for (int i = 0; i < NEW; i++) command(world, "setblock " + (i - 8) + " 107 8 air");
			context.runOnClient(mc -> Skins.rest = 20);
			context.waitTicks(40);
			for (int i = 1; i < NEW; i++) head(world, (i * 2 - 7) + " 104 8", ALL + i);
			context.waitTicks(40);
			exactly(context, "new-ones", together - 1);
			// One of the first comes back and gets the last place. For the next one there is none.
			head(world, "-8 107 8", 0);
			context.waitTicks(40);
			exactly(context, "back-again", together);
			head(world, "-7 107 8", 1);
			context.waitTicks(40);
			exactly(context, "without-a-place", together);
		} finally {
			Skins.most = most;
			Skins.rest = rest;
		}
	}

	private static void head(TestSingleplayerContext world, String place, int i) {
		command(world, "setblock " + place + " player_head[rotation=" + i % 16 + "]{profile:" + SkinFiles.profile(i) + "}");
	}

	private static void exactly(ClientGameTestContext context, String name, int count) {
		compare(context, name, count);
		int together = together(context);
		if (together != count && !BackFaces.SHADERS) throw new AssertionError(together + " players and heads are drawn from the big picture, not " + count);
	}

	private static void compare(ClientGameTestContext context, String name, int atLeast) {
		BufferedImage off = shot(context, false, "skins-" + name + "-off");
		int count = together(context);
		if (count > 0) throw new AssertionError(count + " players and heads are drawn from the big picture although the feature is off");
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(true));
		// They come from the disk, which can take a while.
		for (int i = 0; i < 40 && (count = together(context)) < atLeast && !BackFaces.SHADERS; i++) context.waitTicks(5);
		BufferedImage on = shot(context, true, "skins-" + name + "-on");
		PneumonoClient.LOGGER.info("Skins, {}: {} drawn from the big picture in every frame, expected {}, {} pixels are different", name, count, atLeast, Pictures.differences(on, off));
		if (!match(on, off)) throw new AssertionError(name + " looks different with the feature");
		if (count < atLeast && !BackFaces.SHADERS) throw new AssertionError("only " + count + " players and heads are drawn from the big picture, not " + atLeast);
	}

	/**
	 * Where two pixels of a skin meet exactly in the middle of a pixel on the screen, the graphics card takes one of them by chance, and in
	 * a bigger picture sometimes the other one. That happens to single pixels or to a thin line of them, and the edge of a glow smears it.
	 */
	private static boolean match(BufferedImage a, BufferedImage b) {
		if (Pictures.differences(a, b) > 40) return false;
		for (int y = 2; y < a.getHeight(); y++) {
			for (int x = 2; x < a.getWidth(); x++) {
				int count = 0;
				for (int i = 0; i < 9; i++) if (!Pictures.same(a.getRGB(x - i % 3, y - i / 3), b.getRGB(x - i % 3, y - i / 3))) count++;
				if (count > 5) return false;
			}
		}
		return true;
	}

	/** How many players and heads are drawn from the big picture in a frame. */
	private static int together(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Work.reset();
			Skins.together = 0;
		});
		context.waitFor(mc -> Work.frames >= 5);
		return context.computeOnClient(mc -> Skins.together / Work.frames);
	}

	private static BufferedImage shot(ClientGameTestContext context, boolean on, String name) {
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(on));
		context.waitTicks(3);
		return Pictures.take(context, name);
	}

	private static void command(TestSingleplayerContext world, String command) {
		world.getServer().runCommand(command);
	}
}
