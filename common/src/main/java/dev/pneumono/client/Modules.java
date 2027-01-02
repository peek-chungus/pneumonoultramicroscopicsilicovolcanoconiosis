package dev.pneumono.client;

import dev.pneumono.client.camera.Freecam;
import dev.pneumono.client.camera.Freelook;
import dev.pneumono.client.cosmetics.Pet;
import dev.pneumono.client.cosmetics.Wings;
import dev.pneumono.client.hud.CustomTextHud;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.ItemsHud;
import dev.pneumono.client.hud.KeystrokesHud;
import dev.pneumono.client.hud.SprintHud;
import dev.pneumono.client.hud.TextHuds;
import dev.pneumono.client.media.MediaHud;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.shaders.Shaders;
import dev.pneumono.client.skin.SkinChanger;
import dev.pneumono.client.slop.EmoteWheel;
import dev.pneumono.client.slop.KillEffects;
import dev.pneumono.client.visual.Capes;
import dev.pneumono.client.visual.Fog;
import dev.pneumono.client.visual.Glass;
import dev.pneumono.client.visual.MenuBlur;
import dev.pneumono.client.visual.MotionBlur;
import dev.pneumono.client.visual.NoFog;
import dev.pneumono.core.HudModule;
import dev.pneumono.core.Module;
import dev.pneumono.core.Module.Category;
import dev.pneumono.core.Setting;

import java.util.List;
import java.util.stream.Stream;

/** Every feature in the client. */
public final class Modules {
	private Modules() {}

	public static final class FastWorldLoad extends Module {
		public final Setting.Bool warmUp = add(new Setting.Bool("warm_up", "Start in the menus", true));

		FastWorldLoad() {
			super("fast_world_load", "Fast world loading", "Loads worlds while you are still in the menus, and more chunks at a time while you play", Category.PERFORMANCE, true);
		}
	}

	public static final class QuickStart extends Module {
		QuickStart() {
			super("quick_start", "Quick start", "Gets you to the title screen sooner, without the logo fade that blocks clicks for two seconds", Category.PERFORMANCE, true);
		}
	}

	public static final class Crowds extends Module {
		Crowds() {
			super("crowds", "Smoother servers", "Spends less time drawing the sidebar, the player list, names over players and enchanted items", Category.PERFORMANCE, true);
		}
	}

	public static final class FastDrawing extends Module {
		FastDrawing() {
			super("fast_drawing", "Faster drawing", "Does less work in each frame for what is in view, the HUD, texts, items, mobs, particles and see-through things. Everything looks the same", Category.PERFORMANCE, true);
		}
	}

	public static final class FastWorlds extends Module {
		FastWorlds() {
			super("fast_worlds", "Smoother singleplayer", "Keeps your own worlds at full speed when a lot of redstone switches at once. Everything works exactly as before", Category.PERFORMANCE, true);
		}
	}

	public static final class BackgroundFps extends Module {
		public final Setting.Num limit = add(new Setting.Num("limit", "FPS while in background", 30, 5, 60, 5));

		/** The game runs its ticks between frames. Below about 20 FPS they go out in pairs, which anticheats can take for a speed hack. */
		private static final int LOWEST_ON_SERVERS = 30;

		BackgroundFps() {
			super("background_fps", "Background FPS limit", "Frees up your PC while you are tabbed out, but never below 30 on servers", Category.PERFORMANCE, true);
		}

		public int fps(boolean onServer) {
			return onServer ? Math.max(limit.asInt(), LOWEST_ON_SERVERS) : limit.asInt();
		}
	}

	public static final class Particles extends Module {
		public final Setting.Num amount = add(new Setting.Num("amount", "Particles shown (%)", 50, 0, 100, 5));

		Particles() {
			super("particles", "Particle reducer", "Shows only some particles, for busy fights and farms", Category.PERFORMANCE, false);
		}
	}

	public static final class Zoom extends Module {
		public final Setting.Num factor = add(new Setting.Num("factor", "Zoom amount", 4, 1.5, 20, 0.5));
		public final Setting.Num smooth = add(new Setting.Num("smooth", "Smooth time (s)", 0.15, 0, 1, 0.05));
		public final Setting.Bool scroll = add(new Setting.Bool("scroll", "Scroll to change zoom", true));

		Zoom() {
			super("zoom", "Zoom", "Hold the zoom key to look closer", Category.VISUAL, true);
		}
	}

	public static final class Fullbright extends Module {
		public final Setting.Num strength = add(new Setting.Num("strength", "Strength (%)", 100, 10, 100, 5));

		Fullbright() {
			super("fullbright", "Fullbright", "Lights up dark areas. Some servers do not allow it", Category.VISUAL, false);
		}
	}

