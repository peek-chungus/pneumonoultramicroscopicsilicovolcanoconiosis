package dev.pneumono.test;

import dev.pneumono.client.LetterRun;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

/** Checks that "Faster drawing" saves work for texts, and that they look exactly the same, also when a language runs from right to left. */
public final class TextTest implements FabricClientGameTest {
	/** The first letter decides where a text starts. Only one without letters, like the last, depends on the language, and only if the client leaves it to the game. */
	private static final String[] TEXTS = {"Plain text, 123!", "§cRed §lbold§r §nunder§r §mstruck§r §oslanted", "abc שלום 12!", "مرحبا 345 abc?", "漢字 かな 한글 ☺ Ωж", "", "(1) 23 > 4 ☺"};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		Language language = Language.getInstance();
		try {
			context.runOnClient(Letters::check);
			context.getInput().resizeWindow(854, 480);
			context.setScreen(Texts::new);
			BufferedImage normal = compare(context, "from-left");
			int[] off = work(context, false), on = work(context, true);
			PneumonoClient.LOGGER.info("Texts in one frame, in this order: orders, texture lists, matrices, letters one by one, letters together. Normally: {}. With the feature: {}", Arrays.toString(off), Arrays.toString(on));
			if (off[0] < 20 || off[1] < 300 || off[2] < 300) throw new AssertionError("this does not count the work: " + Arrays.toString(off));
			if (on[0] > 0) throw new AssertionError("the order of the letters is still worked out in every frame");
			if (on[1] > off[1] / 4) throw new AssertionError("every letter still gets its own list of textures");
			// A text is made again after one or two ticks. On a slow machine that is after a few frames, so there some letters are always drawn one by one.
			if (on[2] > off[2] / 20) throw new AssertionError("every letter still gets its own matrix");
			// Only 1.21.11 needs this, and Sodium has its own way.
			if (on[3] > 0) throw new AssertionError("every letter is still written one number at a time");
			if (off[4] > 0 || on[4] < 50) throw new AssertionError("the letters of a text are not drawn together");

			// The same texts in a language that starts on the right. What was remembered before is wrong now.
			context.runOnClient(mc -> Language.inject(ClientLanguage.loadFrom(mc.getResourceManager(), List.of("en_us"), true)));
			if (Pictures.differences(normal, compare(context, "from-right")) == 0) throw new AssertionError("the texts did not follow the language");
			context.runOnClient(mc -> Language.inject(language));
			if (Pictures.differences(normal, compare(context, "from-left-again")) > 0) throw new AssertionError("the texts did not change back");

			// Another font while the texts are shown. All pictures of the old letters are gone then.
			context.runOnClient(mc -> mc.options.forceUnicodeFont().set(true));
			int other = Pictures.differences(normal, compare(context, "unicode"));
			if (other == 0) throw new AssertionError("the texts did not get the other font");
			context.runOnClient(mc -> mc.options.forceUnicodeFont().set(false));
			// The letters now have other places in the picture that holds them all, which moves the edge of a few big ones.
			if (Pictures.differences(normal, compare(context, "after-unicode")) > other / 100) throw new AssertionError("the texts did not get their font back");
		} finally {
			Modules.FAST_DRAWING.enabled.reset();
			context.runOnClient(mc -> {
				Language.inject(language);
				mc.options.forceUnicodeFont().set(false);
			});
			context.setScreen(() -> null);
		}
	}

	/** Takes the same picture with the feature on and off, and checks that they match. */
	private static BufferedImage compare(ClientGameTestContext context, String name) {
		BufferedImage on = shot(context, true, "texts-" + name + "-on"), off = shot(context, false, "texts-" + name + "-off");
		int different = Pictures.differences(on, off);
		if (different > 0) throw new AssertionError("texts " + name + " look different with the feature: " + different + " pixels");
		return on;
	}

	private static BufferedImage shot(ClientGameTestContext context, boolean on, String name) {
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(on));
		context.waitTicks(3);
		return Pictures.take(context, name);
	}

	/** How often each kind of work is done in one frame. */
	private static int[] work(ClientGameTestContext context, boolean on) {
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(on));
		context.waitTicks(3);
		int before = context.computeOnClient(mc -> {
			Work.reset();
			return LetterRun.drawn;
		});
		context.waitFor(mc -> Work.frames >= 5);
		return context.computeOnClient(mc -> new int[] {Work.orders / Work.frames, Work.pages / Work.frames, Work.matrices / Work.frames, Work.letters / Work.frames, (LetterRun.drawn - before) / Work.frames});
	}

	private static final class Texts extends ClientScreen {
		private static final List<Component> FONTS = List.of(font("uniform"), font("alt"), font("illageralt"));

		Texts() {
			super(Component.literal("Texts"), null);
		}

		private static Component font(String name) {
			return Component.literal("Font " + name + " שלום 12").withStyle(Style.EMPTY.withFont(new FontDescription.Resource(Identifier.withDefaultNamespace(name))).withColor(0xFFD070));
		}

		@Override protected void build() {}

		/** The normal one moves. */
		@Override protected boolean drawBackground(Draw draw) {
			return true;
		}

		/** Else the first picture can show it still fading in. */
		@Override protected boolean comesUp() {
			return false;
		}

		@Override
		protected void drawUnder(Draw draw, int mouseX, int mouseY) {
			draw.fill(0, 0, width, height, 0xFF202830);
			for (int i = 0; i < TEXTS.length; i++) {
				draw.text(TEXTS[i], 8, 8 + i * 12, 0xFFFFFFFF);
				draw.plainText(TEXTS[i], 150, 8 + i * 12, 0xFF80FFB0);
				draw.centeredText(TEXTS[i], width - 80, 8 + i * 12, 0xA0FFFFFF);
				draw.push(8, 98 + i * 18, 1.5F);
				draw.text(TEXTS[i], 0, 0, 0xFFFFFFFF);
				draw.pop();
				draw.clip(230, 98, 300, 178);
				draw.text(TEXTS[i], 220, 98 + i * 12, 0xFFFFFFFF);
				draw.unclip();
			}
			for (int i = 0; i < FONTS.size(); i++) draw.plainText(FONTS.get(i), 310, 98 + i * 12, 0xFFFFFFFF);
		}
	}
}
