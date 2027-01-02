package dev.pneumono.test;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.awt.image.BufferedImage;
import java.util.Comparator;
import java.util.List;

/** Looks at every mob in the game, with armor and as a baby, with "Faster drawing" off and on. They have to look the same. */
public final class MobsTest implements FabricClientGameTest {
	private static final int ROW = 9, ROWS = 3;
	private static final String GEAR = "equipment:{head:{id:\"minecraft:diamond_helmet\",count:1,components:{\"minecraft:enchantment_glint_override\":true,\"minecraft:trim\":{material:\"minecraft:gold\",pattern:\"minecraft:eye\"}}},"
			+ "chest:{id:\"minecraft:leather_chestplate\",count:1,components:{\"minecraft:enchantment_glint_override\":true}},legs:{id:\"minecraft:netherite_leggings\",count:1},"
			+ "feet:{id:\"minecraft:chainmail_boots\",count:1,components:{\"minecraft:enchantment_glint_override\":true}},"
			+ "mainhand:{id:\"minecraft:trident\",count:1},offhand:{id:\"minecraft:shield\",count:1},saddle:{id:\"minecraft:saddle\",count:1}}";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		List<EntityType<?>> mobs = context.computeOnClient(mc -> BuiltInRegistries.ENTITY_TYPE.stream().filter(MobsTest::wanted)
				.<EntityType<?>>map(t -> t).sorted(Comparator.comparing(EntityType::getHeight)).toList()); // The big ones would hide the others.
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.getInput().resizeWindow(854, 480);
			Chunks.waitFor(world);
			context.runOnClient(mc -> mc.options.glintSpeed().set(0.0)); // A moving glint is never the same twice.
			for (String c : new String[]{"difficulty hard", "gamemode spectator @a", "fill -20 99 -10 20 99 14 stone", "tick freeze"}) command(world, c);
			context.runOnClient(Boxes::check);
			context.waitTicks(40); // Until the view no longer gets wider from flying.
			int glints = Boxes.glints();
			for (int first = 0, page = 0; first < mobs.size(); first += ROW * ROWS, page++) {
				for (int i = 0; i < ROW * ROWS && first + i < mobs.size(); i++) {
					EntityType<?> mob = mobs.get(first + i);
					String place = (i % ROW * 3.2 - 12.8) + " " + (100 + i / ROW * 2.2) + " " + (4 + i / ROW * 3);
					command(world, "summon " + EntityType.getKey(mob) + " " + place + " {NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b,Rotation:[" + (150 + i * 40) + "f,10f]"
							+ (i % 2 == 0 ? "," + GEAR : ",IsBaby:1b,Age:-24000") + (i % 5 == 0 ? ",Glowing:1b" : "") + "}");
				}
				String[] eyes = {"0 103.5 -7 0 8", "-13 101 1 -70 -5"};
				for (int i = 0; i < eyes.length; i++) {
					command(world, "tp @a " + eyes[i]);
					context.waitTicks(15);
					compare(context, page + "-" + i);
				}
				command(world, "execute as @e[type=!player] run tp @s ~ ~-60 ~"); // They leave clouds behind.
				command(world, "kill @e[type=!player]");
				command(world, "tick step 25");
				context.waitTicks(30);
			}
			PneumonoClient.LOGGER.info("Mobs: {} glints drawn with the corners of the armor", Boxes.glints() - glints);
			if (glints >= 0 && Boxes.glints() == glints) throw new AssertionError("the glint of armor is still worked out again");
			names(context, world);
		} finally {
			for (Module m : Modules.ALL) m.enabled.reset();
			context.runOnClient(mc -> mc.options.glintSpeed().set(0.5));
		}
	}

	/** A pig called Dinnerbone stands on its head, also if it only gets that name while you look at it. */
	private static void names(ClientGameTestContext context, TestSingleplayerContext world) {
		command(world, "summon pig 0 100 4 {NoAI:1b,Silent:1b,PersistenceRequired:1b,CustomNameVisible:1b,Rotation:[130f,0f],CustomName:\"Bob\"}");
		command(world, "tp @a 0 100 0 0 0");
		context.waitTicks(15);
		BufferedImage bob = compare(context, "bob");
		command(world, "data merge entity @e[type=pig,limit=1] {CustomName:{text:\"Dinner\",color:\"red\",extra:[{text:\"bone\"}]}}");
		context.waitTicks(5);
		if (Pictures.differences(bob, compare(context, "dinnerbone")) < 1000) throw new AssertionError("a pig called Dinnerbone does not stand on its head");
		command(world, "data merge entity @e[type=pig,limit=1] {CustomName:\"Bob\"}");
		context.waitTicks(5);
		if (!Pictures.match(bob, compare(context, "bob-again"))) throw new AssertionError("a pig that is called Bob again looks different");
	}

	/** The dragon is too big for this. */
	static boolean wanted(EntityType<?> type) {
		return type.canSummon() && DefaultAttributes.hasSupplier(type) && !EntityType.getKey(type).getPath().equals("ender_dragon");
	}

	private static BufferedImage compare(ClientGameTestContext context, String name) {
		BufferedImage off = shot(context, false, "mobs-" + name + "-off");
		int before = Boxes.skipped();
		BufferedImage on = shot(context, true, "mobs-" + name + "-on");
		int skipped = Boxes.skipped() - before;
		PneumonoClient.LOGGER.info("Mobs, {}: {} sides left out", name, skipped);
		if (Boxes.skipped() >= 0 && skipped == 0) throw new AssertionError("no sides of mobs were left out");
		if (!Pictures.match(on, off)) throw new AssertionError(name + " looks different with the feature");
		return on;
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
