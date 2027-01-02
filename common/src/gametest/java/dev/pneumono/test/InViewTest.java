package dev.pneumono.test;

import com.mojang.math.Transformation;
import dev.pneumono.client.BackFaces;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Puts displays with every item, every block and many texts just as far out of view as it takes to leave them out. Drawn by the game itself,
 * nothing of them may be on the screen then, also while you walk.
 */
public final class InViewTest implements FabricClientGameTest {
	private static final int PAGE = 96, STEPS = 4, FAR = 300, MOBS = 70, VIEWS = 24;
	private static final String NAME = ",CustomName:\"name\",CustomNameVisible:1b";
	private static final Random RANDOM = new Random(11);
	/** What is there now, and which way is out of the view for each. */
	private static final Map<Display, Vec3> SHOWN = new LinkedHashMap<>();
	/** Those of which nobody knows how large they are. */
	private static final TreeSet<String> UNKNOWN = new TreeSet<>();
	private static int all, id;
	private static double away;

	/** The world without any of them, and that while you walk. */
	private record Shots(CompletableFuture<BufferedImage> still, List<CompletableFuture<BufferedImage>> walking) {
		boolean done() {
			return still.isDone() && walking.stream().allMatch(CompletableFuture::isDone);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || BackFaces.SHADERS) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		double before = context.computeOnClient(mc -> mc.options.fovEffectScale().get());
		CloudStatus clouds = context.computeOnClient(mc -> mc.options.cloudStatus().get());
		context.runOnClient(mc -> {
			mc.options.fovEffectScale().set(0.0);
			mc.options.cloudStatus().set(CloudStatus.OFF);
			mc.options.bobView().set(true);
			Overlay.hide(mc, true);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.getInput().resizeWindow(854, 480);
			Chunks.waitFor(world);
			for (String c : new String[]{"gamemode spectator @a", "time set noon", "weather clear", "tp @a 0 250 0 30 -35"}) world.getServer().runCommand(c);
			context.waitTicks(40);
			// From now on only what this test does changes anything.
			world.getServer().runCommand("tick freeze");
			context.waitTicks(5);
			Shots empty = context.computeOnClient(mc -> shots(mc, true));
			context.waitFor(mc -> empty.done());

			List<Function<Minecraft, Display>> displays = new ArrayList<>();
			BuiltInRegistries.ITEM.forEach(item -> displays.add(mc -> item(mc, new ItemStack(item))));
			int items = displays.size();
			BuiltInRegistries.BLOCK.forEach(block -> displays.add(mc -> block(mc, block.getStateDefinition().getPossibleStates().get(RANDOM.nextInt(block.getStateDefinition().getPossibleStates().size())))));
			int blocks = displays.size() - items;
			// Up to a full page, so that there is always something to see.
			for (int i = 0; i < 2 * PAGE || displays.size() % PAGE != 0; i++) displays.add(InViewTest::text);
			for (int first = 0; first < displays.size(); first += PAGE) {
				List<Function<Minecraft, Display>> page = displays.subList(first, first + PAGE);
				boolean walk = first / PAGE % 4 == 0;
				String name = "in-view-" + first / PAGE;
				Shots shots = context.computeOnClient(mc -> {
					show(mc, page);
					return shots(mc, walk);
				});
				CompletableFuture<BufferedImage> near = context.computeOnClient(mc -> {
					// Two blocks further in, many of them have to be there, or this would test nothing.
					SHOWN.forEach((display, side) -> place(display, display.position().subtract(side.scale(2))));
					Frames.draw(mc);
					return Pictures.drawn(mc);
				});
				context.waitFor(mc -> shots.done() && near.isDone());
				context.runOnClient(mc -> clear(mc));
				same(name, empty.still, shots.still);
				for (int i = 0; i < shots.walking.size(); i++) same(name + "-walking-" + i, empty.walking.get(i), shots.walking.get(i));
				if (Pictures.differences(empty.still.join(), near.join()) < 200) {
					Pictures.save(near.join(), name + "-near");
					throw new AssertionError(name + ": nothing to see, even though everything is close to the edge of the view");
				}
			}
			PneumonoClient.LOGGER.info("In view: {} displays, left out {} blocks from the middle of the view on average. Nobody knows the size of {}: {}", all, Math.round(away / all * 10) / 10.0, UNKNOWN.size(), UNKNOWN);
			if (all < items + blocks * 0.8) throw new AssertionError("too many displays can't be left out: " + UNKNOWN);
			context.runOnClient(InViewTest::exceptions);
			if (FabricLoader.getInstance().isModLoaded("vulkanmod")) mobs(context, world);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("a mod or the game changed inside", e);
		} finally {
			for (Module m : Modules.ALL) m.enabled.reset();
			context.runOnClient(mc -> {
				mc.options.fovEffectScale().set(before);
				mc.options.cloudStatus().set(clouds);
				Overlay.hide(mc, false);
			});
		}
	}

