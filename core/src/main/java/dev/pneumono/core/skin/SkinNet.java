package dev.pneumono.core.skin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/** Talks to Mojang about the player's skin, and downloads pictures. */
public final class SkinNet {
	/** Mojang's own address for this. The sign-in of the player goes nowhere else. */
	public static final URI MOJANG = URI.create("https://api.minecraftservices.com/minecraft/profile/skins");
	private static final int WAIT = 10_000, MOST_HOPS = 3;

	private SkinNet() {}

	/** Gives the player's account this skin. */
	public static void wear(URI address, Proxy proxy, String token, SkinImage skin, boolean slim) throws IOException {
		String line = "magma" + UUID.randomUUID().toString().replace("-", "");
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.writeBytes(("--" + line + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic")
				+ "\r\n--" + line + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
		body.writeBytes(skin.png());
		body.writeBytes(("\r\n--" + line + "--\r\n").getBytes(StandardCharsets.US_ASCII));
		HttpURLConnection connection = open(address, proxy);
		int answer;
		try {
			connection.setRequestMethod("POST");
			connection.setDoOutput(true);
			connection.setRequestProperty("Authorization", "Bearer " + token);
			connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + line);
			connection.getOutputStream().write(body.toByteArray());
			answer = connection.getResponseCode();
		} catch (IOException | IllegalArgumentException e) {
			// Java's own message could have what was sent in it.
			throw new SkinProblem("Could not reach Mojang. Are you online?");
		} finally {
			connection.disconnect();
		}
		if (answer / 100 == 2) return;
		throw new SkinProblem(switch (answer) {
			case 401 -> "Your sign-in has run out. Start the game again from your launcher";
			case 403 -> "Mojang does not let this account change its skin";
			case 429 -> "That was too often. Wait a minute and try again";
			case 400 -> "Mojang did not take this picture";
			default -> "Mojang has a problem right now (" + answer + "). Try again later";
		});
	}

	/** Downloads a skin from any site. Nothing about the player is sent. */
	public static SkinImage download(Proxy proxy, String link) throws IOException {
		URI address = address(link);
		for (int i = 0; i < MOST_HOPS; i++) {
			HttpURLConnection connection = open(address, proxy);
			try {
				int answer = connection.getResponseCode();
				if (answer / 100 == 3 && connection.getHeaderField("Location") != null) {
					address = address(address.resolve(connection.getHeaderField("Location")).toString());
					continue;
				}
				if (answer != 200) throw new SkinProblem("There is no picture at this link (" + answer + ")");
				try (InputStream in = connection.getInputStream()) {
					byte[] file = in.readNBytes(SkinImage.MOST_BYTES + 1);
					if (file.length > 1 && file[0] != (byte) 0x89) throw new SkinProblem("This link leads to a page. Use one that ends in .png");
					return SkinImage.read(file);
				}
			} catch (SkinProblem e) {
				throw e;
			} catch (IOException | IllegalArgumentException e) {
				throw new SkinProblem("Could not download this link");
			} finally {
				connection.disconnect();
			}
		}
		throw new SkinProblem("This link leads in circles");
	}

	public static boolean link(String text) {
		String lower = text.strip().toLowerCase(Locale.ROOT);
		return lower.startsWith("http://") || lower.startsWith("https://");
	}

	private static URI address(String link) throws SkinProblem {
		try {
			URI address = new URI(link.strip());
			// Mojang still writes its links without the s.
			if ("textures.minecraft.net".equalsIgnoreCase(address.getHost())) address = new URI("https", address.getHost(), address.getPath(), null);
			if (link(address.toString()) && address.getHost() != null) return address;
		} catch (URISyntaxException e) {
			// The same answer as for every other link that is none.
		}
		throw new SkinProblem("This is not a link to a picture");
	}

	private static HttpURLConnection open(URI address, Proxy proxy) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) address.toURL().openConnection(proxy);
		connection.setConnectTimeout(WAIT);
		connection.setReadTimeout(WAIT);
		// With a sign-in on board, Java must not go anywhere else by itself.
		connection.setInstanceFollowRedirects(false);
		connection.setUseCaches(false);
		connection.setRequestProperty("User-Agent", "MinecraftMod/1.0");
		return connection;
	}
}
