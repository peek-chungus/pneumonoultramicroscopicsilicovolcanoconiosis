package dev.pneumono.client.skin;

import com.google.common.hash.Hashing;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mixin.SkinManagerAccessor;
import dev.pneumono.core.skin.SkinImage;
import dev.pneumono.core.skin.SkinNet;
import dev.pneumono.core.skin.SkinProblem;
import dev.pneumono.core.skin.SkinShelf;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What the player looks like, their collection of skins, and changing into one of them. Render thread only, and everything slow
 * goes to another one. The sign-in goes to Mojang with a new skin, and nowhere else: it is never saved or logged.
 */
public final class OwnSkin {
	/** Where a new skin is sent. Only the test changes it. */
	public static URI address = SkinNet.MOJANG;

	private static final SkinShelf SHELF = new SkinShelf(FabricLoader.getInstance().getGameDir().resolve("skins"));
	private static List<SkinShelf.Skin> all = List.of();
	private static boolean found;
	/** Goes up with every change of the collection. */
	private static int version;

	/** The player as Mojang knew them when the game started. */
	private static Supplier<PlayerSkin> account;
	private static boolean asked;
	/** What they changed into since then. */
	private static PlayerSkin changed;
	/** The pictures they had before, which servers still show until the player joins again. */
	private static final Set<Identifier> BEFORE = new HashSet<>();
	private static PlayerSkin given, answer;
	private static boolean fetched;
	private static SkinImage worn;
	private static boolean wornSlim;
	private static boolean changing;
	private static PlayerSkin previewed;
	private static SkinShelf.Skin shown;
	private static CompletableFuture<ClientAsset.Texture> shownTexture;
	private static final Map<Identifier, CompletableFuture<ClientAsset.Texture>> TEXTURES = new HashMap<>();

	private OwnSkin() {}

	// The player

	/** What the player looks like now, with the client's cape if they wear one. */
	public static PlayerSkin now() {
		return dressed(plain());
	}

	static PlayerSkin dressed(PlayerSkin skin) {
		return Modules.CAPES.on() ? Modules.CAPES.dress(skin, showsCape()) : skin;
	}

	private static boolean showsCape() {
		return Minecraft.getInstance().options.isModelPartEnabled(PlayerModelPart.CAPE);
	}

	private static PlayerSkin plain() {
		if (changed != null) return changed;
		Minecraft minecraft = Minecraft.getInstance();
		if (!asked) {
			asked = true;
			// The game may still be waiting for Mojang's answer.
			Util.nonCriticalIoPool().execute(() -> {
				GameProfile profile = minecraft.getGameProfile();
				minecraft.execute(() -> account = minecraft.getSkinManager().createLookup(profile, false));
			});
		}
		return account == null ? DefaultPlayerSkin.get(minecraft.getUser().getProfileId()) : account.get();
	}

	/** The server sends the skin that the player joined with. Everybody else sees that one, but the player should see the new one. */
	public static PlayerSkin replace(PlayerSkin skin) {
		if (changed == null) return skin;
		if (!BEFORE.contains(skin.body().texturePath())) return skin;
		if (!skin.equals(given)) {
			given = skin;
			answer = new PlayerSkin(changed.body(), skin.cape(), skin.elytra(), changed.model(), skin.secure());
		}
		return answer;
	}

	public static boolean wears(SkinShelf.Skin skin) {
		return worn != null && skin.same(worn, wornSlim);
	}

	/** Whether a new skin is on its way to Mojang. */
	public static boolean changing() {
		return changing;
	}