	private static void same(String name, CompletableFuture<BufferedImage> without, CompletableFuture<BufferedImage> with) {
		if (Pictures.differences(without.join(), with.join()) == 0) return;
		Pictures.save(without.join(), name + "-without");
		Pictures.save(with.join(), name + "-with");
		throw new AssertionError(name + ": something is left out that you can see");
	}

	/** What the game draws itself. */
	private static Shots shots(Minecraft mc, boolean walk) {
		Modules.FAST_DRAWING.enabled.set(false);
		mc.player.avatarState().resetBob();
		Frames.draw(mc);
		Shots shots = new Shots(Pictures.drawn(mc), new ArrayList<>());
		for (int i = 0; walk && i < STEPS; i++) {
			// As fast as it gets. The picture goes to one side, down, to the other side and down again.
			for (int j = 0; j < 30; j++) mc.player.avatarState().updateBob(0.1f);
			mc.player.avatarState().addWalkDistance(2f / STEPS);
			mc.player.avatarState().addWalkDistance(0);
			Frames.draw(mc);
			shots.walking.add(Pictures.drawn(mc));
		}
		mc.player.avatarState().resetBob();
		return shots;
	}

	/** Makes the displays, and moves each one out of the view until it is no longer drawn. */
	private static void show(Minecraft mc, List<Function<Minecraft, Display>> page) {
		Modules.FAST_DRAWING.enabled.set(true);
		for (Function<Minecraft, Display> make : page) SHOWN.put(make.apply(mc), Vec3.ZERO);
		// In this frame it finds out how far they reach.
		Frames.draw(mc);
		Frustum view = Frames.view(mc);
		Vector3f right = Frames.eyes(mc).rotation().transform(new Vector3f(1, 0, 0)), up = Frames.eyes(mc).rotation().transform(new Vector3f(0, 1, 0)), ahead = Frames.eyes(mc).rotation().transform(new Vector3f(0, 0, -1));
		for (Display display : List.copyOf(SHOWN.keySet())) {
			double angle = RANDOM.nextDouble() * Math.PI * 2, depth = 1 + RANDOM.nextDouble() * 14;
			Vector3f out = new Vector3f(right).mul((float) Math.cos(angle)).add(new Vector3f(up).mul((float) Math.sin(angle)));
			Vec3 start = Frames.eyes(mc).position().add(new Vec3(ahead).scale(depth)), side = new Vec3(out);
			double in = 0, gone = FAR;
			place(display, start.add(side.scale(gone)));
			if (Frames.sees(mc, display, view)) {
				UNKNOWN.add(name(display));
				remove(mc, display);
				continue;
			}
			while (gone - in > 0.01) {
				double half = (in + gone) / 2;
				place(display, start.add(side.scale(half)));
				if (Frames.sees(mc, display, view)) in = half;
				else gone = half;
			}
			place(display, start.add(side.scale(gone)));
			SHOWN.put(display, side);
			all++;
			away += gone;
		}
	}

	private static void place(Display display, Vec3 at) {
		display.setPos(at);
		display.xOld = at.x;
		display.yOld = at.y;
		display.zOld = at.z;
	}

	private static String name(Display display) {
		if (display instanceof Display.ItemDisplay item) return item.itemRenderState().itemStack().getItem().toString();
		return display instanceof Display.BlockDisplay block ? BuiltInRegistries.BLOCK.getKey(block.blockRenderState().blockState().getBlock()).toString() : "a text";
	}