	public static final class BlockOutline extends Module {
		public final Setting.Num red = add(new Setting.Num("red", "Red", 255, 0, 255, 5));
		public final Setting.Num green = add(new Setting.Num("green", "Green", 255, 0, 255, 5));
		public final Setting.Num blue = add(new Setting.Num("blue", "Blue", 255, 0, 255, 5));
		public final Setting.Num alpha = add(new Setting.Num("alpha", "Opacity", 200, 5, 255, 5));
		public final Setting.Bool hidden = add(new Setting.Bool("hidden_edges", "Also show the hidden edges", false));

		BlockOutline() {
			super("block_outline", "Block outline", "Colors the outline of the block you are looking at. It can also show the edges you can't see", Category.VISUAL, false);
		}

		public int argb() {
			return alpha.asInt() << 24 | red.asInt() << 16 | green.asInt() << 8 | blue.asInt();
		}
	}

	public static final Look LOOK = new Look();
	public static final FastWorldLoad FAST_WORLD_LOAD = new FastWorldLoad();
	public static final FewerFreezes FEWER_FREEZES = new FewerFreezes();
	public static final QuickStart QUICK_START = new QuickStart();
	public static final Crowds CROWDS = new Crowds();
	public static final FastDrawing FAST_DRAWING = new FastDrawing();
	public static final FastWorlds FAST_WORLDS = new FastWorlds();
	public static final SmoothMotion SMOOTH_MOTION = new SmoothMotion();
	public static final LowLatency LOW_LATENCY = new LowLatency();
	public static final BackgroundFps BACKGROUND_FPS = new BackgroundFps();
	public static final Particles PARTICLES = new Particles();
	public static final Zoom ZOOM = new Zoom();
	public static final Freelook FREELOOK = new Freelook();
	public static final Freecam FREECAM = new Freecam();
	public static final Fullbright FULLBRIGHT = new Fullbright();
	public static final ClearView CLEAR_VIEW = new ClearView();
	public static final BlockOutline BLOCK_OUTLINE = new BlockOutline();
	public static final Crosshair CROSSHAIR = new Crosshair();
	public static final ToggleSprint SPRINT_TOGGLE = new ToggleSprint();
	public static final SidebarAndChat SIDEBAR_AND_CHAT = new SidebarAndChat();
	public static final Screenshots SCREENSHOTS = new Screenshots();
	public static final KeepPlaying KEEP_PLAYING = new KeepPlaying();
	public static final NameChanger NAME_CHANGER = new NameChanger();
	public static final AutoClicker AUTO_CLICKER = new AutoClicker();
	public static final AntiDrop ANTI_DROP = new AntiDrop();
	public static final MotionBlur MOTION_BLUR = new MotionBlur();
	public static final NoFog NO_FOG = new NoFog();
	public static final Fog FOG = new Fog();
	public static final Capes CAPES = new Capes();
	public static final SkinChanger SKINS = new SkinChanger();
	public static final Wings WINGS = new Wings();
	public static final Pet PET = new Pet();
	public static final Shaders SHADERS = new Shaders();
	public static final KillEffects KILL_EFFECTS = new KillEffects();
	public static final EmoteWheel EMOTE_WHEEL = new EmoteWheel();
	public static final MenuBlur MENU_BLUR = new MenuBlur();
	public static final Glass GLASS = new Glass();
	public static final Saturation SATURATION = new Saturation();
	public static final ArmorDisplay ARMOR = new ArmorDisplay();

	public static final ItemsHud ITEMS = new ItemsHud();
	public static final SprintHud SPRINT_STATUS = new SprintHud();
	public static final MediaHud MEDIA_PLAYER = new MediaHud();
	public static final List<HudItem> HUD = Stream.concat(TextHuds.create().stream(), Stream.of(new KeystrokesHud(), ITEMS, SPRINT_STATUS, new CustomTextHud(), MEDIA_PLAYER)).toList();

	public static final List<Module> ALL = Stream.of(
			Stream.of(FAST_WORLD_LOAD, SMOOTH_MOTION, LOW_LATENCY, FEWER_FREEZES, QUICK_START, CROWDS, FAST_DRAWING, FAST_WORLDS, BACKGROUND_FPS, PARTICLES, ZOOM, FULLBRIGHT, CROSSHAIR, SPRINT_TOGGLE, CLEAR_VIEW, BLOCK_OUTLINE, MOTION_BLUR, NO_FOG, FOG, CAPES, SKINS, WINGS, PET, SHADERS, SIDEBAR_AND_CHAT, SCREENSHOTS, KEEP_PLAYING, AUTO_CLICKER, NAME_CHANGER, ANTI_DROP, FREELOOK, FREECAM, KILL_EFFECTS, EMOTE_WHEEL, MENU_BLUR, SATURATION, ARMOR, LOOK, GLASS),
			PackMods.ALL.stream(),
			HUD.stream().map(HudModule.class::cast)).flatMap(s -> s).map(Module.class::cast).toList();

	/** The features with a tile in the menu. */
	public static final List<Module> TILES = ALL.stream().filter(Module::hasTile).toList();
}
