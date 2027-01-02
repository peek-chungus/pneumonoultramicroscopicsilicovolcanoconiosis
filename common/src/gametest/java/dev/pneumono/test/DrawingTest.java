package dev.pneumono.test;

import dev.pneumono.client.BackFaces;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.awt.image.BufferedImage;

/** Checks that "Faster drawing" leaves out faces and makes fewer throwaway things, and that items, item frames, blocks on their own, pots and see-through things still look exactly the same. */
public final class DrawingTest implements FabricClientGameTest {
	private static final String[] ITEMS = {"diamond_sword", "chest", "slime_block", "red_stained_glass", "oak_stairs", "lantern", "shield", "trident",
			"player_head", "honey_block", "spyglass", "anvil", "glass_pane", "ice", "torch", "carved_pumpkin"};
	/** Servers build things out of blocks like these. The picture of the lantern moves, so Sodium has to draw that one. */
	private static final String[] BLOCKS = {"grass_block", "oak_stairs facing:'east',half:'top'", "red_stained_glass", "oak_fence east:'true',south:'true'", "poppy", "spruce_log axis:'x'",
			"lantern", "glass_pane north:'true'", "jungle_leaves", "ice", "redstone_wire east:'up',west:'side',power:'9'", "brewing_stand"};
	private static final int EMPTY_STANDS = 6;
	/** Turned, stretched and mirrored in one or all directions. */
	private static final String[] SHAPES = {
			"left_rotation:[0f,0f,0f,1f],scale:[1f,1f,1f]",
			"left_rotation:[0.36f,0.48f,0f,0.8f],scale:[1f,1f,1f]",
			"left_rotation:[0f,0.6f,0f,0.8f],scale:[-1f,1f,1f]",
			"left_rotation:[0.6f,0f,0.8f,0f],scale:[0.4f,1.6f,0.8f]",
			"left_rotation:[0f,0f,0.6f,0.8f],scale:[-1f,-1f,-1f]"};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.getInput().resizeWindow(854, 480);
			Chunks.waitFor(world);
			String[] setup = {"gamemode spectator @a", "fill -12 100 8 12 112 8 white_concrete", "fill -12 99 -4 12 99 8 stone"};
			for (String c : setup) command(world, c);
			context.runOnClient(mc -> mc.options.glintSpeed().set(0.0)); // A moving glint is never the same twice.
			for (int i = 0; i < ITEMS.length; i++) {
				for (int s = 0; s < SHAPES.length; s++) {
					String glint = (i + s) % 4 == 0 ? ",components:{\"minecraft:enchantment_glint_override\":true}" : "";
					command(world, "summon item_display " + (i - 7.5) + " " + (101 + s * 1.3) + " 4 {item:{id:\"minecraft:" + ITEMS[i] + "\",count:1" + glint
							+ "},transformation:{translation:[0f,0f,0f],right_rotation:[0f,0f,0f,1f]," + SHAPES[s] + "}}");
				}
			}
			for (int i = 0; i < BLOCKS.length; i++) {
				String[] block = BLOCKS[i].split(" ");
				String more = block.length > 1 ? block[1] : "";
				// Both versions have their own names for the same two things.
				command(world, "summon block_display " + (i * 1.5 - 8.5) + " " + (107.7 + i % 3 * 0.2) + " 5 {block_state:{Name:'minecraft:" + block[0] + "',id:'minecraft:" + block[0] + "',Properties:{" + more + "},properties:{" + more
						+ "}},transformation:{translation:[0f,0f,0f],right_rotation:[0f,0f,0f,1f]," + SHAPES[i % SHAPES.length] + "}}");
			}
			for (int x = -9; x <= 9; x += 3) command(world, "summon " + (x % 2 == 0 ? "" : "glow_") + "item_frame " + x + " 109 7 {Facing:2b" + (x % 6 == 0 ? "" : ",Item:{id:\"minecraft:diamond\",count:1}") + "}");
			command(world, "summon tnt_minecart -9 100 0");
			command(world, "summon mooshroom 10 100 0 {NoAI:1b,Rotation:[30f,0f]}");
			for (int x = -6; x <= 6; x += 3) command(world, "setblock " + x + " 100 2 decorated_pot[facing=" + (x % 2 == 0 ? "north" : "east") + "]");
			// Nobody holds anything here, so nothing should be made ready for it.
			for (int i = 0; i < EMPTY_STANDS; i++) command(world, "summon armor_stand " + (i * 4 - 10) + " 100 1 {ShowArms:1b,NoGravity:1b,Rotation:[" + i * 30 + "f,0f]}");
			command(world, "summon armor_stand 0 100 0 {ShowArms:1b,NoGravity:1b,equipment:{mainhand:{id:\"minecraft:diamond_axe\",count:1},offhand:{id:\"minecraft:chest\",count:1},head:{id:\"minecraft:lime_stained_glass\",count:1}}}");
			// From the front, close by from below, from the side and from behind. Never quite straight, or an edge can lie exactly on a row of pixels.
			String[] eyes = {"0.1 102.1 -7 1 1", "-3 100 2.5 -20 -35", "-9 104 1 -65 10", "3 102 7 160 0"};
			for (int i = 0; i < eyes.length; i++) {
				command(world, "tp @a " + eyes[i]);
				context.waitTicks(30);
				compare(context, "view-" + i);
				if (i == 0) countThrowaways(context);
			}
			// VulkanMod has no setting for this other way of drawing see-through things.
			if (!FabricLoader.getInstance().isModLoaded("vulkanmod")) {
				context.runOnClient(mc -> mc.options.improvedTransparency().set(true));
				context.waitTicks(40);
				compare(context, "improved-transparency");
				context.runOnClient(mc -> mc.options.improvedTransparency().set(false));
				context.waitTicks(20);
			}
			if (!BackFaces.SHADERS) packWithShaders(context);
			mustShow(context, world, "items", "kill @e[type=item_display]");
			command(world, "tp @a " + eyes[0]);
			context.waitTicks(20);
			mustShow(context, world, "blocks", "kill @e[type=block_display]");
			mustShow(context, world, "frames", "kill @e[type=item_frame]");
			mustShow(context, world, "pots", "fill -6 100 2 6 100 2 air");
			keepsMoving(context, world);
			changedWhileMoving(context, world);
			turnedAround(context, world);
			changedWhileLoading(context, world);
			context.runOnClient(LandOrder::check);
			context.runOnClient(Air::check);
			context.runOnClient(AllItems::check);
			context.runOnClient(AllBlocks::check);
		} finally {
			for (Module m : Modules.ALL) m.enabled.reset();
			context.runOnClient(mc -> {
				mc.options.glintSpeed().set(0.5);
				mc.options.improvedTransparency().set(false);
			});
		}
	}

	/** Takes the same picture with the feature off and on, and checks that they match although faces were left out. */
	private static void compare(ClientGameTestContext context, String name) {
		BufferedImage off = shot(context, false, "drawing-" + name + "-off");
		int before = BackFaces.skipped;
		BufferedImage on = shot(context, true, "drawing-" + name + "-on");
		int skipped = BackFaces.skipped - before;
		PneumonoClient.LOGGER.info("Faster drawing, {}: {} faces left out", name, skipped);
		if (!Pictures.match(on, off)) throw new AssertionError(name + " looks different with the feature");
		if (skipped == 0 && !BackFaces.SHADERS) throw new AssertionError("no faces were left out in " + name);
	}

	/** Things that the game makes for one moment, which keeps Java busy with cleaning up, and work that is done more than once. */
	private record Made(int rooms, int copies, int rotations, int faces, int blocks, int copied, int sorted) {}

	private static void countThrowaways(ClientGameTestContext context) {
		Made off = made(context, false), on = made(context, true);
		PneumonoClient.LOGGER.info("Throwaway things in one frame, normally: {}. With the feature: {}", off, on);
		if (on.rooms > off.rooms - 3 * EMPTY_STANDS) throw new AssertionError("there is still room for items that nobody holds");
		boolean sodium = FabricLoader.getInstance().isModLoaded("sodium"), old = PneumonoClient.MINECRAFT.contains("1.21.11");
		// Sodium has its own way for items in 1.21.11, so there the game draws none of them.
		if (!BackFaces.SHADERS && (off.faces < (sodium && old ? 0 : 100) || on.faces > 0)) throw new AssertionError("the faces of items are still drawn one by one");
		if (!BackFaces.SHADERS && (off.blocks < BLOCKS.length || on.blocks > (sodium && old ? 1 : 0))) throw new AssertionError("item frames and blocks on their own are still worked out in every frame");
		if (!old) return;
		if (off.copies < ITEMS.length || on.copies > 0) throw new AssertionError("the faces of items are still copied in every frame");
		if (FabricLoader.getInstance().isModLoaded("vulkanmod") && (off.copied == 0 || on.copied > 0)) throw new AssertionError("everything is still copied to the graphics memory twice");
		// Glass, ice, slime and honey still need their order.
		if (!BackFaces.SHADERS && (on.sorted == 0 || on.sorted > off.sorted / 2)) throw new AssertionError("items that you can't see through are still sorted");
		if (sodium) return;
		if (off.rotations < EMPTY_STANDS || on.rotations > 1) throw new AssertionError("every part of a body still gets its own rotation");
	}

	private static Made made(ClientGameTestContext context, boolean on) {
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(on));
		context.waitTicks(3);
		context.runOnClient(mc -> Work.reset());
		context.waitFor(mc -> Work.frames >= 5);
		return context.computeOnClient(mc -> new Made(Work.rooms / Work.frames, Work.copies / Work.frames, Work.rotations / Work.frames,
				Work.faces / Work.frames, Work.blocks / Work.frames, Work.copied / Work.frames, Work.sorted / Work.frames));
	}

	/** A server's pack can move the corners of items and mobs, so then every face has to stay. */
	private static void packWithShaders(ClientGameTestContext context) {
		String shader = "shaders/core/entity.vsh";
		Packs.write("pneumono-corners", shader, Packs.read(context, shader) + "\n// Not the game's own.\n");
		Packs.use(context, "pneumono-corners");
		if (leftOut(context) > 0) throw new AssertionError("faces are left out although a pack has its own shaders");
		Packs.use(context, null);
		if (leftOut(context) == 0) throw new AssertionError("no faces are left out after a pack with its own shaders is gone");
	}

	private static int leftOut(ClientGameTestContext context) {
		context.waitTicks(5);
		int before = BackFaces.skipped + Boxes.skipped();
		context.waitTicks(3);
		return BackFaces.skipped + Boxes.skipped() - before;
	}

	/** Two equal pictures prove nothing if a thing was missing from both, so this checks that removing it can be seen. */
	private static void mustShow(ClientGameTestContext context, TestSingleplayerContext world, String name, String remove) {
		BufferedImage with = shot(context, true, "drawing-" + name);
		command(world, remove);
		context.waitTicks(10);
		int different = Pictures.differences(with, shot(context, true, "drawing-no-" + name));
		if (different < 500) throw new AssertionError("the " + name + " were never on screen");
	}

	/** Sodium only keeps pictures moving that it has just seen. On 26.4.1 it doesn't look at blocks that are not part of the ground, so the fire and magma that servers build with stood still. */
	private static void keepsMoving(ClientGameTestContext context, TestSingleplayerContext world) {
		command(world, "summon block_display -0.5 102.5 5 {block_state:{Name:'minecraft:magma_block',id:'minecraft:magma_block'}}");
		command(world, "tp @a 0 101.5 2 0 0");
		context.waitTicks(20);
		for (boolean on : new boolean[] {false, true}) {
			BufferedImage before = shot(context, on, "drawing-magma-" + on);
			// The picture starts over every 24 ticks and some moments of it look the same, so one later look says little.
			int different = 0;
			for (int i = 0; i < 6 && different < 500; i++) {
				context.waitTicks(3);
				different = Pictures.differences(before, shot(context, on, "drawing-magma-later-" + on));
			}
			if (different < 500) throw new AssertionError("magma that is not part of the ground stands still, only " + different + " pixels changed");
		}
		command(world, "kill @e[type=block_display]");
	}

	/**
	 * See-through faces are drawn from the farthest to the nearest, so they get a new order when the player moves. VulkanMod mixed up old
	 * and new faces when blocks changed at the same moment, and left holes in glass and water until the player moved on.
	 */
	private static void changedWhileMoving(ClientGameTestContext context, TestSingleplayerContext world) {
		command(world, "tp @a 8.5 130 8.5 0 -90");
		context.waitTicks(20);
		Chunks.waitFor(world);
		BufferedImage last = null;
		for (int i = 0; i < 4; i++) {
			int round = i;
			context.runOnClient(mc -> {
				for (BlockPos pos : BlockPos.betweenClosed(1, 136, 1, 14, 136, 14)) {
					boolean glass = round % 2 == 0 || (pos.getX() + pos.getZ()) % 3 == 0;
					mc.level.setBlock(pos, (glass ? Blocks.GLASS : Blocks.AIR).defaultBlockState(), 19, 512);
				}
				mc.player.setPos(round % 2 == 0 ? 6.5 : 10.5, 130, 8.5);
				mc.player.setOldPosAndRot();
			});
			context.waitTicks(30);
			BufferedImage moved = Pictures.take(context, "drawing-changed-while-moving-" + i);
			context.runOnClient(mc -> mc.level.setSectionDirtyWithNeighbors(0, 8, 0));
			context.waitTicks(30);
			int different = Pictures.differences(moved, Pictures.take(context, "drawing-changed-and-redrawn-" + i));
			if (different > 0) throw new AssertionError("glass that changed while the player moved is drawn wrong: " + different + " pixels");
			if (last != null && Pictures.differences(last, moved) < 500) throw new AssertionError("the glass was never on screen");
			last = moved;
		}
	}

	/** VulkanMod only gave a new order to what was in view while the player moved. So after turning around, parts of the glass there were missing. */
	private static void turnedAround(ClientGameTestContext context, TestSingleplayerContext world) {
		Block[] blocks = {Blocks.ICE, Blocks.TINTED_GLASS, Blocks.HONEY_BLOCK};
		context.runOnClient(mc -> {
			for (BlockPos pos : BlockPos.betweenClosed(0, 160, 0, 15, 175, 15)) {
				int i = pos.getX() + pos.getY() + pos.getZ();
				if (i % 4 == 0) mc.level.setBlock(pos, blocks[i / 4 % blocks.length].defaultBlockState(), 19, 512);
			}
		});
		look(context, 8, -36, 0);
		redraw(context, world);
		BufferedImage before = Pictures.take(context, "drawing-turned-around-before");
		look(context, 52, 8, -90);
		context.waitTicks(10);
		look(context, 52, 8, 90);
		context.waitTicks(20);
		BufferedImage turned = Pictures.take(context, "drawing-turned-around");
		redraw(context, world);
		int different = Pictures.differences(turned, Pictures.take(context, "drawing-turned-around-redrawn"));
		if (different > 0) throw new AssertionError("see-through blocks are drawn wrong after turning around: " + different + " pixels");
		if (Pictures.differences(before, turned) < 500) throw new AssertionError("the see-through blocks were never on screen");
	}

	private static void look(ClientGameTestContext context, double x, double z, float yaw) {
		context.runOnClient(mc -> {
			mc.player.setPos(x, 166, z);
			mc.player.setYRot(yaw);
			mc.player.setXRot(0);
			mc.player.setOldPosAndRot();
		});
	}

	/**
	 * The first drawing of a part of the world does not know a change that comes a moment after it has started. Sodium never drew such a
	 * change, so the block kept its old look.
	 */
	private static void changedWhileLoading(ClientGameTestContext context, TestSingleplayerContext world) {
		command(world, "fill -48 96 40 47 143 40 stone");
		command(world, "tp @a 0 120 -20 0 0");
		redraw(context, world);
		for (int wait = 0; wait < 5; wait++) {
			BlockState block = (wait % 2 == 0 ? Blocks.GOLD_BLOCK : Blocks.STONE).defaultBlockState();
			context.runOnClient(mc -> Chunks.redraw());
			context.waitTicks(wait);
			context.runOnClient(mc -> {
				for (int x = -40; x < 48; x += 16) {
					for (int y = 104; y < 144; y += 16) mc.level.setBlock(new BlockPos(x, y, 40), block, 19, 512);
				}
			});
			settle(context, world);
			BufferedImage changed = Pictures.take(context, "drawing-changed-while-loading-" + wait);
			redraw(context, world);
			int different = Pictures.differences(changed, Pictures.take(context, "drawing-changed-while-loading-redrawn-" + wait));
			if (different > 0) throw new AssertionError("blocks that change " + wait + " ticks after the world is drawn from scratch keep their old look: " + different + " pixels");
		}
	}

	private static void redraw(ClientGameTestContext context, TestSingleplayerContext world) {
		context.runOnClient(mc -> Chunks.redraw());
		settle(context, world);
	}

	private static void settle(ClientGameTestContext context, TestSingleplayerContext world) {
		context.waitTicks(20);
		Chunks.waitFor(world);
		context.waitTicks(10);
	}

	private static void command(TestSingleplayerContext world, String command) {
		world.getServer().runCommand(command);
	}

	private static BufferedImage shot(ClientGameTestContext context, boolean on, String name) {
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(on));
		context.waitTicks(3);
		return Pictures.take(context, name);
	}
}