	private static Entity make(Minecraft mc, String type) {
		Entity made = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(type)).create(mc.level, EntitySpawnReason.LOAD);
		// A number that the server doesn't use.
		made.setId(--id);
		return made;
	}

	private static Display item(Minecraft mc, ItemStack stack) {
		Display.ItemDisplay display = (Display.ItemDisplay) make(mc, "item_display");
		display.setItemStack(stack);
		display.setItemTransform(ItemDisplayContext.values()[RANDOM.nextInt(ItemDisplayContext.values().length)]);
		return add(mc, display);
	}

	private static Display block(Minecraft mc, BlockState block) {
		Display.BlockDisplay display = (Display.BlockDisplay) make(mc, "block_display");
		display.setBlockState(block);
		return add(mc, display);
	}

	private static Display text(Minecraft mc) {
		Display.TextDisplay display = (Display.TextDisplay) make(mc, "text_display");
		StringBuilder letters = new StringBuilder();
		for (int i = RANDOM.nextInt(60); i >= 0; i--) letters.append(RANDOM.nextInt(12) == 0 ? "\n" : RANDOM.nextInt(6) == 0 ? " " : RANDOM.nextInt(8) == 0 ? "\u4f60" : "" + (char) (33 + RANDOM.nextInt(90)));
		ChatFormatting[] styles = {ChatFormatting.BOLD, ChatFormatting.ITALIC, ChatFormatting.UNDERLINE, ChatFormatting.STRIKETHROUGH, ChatFormatting.RED};
		display.setText(Component.literal(letters.toString()).withStyle(styles[RANDOM.nextInt(styles.length)], styles[RANDOM.nextInt(styles.length)]));
		display.setLineWidth(20 + RANDOM.nextInt(300));
		if (RANDOM.nextBoolean()) display.setBackgroundColor(RANDOM.nextInt());
		// With a shadow, seen through walls, the usual background, and to one side.
		display.setFlags((byte) RANDOM.nextInt(32));
		return add(mc, display);
	}

	/** Turned, stretched and moved at random. Some of them are on the way to another place. */
	private static Display add(Minecraft mc, Display display) {
		Vec3 at = Frames.eyes(mc).position().add(new Vec3(Frames.eyes(mc).rotation().transform(new Vector3f(0, 0, -1))).scale(8));
		display.setYRot(RANDOM.nextFloat() * 360);
		display.setXRot(RANDOM.nextFloat() * 180 - 90);
		display.yRotO = display.getYRot();
		display.xRotO = display.getXRot();
		place(display, at);
		display.setBillboardConstraints(RANDOM.nextBoolean() ? Display.BillboardConstraints.FIXED : Display.BillboardConstraints.values()[RANDOM.nextInt(4)]);
		display.setTransformation(look());
		// The game doesn't draw displays that are far away, and here only the view counts.
		display.setViewRange(100);
		mc.level.addEntity(display);
		display.tickCount = 100;
		display.tick();
		if (RANDOM.nextInt(4) == 0) {
			display.setTransformationInterpolationDuration(40);
			display.setTransformationInterpolationDelay(0);
			display.setTransformation(look());
			display.tick();
			display.tickCount += RANDOM.nextInt(40);
		}
		return display;
	}

	private static Transformation look() {
		Vector3f away = RANDOM.nextInt(3) == 0 ? new Vector3f() : new Vector3f((float) RANDOM.nextGaussian(), (float) RANDOM.nextGaussian(), (float) RANDOM.nextGaussian()).mul(1.5f);
		// With large ones, small mistakes show.
		float size = 0.2f + RANDOM.nextFloat() * (RANDOM.nextInt(3) == 0 ? 15 : 2);
		Vector3f scale = RANDOM.nextBoolean() ? new Vector3f(size) : new Vector3f(RANDOM.nextFloat() * 2 - 1, RANDOM.nextFloat(), RANDOM.nextFloat()).mul(size);
		return new Transformation(away, turn(), scale, turn());
	}

	private static Quaternionf turn() {
		return RANDOM.nextInt(3) == 0 ? new Quaternionf() : new Quaternionf().rotationXYZ(RANDOM.nextFloat() * 7, RANDOM.nextFloat() * 7, RANDOM.nextFloat() * 7);
	}

