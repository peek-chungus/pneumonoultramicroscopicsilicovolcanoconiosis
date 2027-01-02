package dev.pneumono.core.skin;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkinTest {
	private static final String TOKEN = "very-secret";
	private HttpServer server;
	private String base;
	private final List<String> asked = new ArrayList<>();
	private byte[] sent;
	private volatile int answer = 200;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		base = "http://127.0.0.1:" + server.getAddress().getPort();
		server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			asked.add(exchange.getRequestMethod() + " " + path + " " + exchange.getRequestHeaders().getFirst("Authorization"));
			sent = exchange.getRequestBody().readAllBytes();
			int code = path.equals("/skins") ? answer : 200;
			byte[] body = path.equals("/page") ? "<html>a page, and not a picture</html>".getBytes(StandardCharsets.UTF_8) : path.equals("/skin.png") ? png(64, 64, 0xFF336699) : new byte[0];
			if (path.equals("/moved")) {
				exchange.getResponseHeaders().set("Location", "/skin.png");
				code = 302;
			}
			if (path.equals("/circle") || code == 307) {
				exchange.getResponseHeaders().set("Location", "/circle");
				code = 307;
			}
			if (code == 401) exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
			exchange.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
			if (body.length > 0) exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private static byte[] png(int width, int height, int color) {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, color);
		return png(image);
	}

	private static byte[] png(BufferedImage image) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, "png", out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static String problem(org.junit.jupiter.api.function.Executable run) {
		return assertThrows(SkinProblem.class, run).getMessage();
	}

	@Test
	void sendsThePictureAndTheArms() throws IOException {
		SkinImage skin = SkinImage.read(png(64, 64, 0xFF336699));
		SkinNet.wear(URI.create(base + "/skins"), Proxy.NO_PROXY, TOKEN, skin, true);
		assertEquals(List.of("POST /skins Bearer " + TOKEN), asked);
		String body = new String(sent, StandardCharsets.ISO_8859_1);
		assertTrue(body.contains("name=\"variant\"\r\n\r\nslim\r\n"), body);
		int from = body.indexOf("image/png\r\n\r\n") + 13, to = body.lastIndexOf("\r\n--");
		assertTrue(SkinImage.read(body.substring(from, to).getBytes(StandardCharsets.ISO_8859_1)).looksLike(skin));
	}

	@Test
	void saysWhatIsWrongWithoutTheSignIn() throws IOException {
		SkinImage skin = SkinImage.read(png(64, 64, 0xFF336699));
		for (int code : new int[] {307, 400, 401, 403, 429, 500}) {
			answer = code;
			String problem = problem(() -> SkinNet.wear(URI.create(base + "/skins"), Proxy.NO_PROXY, TOKEN, skin, false));
			assertFalse(problem.contains(TOKEN), problem);
			if (code == 401) assertTrue(problem.startsWith("Your sign-in"), problem);
			if (code == 429) assertTrue(problem.startsWith("That was too often"), problem);
		}
		// Nobody else got the sign-in, even where the answer was to ask somewhere else.
		assertTrue(asked.stream().allMatch(line -> line.startsWith("POST /skins ")), asked.toString());
		server.stop(0);
		assertEquals("Could not reach Mojang. Are you online?", problem(() -> SkinNet.wear(URI.create(base + "/skins"), Proxy.NO_PROXY, TOKEN + "\n", skin, false)));
		assertEquals("https://api.minecraftservices.com/minecraft/profile/skins", SkinNet.MOJANG.toString());
	}

	@Test
	void downloadsPictures() throws IOException {
		SkinImage skin = SkinImage.read(png(64, 64, 0xFF336699));
		assertTrue(SkinNet.download(Proxy.NO_PROXY, " " + base + "/skin.png ").looksLike(skin));
		assertTrue(SkinNet.download(Proxy.NO_PROXY, base + "/moved").looksLike(skin));
		assertEquals("This link leads to a page. Use one that ends in .png", problem(() -> SkinNet.download(Proxy.NO_PROXY, base + "/page")));
		assertEquals("This link leads in circles", problem(() -> SkinNet.download(Proxy.NO_PROXY, base + "/circle")));
		for (String link : List.of("file:///etc/passwd", "https://", "https:// a b", "nothing")) assertEquals("This is not a link to a picture", problem(() -> SkinNet.download(Proxy.NO_PROXY, link)));
		assertTrue(asked.stream().allMatch(line -> line.endsWith(" null")), asked.toString());
	}

	@Test
	void takesOnlySkins() throws IOException {
		assertTrue(problem(() -> SkinImage.read(png(128, 128, -1))).contains("128 x 128"));
		assertTrue(problem(() -> SkinImage.read(new byte[100])).contains("PNG"));
		byte[] half = png(64, 64, 0xFF336699);
		assertEquals("This picture is damaged", problem(() -> SkinImage.read(java.util.Arrays.copyOf(half, 60))));
		SkinImage.read(png(64, 32, 0xFF336699));
	}

	@Test
	void seesSlimArms() throws IOException {
		BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) image.setRGB(x, y, 0xFF336699);
		assertFalse(SkinImage.read(png(image)).slim());
		for (int color : new int[] {0, 0xFF000000, -1}) {
			for (int y = 20; y < 32; y++) for (int x = 54; x < 56; x++) image.setRGB(x, y, color);
			assertTrue(SkinImage.read(png(image)).slim());
		}
		assertFalse(SkinImage.read(png(64, 64, 0xFF000000)).slim(), "an all black skin");
		assertFalse(SkinImage.read(png(64, 32, 0)).slim());
	}

	@Test
	void oldSkinsGetALeftSide() throws IOException {
		BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) image.setRGB(x, y, 0xFF000000 | x << 8 | y);
		SkinImage skin = SkinImage.read(png(image));
		// The front of the right leg, in a mirror.
		assertEquals(0xFF000000 | 4 << 8 | 20, skin.pixel(23, 52));
		assertEquals(0xFF000000 | 44 << 8 | 31, skin.pixel(39, 63));
		// Nothing of the hat was see-through, so there is none.
		assertEquals(0, skin.pixel(40, 8) >>> 24);
	}

	@Test
	void drawsACharacter() throws IOException {
		BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 32; x++) image.setRGB(x, y, 0xFFFF0000);
		for (int y = 16; y < 32; y++) for (int x = 0; x < 64; x++) image.setRGB(x, y, x < 16 ? 0xFF0000FF : 0xFF00FF00);
		int[] dots = SkinDrawing.draw(SkinImage.read(png(image)), false, 60, 110);
		assertEquals(0, dots[0]);
		assertEquals(0xFF0000FF, dots[15 * 60 + 30], "the face, with red last");
		assertEquals(0xFF00FF00, dots[50 * 60 + 30], "the body");
		assertTrue(dots[90 * 60 + 25] << 8 >>> 24 > 200, "the leg");
	}

	@Test
	void keepsSkins(@TempDir Path folder) throws IOException {
		Path files = folder.resolve("skins");
		SkinShelf shelf = new SkinShelf(files);
		shelf.look();
		assertTrue(shelf.all().isEmpty());
		SkinImage blue = SkinImage.read(png(64, 64, 0xFF0000FF)), red = SkinImage.read(png(64, 64, 0xFFFF0000));
		SkinShelf.Skin first = shelf.add("../../Blue|one", blue, false), second = shelf.add("CON", red, true);
		assertEquals(files.resolve("Blueone.png"), first.file());
		assertEquals("CON_", second.name());
		assertEquals(first, shelf.add("again", blue, false));
		assertEquals("Blueone 2", shelf.add("Blueone", blue, true).name(), "the same with other arms");
		shelf.note(first, false, true);
		Files.write(files.resolve("by hand.png"), png(64, 64, 0xFF00FF00));
		Files.write(files.resolve("holiday.png"), png(300, 200, -1));
		SkinShelf again = new SkinShelf(files);
		again.look();
		assertEquals(4, again.all().size());
		assertEquals("Blueone", again.all().getFirst().name(), "the favorite comes first");
		assertTrue(again.all().stream().filter(s -> s.name().equals("CON_")).allMatch(SkinShelf.Skin::slim));
		again.delete(again.all().getFirst());
		assertFalse(Files.exists(first.file()));
		shelf.look();
		assertEquals(3, shelf.all().size());
	}
}