	/** Gives the player's account this skin, for every server and every computer. */
	public static void wear(SkinShelf.Skin skin, Consumer<String> say) {
		if (changing) return;
		changing = true;
		Minecraft minecraft = Minecraft.getInstance();
		String token = minecraft.getUser().getAccessToken();
		Proxy proxy = minecraft.getProxy();
		URI to = address;
		inBackground(() -> {
			SkinNet.wear(to, proxy, token, skin.image(), skin.slim());
			return skin;
		}, done -> texture(done).whenComplete((texture, problem) -> minecraft.execute(() -> {
			if (problem != null) {
				// Somebody took the file away in the meantime.
				PneumonoClient.LOGGER.warn("Could not show the new skin", problem);
				TEXTURES.values().removeIf(CompletableFuture::isCompletedExceptionally);
				changing = false;
				change(() -> {
					SHELF.look();
					return null;
				}, looked -> {}, say);
				say.accept("Your skin is changed, but it can't be shown before the next start");
				return;
			}
			PlayerSkin old = plain();
			BEFORE.add(old.body().texturePath());
			if (minecraft.getConnection() != null) {
				var info = minecraft.getConnection().getPlayerInfo(minecraft.getUser().getProfileId());
				// Before this one it may have been changed somewhere else.
				if (info != null) BEFORE.add(info.getSkin().body().texturePath());
			}
			given = null;
			changed = new PlayerSkin(texture, old.cape(), old.elytra(), model(done.slim()), old.secure());
			worn = done.image();
			wornSlim = done.slim();
			changing = false;
			boolean server = minecraft.level != null && !minecraft.hasSingleplayerServer();
			say.accept(server ? "Done. Others here see it when you join again" : "Done. This is your skin now");
		})), problem -> {
			changing = false;
			say.accept(problem);
		});
	}

	/** As if the game had just started. Only the test does this. */
	public static void forget() {
		changed = given = answer = null;
		worn = null;
		BEFORE.clear();
	}

	static PlayerModelType model(boolean slim) {
		return slim ? PlayerModelType.SLIM : PlayerModelType.WIDE;
	}

	// The collection

	public static List<SkinShelf.Skin> all() {
		return all;
	}

	public static boolean found() {
		return found;
	}

	public static int version() {
		return version;
	}

	/** Reads the folder, and puts what the player wears into it, so that they can always go back. */
	public static void look() {
		Minecraft minecraft = Minecraft.getInstance();
		Proxy proxy = minecraft.getProxy();
		boolean fetch = !fetched && changed == null;
		fetched = true;
		inBackground(() -> {
			SHELF.look();
			return null;
		}, done -> {
			found = true;
			refresh();
			if (fetch) inBackground(() -> {
				GameProfile profile = minecraft.getGameProfile();
				MinecraftProfileTexture texture = minecraft.services().sessionService().getTextures(profile).skin();
				return texture == null ? null : SHELF.add(profile.name(), SkinNet.download(proxy, texture.getUrl()), slim(texture));
			}, skin -> {
				refresh();
				if (skin == null || changed != null) return;
				worn = skin.image();
				wornSlim = skin.slim();
			}, problem -> fetched = false);
		}, problem -> PneumonoClient.LOGGER.warn("Could not read the skins: {}", problem));
	}

	private static boolean slim(MinecraftProfileTexture texture) {
		return PlayerModelType.byLegacyServicesName(texture.getMetadata("model")) == PlayerModelType.SLIM;
	}

	private static void refresh() {
		all = SHELF.all();
		version++;
	}

	/** Adds the skin of a player, or the one that a link leads to. */
	public static void add(String text, Consumer<SkinShelf.Skin> added, Consumer<String> say) {
		Minecraft minecraft = Minecraft.getInstance();
		Proxy proxy = minecraft.getProxy();
		String wanted = text.strip();
		change(() -> {
			if (SkinNet.link(wanted)) {
				SkinImage image = SkinNet.download(proxy, wanted);
				return SHELF.add(nameOf(wanted), image, image.slim());
			}
			if (!wanted.matches("\\w{1,16}")) throw new Said("Type the name of a player, or paste a link to a picture");
			var player = minecraft.services().profileRepository().findProfileByName(wanted).orElseThrow(() -> new Said("There is no player called " + wanted));
			var profile = minecraft.services().sessionService().fetchProfile(player.id(), false);
			if (profile == null) throw new Said("Mojang did not answer. Try again in a moment");
			MinecraftProfileTexture texture = minecraft.services().sessionService().getTextures(profile.profile()).skin();
			if (texture == null) throw new Said(player.name() + " wears one of Minecraft's own skins");
			return SHELF.add(player.name(), SkinNet.download(proxy, texture.getUrl()), slim(texture));
		}, added, say);
	}