	private static void remove(Minecraft mc, Display display) {
		mc.level.removeEntity(display.getId(), Entity.RemovalReason.DISCARDED);
		SHOWN.remove(display);
	}

	private static void clear(Minecraft mc) {
		for (Display display : List.copyOf(SHOWN.keySet())) remove(mc, display);
	}

	/** Things that draw more than the display itself, or make the game see more than its view. */
	private static void exceptions(Minecraft mc) throws ReflectiveOperationException {
		Modules.FAST_DRAWING.enabled.set(true);
		Vec3 eyes = Frames.eyes(mc).position(), ahead = new Vec3(Frames.eyes(mc).rotation().transform(new Vector3f(0, 0, -1)));
		Vec3 behind = eyes.subtract(ahead.scale(9));
		Display display = block(mc, Blocks.STONE.defaultBlockState());
		SHOWN.put(display, Vec3.ZERO);
		plain(mc, display, null, null);
		place(display, behind);
		check(mc, display, false, "a block behind you");

		Modules.FAST_DRAWING.enabled.set(false);
		check(mc, display, true, "a block behind you, without the feature");
		Modules.FAST_DRAWING.enabled.set(true);
		display.setCustomName(Component.literal("name"));
		display.setCustomNameVisible(true);
		check(mc, display, true, "a name");
		display.setCustomNameVisible(false);
		flag(display, 6, true);
		check(mc, display, true, "a glowing outline");
		flag(display, 6, false);
		flag(display, 0, true);
		check(mc, display, true, "flames");
		flag(display, 0, false);
		int ticks = display.tickCount;
		display.tickCount = 0;
		check(mc, display, true, "a display that is new");
		display.tickCount = ticks;

		mc.player.hurtTime = 5;
		check(mc, display, true, "the tilted view after a hit");
		mc.player.hurtTime = 0;
		mc.player.portalEffectIntensity = 0.5f;
		check(mc, display, true, "the bent view in a portal");
		mc.player.portalEffectIntensity = 0;
		mc.player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 100));
		check(mc, display, true, "the bent view with nausea");
		mc.player.removeEffect(MobEffects.NAUSEA);
		check(mc, display, false, "a block behind you again");

		change(mc, display, () -> display.setShadowRadius(1));
		check(mc, display, true, "a shadow");
		change(mc, display, () -> display.setShadowRadius(0));
		check(mc, display, false, "a block without a shadow again");

		// Its place is behind you, but it is drawn in front of you, and the other way around.
		plain(mc, display, ahead.scale(18).toVector3f(), null);
		check(mc, display, true, "a block in view, with its place behind you");
		place(display, eyes.add(ahead.scale(9)));
		check(mc, display, true, "a block far ahead");
		plain(mc, display, ahead.scale(-18).toVector3f(), null);
		check(mc, display, false, "a block behind you, with its place in view");
		// It turns around its place, and then it is in front of you.
		place(display, behind);
		change(mc, display, () -> {
			display.setYRot(180);
			display.yRotO = 180;
			display.setTransformation(new Transformation(new Vector3f((float) -ahead.x, (float) ahead.y, (float) -ahead.z).mul(18), null, null, null));
		});
		check(mc, display, true, "a block in view that is turned around its place behind you");
		display.setYRot(0);
		check(mc, display, true, "a block that is just turning");
		plain(mc, display, null, new Vector3f(12));
		check(mc, display, true, "a block that reaches into the view from behind you");
		plain(mc, display, null, null);
		check(mc, display, false, "a small block behind you");
		change(mc, display, () -> display.setTransformation(new Transformation(null, new Quaternionf(0, 0, 0, 2), null, null)));
		check(mc, display, true, "a turn that also stretches");
		plain(mc, display, null, null);
		// It could be drawn anywhere between here and there.
		display.xOld = eyes.x + ahead.x * 9;
		display.yOld = eyes.y + ahead.y * 9;
		display.zOld = eyes.z + ahead.z * 9;
		check(mc, display, true, "a block that has just moved behind you");
		place(display, behind);

		// The next move of a display starts from where the last frame was.
		Field last = Display.class.getDeclaredField("lastProgress");
		last.setAccessible(true);
		change(mc, display, () -> {
			display.setTransformationInterpolationDuration(1000);
			display.setTransformationInterpolationDelay(-500);
			display.setTransformation(new Transformation(null, null, new Vector3f(2), null));
		});
		last.setFloat(display, 0);
		check(mc, display, false, "a block that grows behind you");
		if (Math.abs(last.getFloat(display) - 0.5f) > 0.01f) throw new AssertionError("a display that is left out goes on from " + last.getFloat(display));
		clear(mc);

		Display text = text(mc);
		SHOWN.put(text, Vec3.ZERO);
		change(mc, text, () -> ((Display.TextDisplay) text).setText(Component.literal("letters")));
		plain(mc, text, null, null);
		place(text, behind);
		check(mc, text, false, "a text behind you");
		change(mc, text, () -> ((Display.TextDisplay) text).setText(Component.literal("letters").withStyle(ChatFormatting.OBFUSCATED)));
		check(mc, text, true, "letters that change all the time");
		clear(mc);
	}

	/** Neither moving nor turned. */
	private static void plain(Minecraft mc, Display display, Vector3f away, Vector3f scale) {
		change(mc, display, () -> {
			display.setTransformationInterpolationDuration(0);
			display.setTransformationInterpolationDelay(0);
			display.setBillboardConstraints(Display.BillboardConstraints.FIXED);
			display.setYRot(0);
			display.setXRot(0);
			display.yRotO = display.xRotO = 0;
			display.setTransformation(new Transformation(away, null, scale, null));
		});
	}

	/** Changes how a display looks, and draws it once. */
	private static void change(Minecraft mc, Display display, Runnable change) {
		change.run();
		display.tick();
		Frames.draw(mc);
	}

	private static void check(Minecraft mc, Display display, boolean drawn, String what) {
		// It looks at the player once for each view.
		if (Frames.sees(mc, display, new Frustum(Frames.view(mc))) != drawn) throw new AssertionError(what + (drawn ? " is left out" : " is drawn"));
	}

	/** Only servers can set these. */
	private static void flag(Display display, int flag, boolean on) throws ReflectiveOperationException {
		Method set = Entity.class.getDeclaredMethod("setSharedFlag", int.class, boolean.class);
		set.setAccessible(true);
		set.invoke(display, flag, on);
	}

	/**
	 * VulkanMod has a rule of its own for mobs: it draws all those near you, also behind you, and none whose middle is in a part of the world that
	 * is out of sight. With our correction it has to look as if the game had decided, and what is out of view may not be drawn.
	 */
	private static void mobs(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		// This mod hides mobs too, a moment later than the picture shows it.
		Field hides = FabricLoader.getInstance().isModLoaded("entityculling") ? Class.forName("dev.tr7zw.entityculling.versionless.EntityCullingVersionlessBase").getField("enabled") : null;
		if (hides != null) hides.setBoolean(null, false);
		Consumer<String> run = world.getServer()::runCommand;
		run.accept("difficulty hard");

		// The head of a giant shows above a wall. Behind that wall are a pig with a name, one that glows, and one that can't be seen. There are no names while the HUD is hidden.
		context.runOnClient(mc -> Overlay.hide(mc, false));
		String place = "8 157 8 0 0";
		run.accept("tp @a " + place);
		summon(run, "minecraft:giant", "8 153.5 34", "");
		summon(run, "minecraft:pig", "3 150 36", NAME);
		summon(run, "minecraft:pig", "8 148 36", ",Glowing:1b");
		summon(run, "minecraft:pig", "13 150 36", "");
		context.waitTicks(20);
		Chunks.waitFor(world);
		run.accept("fill 0 144 20 15 159 20 stone");
		context.waitTicks(20);
		Chunks.waitFor(world);
		watch(context, run, "wall", place, new int[3]);
		run.accept("fill 0 144 20 15 159 20 air");
		run.accept("kill @e[type=!player]");
		context.runOnClient(mc -> Overlay.hide(mc, true));
		for (Module m : Modules.ALL) m.enabled.reset();

		// Rooms of 16 blocks with walls, floors and ceilings between them. Some of those are missing.
		for (int at = 0; at < 54; at++) {
			if (RANDOM.nextInt(4) == 0) continue;
			int side = at % 3, plane = 16 + at / 3 % 2 * 16, a = at / 6 % 3 * 16, b = at / 18 * 16;
			int x = side == 0 ? plane : a, y = 144 + (side == 1 ? plane : side == 0 ? a : b), z = side == 2 ? plane : b;
			run.accept("fill " + x + " " + y + " " + z + " " + (x + (side == 0 ? 0 : 15)) + " " + (y + (side == 1 ? 0 : 15)) + " " + (z + (side == 2 ? 0 : 15)) + " stone");
		}
		List<EntityType<?>> types = context.computeOnClient(mc -> BuiltInRegistries.ENTITY_TYPE.stream().filter(MobsTest::wanted).<EntityType<?>>map(type -> type).toList());
		for (int i = 0; i < MOBS; i++) summon(run, i % 6 == 0 ? "minecraft:giant" : EntityType.getKey(types.get(RANDOM.nextInt(types.size()))).toString(), somewhere(), i % 5 == 0 ? NAME : i % 5 == 1 ? ",Glowing:1b" : "");
		context.waitTicks(20);
		Chunks.waitFor(world);
		int[] count = new int[3];
		for (int i = 0; i < VIEWS; i++) watch(context, run, "" + i, somewhere() + " " + RANDOM.nextInt(360) + " " + (RANDOM.nextInt(100) - 50), count);
		if (hides != null) hides.setBoolean(null, true);
		PneumonoClient.LOGGER.info("In view: {} mobs in {} pictures, and {} behind walls were left out", count[0], count[2], count[1]);
		if (count[0] < VIEWS || count[1] < VIEWS) throw new AssertionError("too few mobs to test anything: " + count[0] + " drawn, " + count[1] + " behind walls");
	}

	private static String somewhere() {
		return RANDOM.nextInt(48) + " " + (144 + RANDOM.nextInt(46)) + " " + RANDOM.nextInt(48);
	}

	private static void summon(Consumer<String> run, String type, String place, String more) {
		run.accept("summon " + type + " " + place + " {NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b,Rotation:[" + RANDOM.nextInt(360) + "f,0f]" + more + "}");
	}

	/** Compares two pictures from the same place, and two more after a small turn. Counts the mobs that were drawn, those that were left out, and the pictures. */
	private static void watch(ClientGameTestContext context, Consumer<String> run, String name, String place, int[] count) throws ReflectiveOperationException {
		Object options = Class.forName("net.vulkanmod.Initializer").getField("CONFIG").get(null);
		Field rule = options.getClass().getField("entityCulling");
		run.accept("tp @a " + place);
		context.waitTicks(3);
		List<CompletableFuture<BufferedImage>> pictures = new ArrayList<>();
		String wrong = context.computeOnClient(mc -> {
			String found = null;
			for (int turned = 0; turned < 2; turned++) {
				// After such a small turn, the last search for what is in view is used again.
				mc.player.setYRot(mc.player.getYRot() + turned * 0.6f);
				mc.player.yRotO = mc.player.getYRot();
				Frames.draw(mc);
				pictures.add(Pictures.drawn(mc));
				Frustum view = Frames.view(mc);
				List<Entity> seen = new ArrayList<>();
				for (Entity mob : mc.level.entitiesForRendering()) {
					if (mob == mc.player || !Frames.sees(mc, mob, view)) continue;
					seen.add(mob);
					if (!view.isVisible(mob.getBoundingBox().inflate(4))) found = mob + " is drawn, but not in view";
				}
				set(rule, options, false);
				for (Entity mob : mc.level.entitiesForRendering()) if (mob != mc.player && Frames.sees(mc, mob, view)) count[seen.contains(mob) ? 0 : 1]++;
				count[2]++;
				Frames.draw(mc);
				pictures.add(Pictures.drawn(mc));
				set(rule, options, true);
			}
			return found;
		});
		context.waitFor(mc -> pictures.stream().allMatch(CompletableFuture::isDone));
		if (wrong != null) throw new AssertionError(wrong);
		for (int i = 0; i < pictures.size(); i += 2) same("in-view-mobs-" + name + "-" + i, pictures.get(i + 1), pictures.get(i));
	}

	private static void set(Field option, Object of, boolean to) {
		try {
			option.setBoolean(of, to);
		} catch (IllegalAccessException e) {
			throw new AssertionError(e);
		}
	}
}