	private static String nameOf(String link) {
		String path = link.replaceAll("[?#].*", "").replaceAll("^https?://[^/]*/*", ""), last = path.substring(path.lastIndexOf('/') + 1).replaceAll("(?i)\\.png$", "");
		// The links of Mojang end in a long number.
		return last.length() > 32 ? "Skin" : last;
	}

	/** Copies pictures from the player's disk. */
	public static void add(List<Path> files, Consumer<SkinShelf.Skin> added, Consumer<String> say) {
		change(() -> {
			SkinShelf.Skin last = null;
			for (Path file : files) {
				if (Files.size(file) > 50_000_000) throw new Said("This file is too large for a skin");
				SkinImage image = SkinImage.read(Files.readAllBytes(file));
				last = SHELF.add(file.getFileName().toString().replaceAll("(?i)\\.png$", ""), image, image.slim());
			}
			return last;
		}, added, say);
	}

	public static void note(SkinShelf.Skin skin, boolean slim, boolean favorite, Consumer<SkinShelf.Skin> noted, Consumer<String> say) {
		change(() -> SHELF.note(skin, slim, favorite), noted, say);
	}

	public static void delete(SkinShelf.Skin skin, Consumer<String> say) {
		change(() -> {
			SHELF.delete(skin);
			return null;
		}, done -> {}, say);
	}

	private static void change(Callable<SkinShelf.Skin> work, Consumer<SkinShelf.Skin> then, Consumer<String> say) {
		inBackground(work, skin -> {
			refresh();
			then.accept(skin);
		}, problem -> {
			refresh();
			say.accept(problem);
		});
	}

	/** Something for the player to read. */
	private static final class Said extends RuntimeException {
		private Said(String message) {
			super(message, null, false, false);
		}
	}

	private static void inBackground(Callable<SkinShelf.Skin> work, Consumer<SkinShelf.Skin> then, Consumer<String> failed) {
		Minecraft minecraft = Minecraft.getInstance();
		Util.nonCriticalIoPool().execute(() -> {
			try {
				SkinShelf.Skin skin = work.call();
				minecraft.execute(() -> then.accept(skin));
			} catch (SkinProblem | Said e) {
				minecraft.execute(() -> failed.accept(e.getMessage()));
			} catch (IOException e) {
				PneumonoClient.LOGGER.warn("Could not use the folder with the skins", e);
				minecraft.execute(() -> failed.accept("Could not save or read this file"));
			} catch (Exception e) {
				PneumonoClient.LOGGER.warn("Something went wrong with the skins", e);
				minecraft.execute(() -> failed.accept("That did not work. Try again in a moment"));
			}
		});
	}

	/** Has the game load this picture, in the same way as the skins of other players. */
	static CompletableFuture<ClientAsset.Texture> texture(SkinShelf.Skin skin) {
		String hash = Hashing.sha1().hashString(skin.file().getFileName() + " " + skin.time() + " " + skin.image().look(), StandardCharsets.UTF_8).toString();
		// Not "skins/", or Skins gives it a place in its big picture. Most of these are only looked at in a menu.
		return TEXTURES.computeIfAbsent(Identifier.fromNamespaceAndPath("pneumono", "own_skins/" + hash),
				name -> ((SkinManagerAccessor) Minecraft.getInstance().getSkinManager()).pneumono$downloader().downloadAndRegisterSkin(name, skin.file(), "", true));
	}

	/** How the player would look with this one, or null while it is being loaded. */
	public static PlayerSkin preview(SkinShelf.Skin skin) {
		// Its name takes a look at every pixel.
		if (skin != shown || shownTexture.isCompletedExceptionally()) shownTexture = texture(shown = skin);
		CompletableFuture<ClientAsset.Texture> texture = shownTexture;
		if (!texture.isDone() || texture.isCompletedExceptionally()) return null;
		PlayerSkin now = plain();
		// It is asked for in every frame.
		PlayerModelType model = model(skin.slim());
		if (previewed == null || previewed.body() != texture.join() || previewed.model() != model || previewed.cape() != now.cape() || previewed.elytra() != now.elytra())
			previewed = new PlayerSkin(texture.join(), now.cape(), now.elytra(), model, true);
		return dressed(previewed);
	}
}
