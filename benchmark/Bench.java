import java.io.*;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;
import java.util.zip.*;

/**
 * Runs the same scripted Minecraft test in several setups on this computer and writes a comparison.
 * Usage: java Bench.java [options]. See README.md next to this file.
 */
public class Bench {
	static final String FABRIC_LOADER = "0.20.1";
	static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	static final String RUNTIMES = "https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";

	/** A download pinned by its checksum, so every run and every computer gets the same file. */
	record Pinned(String url, String sha512) {}

	record Version(String id, String modProject, List<String> defaultJvm, Pinned sodium, Pinned vulkanMod, Pinned fabricApi,
			List<Pinned> bundled, Pinned fabulouslyOptimized) {}

	static final String MODRINTH = "https://cdn.modrinth.com/data/";
	/** What the Minecraft launcher gives 1.21.11. For newer versions the game's own version file lists the options. */
	static final List<String> OLD_LAUNCHER_JVM = List.of("-Xmx2G", "-XX:+UnlockExperimentalVMOptions", "-XX:+UseG1GC",
			"-XX:G1NewSizePercent=20", "-XX:G1ReservePercent=20", "-XX:MaxGCPauseMillis=50", "-XX:G1HeapRegionSize=32M");
	/** What our 1.21.11 packs use instead, from JAVA_OPTIONS in pack/build_pack.py, with the same memory limit. On 26.4.1 they use the launcher's. */
	static final List<String> PACK_JVM = List.of("-Xmx2G", "-XX:+UseZGC", "-XX:+ZGenerational");
	static final List<Version> VERSIONS = List.of(
			new Version("26.4.1", "mc26", null,
					new Pinned(MODRINTH + "AANobbMI/versions/Q5eO2uNw/sodium-fabric-0.9.4%2Bmc26.4.jar",
					"e4dea8840af5397584f0b665b6acc551ce0170e41f47428b11f18755269203c7ab3133d89e171ea28af14dfdad279e328252246e7d1d137315e258df6cb3f391"),
					null,
					new Pinned(MODRINTH + "P7dR8mSH/versions/PBs6hru1/fabric-api-0.170.1%2B26.4.1.jar",
					"376b56e67cd1fba6d07580b5fe905e7a8ae9b624aa19ea5014cee05e077c72153f50a03b6c23dc8f3f28069c86418260149201a787eb21a7aed4c07852d0f5f4"),
					List.of(new Pinned(MODRINTH + "gvQqBUqZ/versions/8yeb3Imo/lithium-fabric-0.27.1%2Bmc26.4.jar",
							"fa48f8b2626f7186eb8764dd29e946f489e0b158696e69e1626a204b0036d1d95964f50f774ab18097ed4b71ffeafd6b9d1b1fb8ca10eaa1eec10d1ca2b2599a"),
							new Pinned(MODRINTH + "uXXizFIs/versions/d5ddUdiB/ferritecore-9.0.0-fabric.jar",
							"d81fa97e11784c19d42f89c2f433831d007603dd7193cee45fa177e4a6a9c52b384b198586e04a0f7f63cd996fed713322578bde9a8db57e1188854ae5cbe584"),
							new Pinned(MODRINTH + "g96Z4WVZ/versions/Yvs8Kmgr/BadOptimizations-3.0.2-26.1-4.jar",
							"717e0f5c2ff2cad37a796c08e3907e47ffb0ee936570bab5999a8b24e12c44323d00281c6070c0f363ebcdebd71627549fe80cf148e803669c78626409a30dc0"),
							new Pinned(MODRINTH + "NNAgCjsB/versions/kPeEL9g4/entityculling-fabric-1.12.3-mc26.4.jar",
							"5daf2bded02d9c6648bea87febe9d2d5a870b66c36057543126bfb16efe10201ade14fd86a0627c4216f080c2f1cee405217205595d0cba51ef593e5de39d44f"),
							new Pinned(MODRINTH + "EsAfCjCV/versions/isur8gjV/appleskin-fabric-mc26.4-3.0.10.jar",
							"385a0142faf58f37a8c821ce3166a524ec21e6b86fc59cda02a142cab9b7f54206dddc59082f9524329727d56f5374f7b2c96eedd14099e642b525a53cec8212"),
							new Pinned(MODRINTH + "Y8uFrUil/versions/TlU2wfsm/ukulib-fabric-2.3.0%2B26.4.jar",
							"14ed19e4435bad581b0ea9da77a163577ea302c937539235ed1493ff95afea60ff0575411069e0d8bbbd1a4dffd5ea6271d0148197175008ae0dd3f36c3f8ff7"),
							new Pinned(MODRINTH + "wF189hn9/versions/30nb8nS2/ukus-armor-hud-fabric-0.15.0%2Bmc26.4.jar",
							"e7bf91db3180812c651d284a27b69f180f205c3e04fe71424cbd16b78fd7e33e997ff8c12050ff9a01a0535aadae0ae31245b145f8e6260ef1b8d3129421a2cf"),
							new Pinned(MODRINTH + "zV5r3pPn/versions/FkP6Rsat/skinlayers3d-fabric-1.12.0-mc26.4.jar",
							"808a7ae614e520031173907ba07765061f780d340feee845aa32f27bcec6b91f176a2ccfba26a5286f19bb602d7b58c720bd827e4bf53a57262efe7b948ce538"),
							new Pinned(MODRINTH + "9s6osm5g/versions/FFM7lJli/cloth-config-fabric-26.4.173.jar",
							"8531e02454f7385ed74e94045ec4e67752d229d28e6486c0b4a51b37a2acb61394427fef2613772212f0fbdb8b10d5822fc96d8c7d7ca72cffee3f9f46a6c4a1"),
							new Pinned(MODRINTH + "jhIMhAcy/versions/lnBWNTpL/combat-hitbox%2B-1.3.0%2B26.4.1.jar",
							"cb7d27f457f2db0725c84ec9205ff89ec91e3f35aea585521330663252ae165c040dca94fe106c29df35881f53092e5f31afff9d11c86d48539501a9e790a438"),
							new Pinned(MODRINTH + "ozpC8eDC/versions/bGsf0NJz/marlows-crystal-optimizer-2.0.0%2Bmc26.1-26.3.jar",
							"48bc70ee562d6be9235f663a9b53e379c04614ddff5eee5d6c6fb335caefb15fa5bf7d8bf69328848c88a67b011e8306d0bbf034d804e29e9bbe198fda60c948"),
							new Pinned(MODRINTH + "GfoMZ9Ly/versions/DYUUr5QN/ShieldStatus-4.3.0%2B26.4-26.4.1.jar",
							"0da00cddfe16be6882e7c3649609311c23150e3ce3f0fb3eb7c6a96d212c1a0cb6d040d8bbb347d18713753c0b92634e5983b6226cf58187ca61f0a142c77b02"),
							new Pinned(MODRINTH + "2M01OLQq/versions/KdyofmCJ/shulkerboxtooltip-fabric-5.4.4%2B26.4.jar",
							"f7000e279b6dbf216693f5438079b257802ba7cc034c9951ea4021f1b8e3d6995507b186616ed9ca7d556c6b567ec308957ca49c61106efc4cd2235f9f742c5e"),
							new Pinned(MODRINTH + "T9FDHbY5/versions/9n34518X/statuseffecttimer-2.0.0%2B26.4.jar",
							"92c0fca0116e0b26cf6ba6127f9d3222efba65a07b050036777c93608fd554a8dae059d5fa885a4214faed97c2225c318fc6be1f998bbfc1538b6311c9f83c9d"),
							new Pinned(MODRINTH + "T9R7YTnA/versions/euyzCT8P/totemcounter-fabric-1.15.0%2Bmc26.4.jar",
							"2230b167d069ebcb1e31839cf0da6cd0ddd4390376fe9383cb470c5064acf3f9089d6e1bc8765f8544c1a8b3b7c66d3e298f11f4700a4c42339ad29978669e0c"),
							new Pinned(MODRINTH + "7P86n6Vg/versions/jBmbgMW1/WalksyLib-2.0.12%2B26.4-26.4.1.jar",
							"b1a442fd1514c70c80a2ba6279ae07f55febdf7a196f5c8f57b19c759daae1622607ccda1f4d7399e9807a63e0b6c496bf4b65496d35dabf9d719e83803dbd4e"),
							new Pinned(MODRINTH + "5ZwdcRci/versions/kzVmBemv/ImmediatelyFast-Fabric-1.18.1%2B26.4.1.jar",
							"8de058548547338b3a6f5ca79c2c7bb342df4397d370ec54208c9a43847200ba41bef22cba91cc1fbfc0f26b66ca201c3822442da1c6535a8bb13b5f8c978b6c")),
					new Pinned(MODRINTH + "1KVo5zza/versions/WeBjFcra/Fabulously.Optimized-v16.1.0-alpha.3.mrpack",
							"cc00d1f19c807dcdcc8601e453d7efab1445a2c7c6450cd2239a3e64bab182d26f091ca7afa5bf40291dfbc757b7c4012873aeb01776c34c109b4f422822cfc3")),
			new Version("1.21.11", "mc1.21.11", OLD_LAUNCHER_JVM,
					new Pinned(MODRINTH + "AANobbMI/versions/YDluZZCl/sodium-fabric-0.8.15%2Bmc1.21.11.jar",
					"3b1b7f8616e65abeff433f7f104b58aa23ae8dc600452bbf44fc31fa384732a5d006df332dfb9784cf2a2eac220fc48ebc7547c023ad564f404a034b4b20fdb5"),
					new Pinned(MODRINTH + "JYQhtZtO/versions/hWKRTXbQ/VulkanMod-0.6.8%2B1.21.11.jar",
					"cbc25c9baee5e3d0e187476ce0b461a5b278341140df9764f4032d1186d8eab8607680480ce09f63887772a7547626d57b11b6a8a90bd5f53de0196bbfc573bb"),
					new Pinned(MODRINTH + "P7dR8mSH/versions/aBAd8A8F/fabric-api-0.141.7%2B1.21.11.jar",
					"23758d496268e905b228311dd61fe1c5409323f5ae703d618bce47f50553d1bd882aec218a831079ebf98702646a5f1e12a2c50746a6a1e04c0ddccd8f267487"),
					List.of(new Pinned(MODRINTH + "gvQqBUqZ/versions/Ow7wA0kG/lithium-fabric-0.21.4%2Bmc1.21.11.jar",
							"f14a5c3d2fad786347ca25083f902139694f618b7c103947f2fd067a7c5ee88a63e1ef8926f7d693ea79ed7d00f57317bae77ef9c2d630bf5ed01ac97a752b94"),
							new Pinned(MODRINTH + "uXXizFIs/versions/Ii0gP3D8/ferritecore-8.2.0-fabric.jar",
							"3210926a82eb32efd9bcebabe2f6c053daf5c4337eebc6d5bacba96d283510afbde646e7e195751de795ec70a2ea44fef77cb54bf22c8e57bb832d6217418869"),
							new Pinned(MODRINTH + "g96Z4WVZ/versions/TzhBjUI6/BadOptimizations-3.0.3-1.21.10-11.jar",
							"bdea7d1d8970d7b05318f2349be4935766498fa3eb6a8624e53fac6f0d766de8cd6e8ffbb13860ff779a28bbaae7332419793c2f49641e3039349012f2edfa53"),
							new Pinned(MODRINTH + "NNAgCjsB/versions/TEVSrwME/entityculling-fabric-1.12.3-mc1.21.11.jar",
							"9a69ae25c533997be328954819393c58ec33682f9d3d0eae5fe006753542e1708e8146298a800170a27c128444d434479e5d97963be66fee30131ed47e04dbdf"),
							new Pinned(MODRINTH + "EsAfCjCV/versions/59ti1rvg/appleskin-fabric-mc1.21.11-3.0.8.jar",
							"d32206cb8d6fac7f0b579f7269203135777283e1639ccb68f8605e9f5469b5b54305fd36ba82c64b48b89ae4f1a38501bfb5827284520c3ec622d95edcfa34de"),
							new Pinned(MODRINTH + "Y8uFrUil/versions/t9ZJ7RPT/ukulib-1.10.2%2B1.21.11.jar",
							"b910faa547c636a73d800d1b9afb66fe92fdfd33caf81a535057db04b814370898b36dce784b2fed8237965cea8c1e2f75871b91bf3c205bfd3382b64878c5a3"),
							new Pinned(MODRINTH + "wF189hn9/versions/ZDZWmIsH/ukus-armor-hud-0.10.2%2Bmc1.21.11.jar",
							"eb5e7b09b101782e220cfab6e5f9791c0b1d9c668d84017080818febe2fac579acbc03855c000b60a27dc5b50b6a384646e1396c9b853554c5bcb97567b4d3ec"),
							new Pinned(MODRINTH + "zV5r3pPn/versions/3hDVDLMp/skinlayers3d-fabric-1.12.0-mc1.21.11.jar",
							"b5cfd9ced896e6788605fe0967e1daea67b8691852af4f99657c0de2b442a27819433301b2a92c4b6953e9c41d57b2739eb6bccf6734fabc83d339dbf78203ac"),
							new Pinned(MODRINTH + "5J1t3PV8/versions/4Z68XJ4T/herosanchoroptimizer-1.1.4.jar",
							"5b15966f0562f659c4749c9b879d84fe8fbcd0ced48104c5016946b6632b20109a9eaa4011756104ac04ae88ab7db779891c854b4e15e89fcf01305f8490af5a"),
							new Pinned(MODRINTH + "9s6osm5g/versions/H5PKdRcX/cloth-config-21.11.169-fabric.jar",
							"c3be6c1c8a94c69a888b5694e88dfece1e4512944bc32b7ca03f9ff0dbff056c52794598348b661064e68443e973647db76536431c11322a9d66875105ae4d0d"),
							new Pinned(MODRINTH + "jhIMhAcy/versions/7bFF3LUd/combat-hitbox%2B-1.2.1%2B1.21.11.jar",
							"70340bb8303fd7616858cf7b0ef98705cc5b5600a796c0929c30a5dd9cdaf7af75a82544da1bd59f2290bab69a39b4b9a5982004d28e2ebd300a34639d5cf4fa"),
							new Pinned(MODRINTH + "HfLFMeJe/versions/U0KdeHqo/ShieldFixes-2.1.0%2B1.21.11.jar",
							"8480360ff8c504164df4bab02f9f16632d906f239be0b268834079f0903356bf3c71ed580af728cfa1ca2cecbfde1c0c11ccf86f9b04363458f7e08ccd4b1745"),
							new Pinned(MODRINTH + "4alTd2ag/versions/enCy1rFC/ConsumableOptimizer-2.2.4%2B1.21.11.jar",
							"78b99894429e8ccb43e29bbb4ca53de578cd8e6bed2f8a5b131574fcae302401cfc08b5c8ea528bb57e46bb5fadf5674c686157e69174ef0d35cd95d02ff29d5"),
							new Pinned(MODRINTH + "ozpC8eDC/versions/Wzw6RsOc/marlows-crystal-optimizer-2.0.0%2Bmc1.21.11.jar",
							"7a5590d3ceaebec3b8155afb0ef48e277a2aa987e8503bc2aa78ad7993dc43bc8334c8a09cc9cd54277a34ca771347c090531f242f9036048d17b7b82b6b5747"),
							new Pinned(MODRINTH + "GfoMZ9Ly/versions/dHLpLZtk/ShieldStatus-4.3.0%2B1.21.11.jar",
							"11f1475dccab05d29a33caeb171b290c18030f47710e2708177e0a8e769128d672315994f3ef1d7eab145fe210f8d6a0fef65f033187b10b63610f70347b7355"),
							new Pinned(MODRINTH + "2M01OLQq/versions/rZovgkWT/shulkerboxtooltip-fabric-5.2.16%2B1.21.11.jar",
							"98cd0950adafa086201d4595e558c15697ba1c9eda1b47c30803081ae48e2594e74cae5b743b3283990fa9d0da6caab87958bf2e97125bc3cb9107f6ab6f1882"),
							new Pinned(MODRINTH + "T9FDHbY5/versions/bARFUUiZ/statuseffecttimer-2.0.0%2B1.21.6.jar",
							"c5531fde368e3b9fa0e74aa5aa36a04696a7fe448caaef27bde0002a4101a324c28aa6e575f613ea924ab470775ba75c395cefbebb0fc3235964ee2e8068bca5"),
							new Pinned(MODRINTH + "T9R7YTnA/versions/eRAPu7Ge/totemcounter-1.11.2%2Bmc1.21.11.jar",
							"0bc9a07d58e5d2c88a78727802f121fd24da740a4410949cc302e1e19588c48b8a3f3d6105ad3f3b9ca59644a3c42a0e81c1ea8548b84766807bf47da65da11c"),
							new Pinned(MODRINTH + "7P86n6Vg/versions/rmyD3CZv/WalksyLib-2.0.12%2B1.21.11.jar",
							"c2acf3197599a52809f66cc354e4e35cfbb954fb3ded9a40f41a98ad95192c54432ffc6f262fd469511a77b0e4e39c755c51dabdb042d323a671d9f1805c05e8"),
							new Pinned(MODRINTH + "5ZwdcRci/versions/cXgZrUSN/ImmediatelyFast-Fabric-1.14.5%2B1.21.11.jar",
							"7fb7c978fc8323c85c65478ff97fc08bbe0b9e5db7333297dbbfd3d9a2347aca76ac575728ab1f6876964f1a7d08ac7de0d2309fab0127849c2a5e236e46c02c")),
					new Pinned(MODRINTH + "1KVo5zza/versions/K0lc692U/Fabulously.Optimized-v13.3.0-mr.1.mrpack",
							"13a3a2a1e9795056ef2ef343baf3c75eff8af7dd2b300e716a382707622943c1201968bf2748e19d7ff64efbe55b6e73c9567d0b555f4bd34b5725d532b08546")));

	/** One world per round, the same for every setup. Plain numbers, so nobody can say they were picked to look good. */
	static final List<String> SEEDS = List.of("1", "2", "3", "4", "5");
	static final String FIRST_SEED = "0";

	/** Which world the player goes into, and how quickly. Our client starts loading in the menus, so it matters. */
	enum Press {
		RIGHT_AWAY("wait0", 0, false),
		AFTER_5_S("wait5", 5, false),
		/** Also after 5 seconds, but another seed is typed right before, so nothing that was made until then can be used. */
		SEED_CHANGED("seed-changed", 5, true),
		/** Opens the saved world in the list instead of making a new one. */
		SAVED_WORLD("saved-world", 0, false);

		final String file;
		final int wait;
		final boolean changeSeed;

		Press(String file, int wait, boolean changeSeed) {
			this.file = file;
			this.wait = wait;
			this.changeSeed = changeSeed;
		}
	}

	static final Path HERE = Path.of(System.getProperty("bench.home", "")).toAbsolutePath();
	static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
			.proxy(ProxySelector.getDefault()).connectTimeout(Duration.ofSeconds(20)).build();

	static Path cache = HERE.resolve("cache");
	static int rounds = 5;
	static int renderDistance = 12;
	static String[] size = {"1280", "720"};
	static List<String> versions = VERSIONS.stream().map(Version::id).toList();
	static List<String> setups;
	static boolean loadOnly;
	static boolean skipFirst;
	static boolean check;
	static boolean sameJava;
	/** Rounds of the long play test, or 0 for the normal benchmark. */
	static int longPlay;
	static final Map<String, List<Path>> clientJars = new HashMap<>();
	static final List<String> extraJvm = new ArrayList<>();
	static final List<String> notes = new ArrayList<>();

	public static void main(String[] args) throws Exception {
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--rounds" -> rounds = Integer.parseInt(args[++i]);
				case "--versions" -> versions = List.of(args[++i].split(","));
				case "--setups" -> setups = List.of(args[++i].split(","));
				case "--render-distance" -> renderDistance = Integer.parseInt(args[++i]);
				case "--size" -> size = args[++i].split("x", 2);
				case "--load-only" -> loadOnly = true;
				case "--skip-first" -> skipFirst = true;
				case "--check" -> check = true;
				case "--same-java" -> sameJava = true;
				case "--long-play" -> longPlay = Integer.parseInt(args[++i]);
				case "--cache" -> cache = Path.of(args[++i]).toAbsolutePath();
				case "--jvm" -> extraJvm.add(args[++i]);
				case "--note" -> notes.add(args[++i]);
				case "--client" -> {
					String[] parts = args[++i].split("=", 2);
					clientJars.computeIfAbsent(parts[0], k -> new ArrayList<>()).add(Path.of(parts[1]).toAbsolutePath());
				}
				default -> {
					System.out.println("Unknown option " + args[i] + ". See README.md.");
					System.exit(2);
				}
			}
		}
		if (clientJars.isEmpty()) findClientJars();
		String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
		Path out = HERE.resolve("results").resolve(stamp);
		if (!check) Files.createDirectories(out);
		Map<String, Object> report = new LinkedHashMap<>();
		report.put("date", stamp);
		report.put("computer", computer());
		report.put("rounds", rounds);
		report.put("renderDistance", renderDistance);
		report.put("size", String.join("x", size));
		report.put("notes", notes);
		if (os().equals("windows")) {
			FullSpeed.ask(ProcessHandle.current().pid());
			report.put("fullSpeed", FullSpeed.problem == null ? "yes" : FullSpeed.problem);
			System.out.println("Full speed from Windows: " + report.get("fullSpeed"));
			if (check && FullSpeed.problem != null) System.exit(1);
		}
		List<Object> runs = new ArrayList<>();
		report.put("runs", runs);

		for (String id : versions) {
			Version version = VERSIONS.stream().filter(v -> v.id.equals(id)).findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Unknown version " + id));
			Game game = new Game(version);
			List<String> names = new ArrayList<>(List.of("normal", "sodium"));
			if (version.vulkanMod != null) names.add("vulkanmod");
			names.add("fabulously-optimized");
			if (clientJars.containsKey(id)) names.addAll(List.of("mods", "client"));
			if (clientJars.containsKey(id) && version.vulkanMod != null) names.add("client-vulkanmod");
			if (setups != null) names.retainAll(setups);
			if (check) {
				for (String setup : names) game.mods(setup);
				if (names.contains("fabulously-optimized")) download(version.fabulouslyOptimized);
				System.out.println(id + " is ready: " + names + ", Java says " + command(game.java.toString().replace("javaw", "java"), "-version"));
				continue;
			}
			if (longPlay > 0) {
				for (String setup : names) {
					Map<String, Object> run = new LinkedHashMap<>();
					run.put("version", id);
					run.put("setup", setup);
					run.putAll(game.run(setup, FIRST_SEED, Press.RIGHT_AWAY, false, out.resolve(id + "-" + setup + "-long")));
					runs.add(run);
					Files.writeString(out.resolve("results.json"), Json.write(report, 0) + "\n");
				}
				continue;
			}
			// A first launch fills caches (shaders, fonts), so it is slower. Everyone gets one that does not count. The world of the very first
			// one is in everyone's list of worlds from then on. With an empty list, the game would go straight on to the Create World screen.
			boolean noOldWorld = !Files.exists(cache.resolve("game/" + id + "-old-world"));
			for (String setup : skipFirst ? names.subList(0, noOldWorld ? 1 : 0) : names) game.run(setup, FIRST_SEED, Press.RIGHT_AWAY, true, out.resolve(id + "-" + setup + "-first"));
			for (int round = 1; round <= rounds; round++) {
				// Rotate the order, so a computer that heats up or gets busy does not always hurt the same setup.
				String seed = SEEDS.get((round - 1) % SEEDS.size());
				List<String> order = new ArrayList<>(names);
				Collections.rotate(order, round - 1);
				for (Press press : Press.values()) {
					for (String setup : order) {
						boolean shortRun = loadOnly || press != Press.AFTER_5_S;
						Map<String, Object> run = new LinkedHashMap<>();
						run.put("version", id);
						run.put("setup", setup);
						run.put("round", round);
						run.put("press", press.name());
						run.putAll(game.run(setup, seed, press, shortRun, out.resolve(id + "-" + setup + "-round" + round + "-" + press.file)));
						runs.add(run);
						Files.writeString(out.resolve("results.json"), Json.write(report, 0) + "\n");
					}
				}
			}
		}
		if (check) return;
		String text = longPlay > 0 ? LongPlayReport.markdown(report) : Report.markdown(report);
		Files.writeString(out.resolve("results.md"), text);
		System.out.println("\n" + text + "\nSaved in " + out);
	}

	/** Uses the jars in the "client" folder. Their names end in the Minecraft version, such as +mc1.21.11.jar. */
	static void findClientJars() throws IOException {
		if (!Files.isDirectory(HERE.resolve("client"))) return;
		try (Stream<Path> files = Files.list(HERE.resolve("client"))) {
			for (Path file : files.sorted().toList()) {
				for (Version version : VERSIONS) {
					if (file.toString().endsWith("mc" + version.id + ".jar")) clientJars.computeIfAbsent(version.id, k -> new ArrayList<>()).add(file);
				}
			}
		}
	}

	static Map<String, Object> computer() {
		Map<String, Object> info = new LinkedHashMap<>();
		info.put("system", System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
		String cpu = switch (os()) {
			case "windows" -> command("powershell", "-NoProfile", "-Command", "(Get-CimInstance Win32_Processor).Name");
			case "osx" -> command("sysctl", "-n", "machdep.cpu.brand_string");
			default -> command("sh", "-c", "grep -m1 'model name' /proc/cpuinfo | cut -d: -f2");
		};
		info.put("processor", cpu);
		info.put("threads", Runtime.getRuntime().availableProcessors());
		if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean bean) {
			info.put("memoryGb", Math.round(bean.getTotalMemorySize() / 1073741824.0));
		}
		return info;
	}

	static String command(String... command) {
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
			String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
			return process.waitFor() == 0 ? text : "unknown";
		} catch (IOException | InterruptedException e) {
			return "unknown";
		}
	}

	static String os() {
		String name = System.getProperty("os.name").toLowerCase(Locale.ROOT);
		return name.contains("win") ? "windows" : name.contains("mac") ? "osx" : "linux";
	}

	static boolean arm() {
		return System.getProperty("os.arch").equals("aarch64");
	}

	/** One Minecraft version, downloaded from Mojang and Fabric, ready to start. */
	static class Game {
		final Version version;
		final Map<String, Object> json;
		final List<Path> libraries = new ArrayList<>();
		final Path java;
		final Path benchmarkMod;
		final List<String> fabricJvm;
		final String mainClass;

		Game(Version version) throws Exception {
			this.version = version;
			System.out.println("Getting Minecraft " + version.id + " ready...");
			Map<String, Object> entry = objects(Json.parse(Files.readString(download(MANIFEST, null, cache.resolve("manifest.json")))), "versions")
					.stream().filter(v -> v.get("id").equals(version.id)).findFirst().orElseThrow();
			json = Json.parse(Files.readString(download(entry, cache.resolve("versions/" + version.id + ".json"))));
			List<Callable<Path>> jobs = new ArrayList<>();

			String fabricUrl = "https://meta.fabricmc.net/v2/versions/loader/" + version.id + "/" + FABRIC_LOADER + "/profile/json";
			Map<String, Object> fabric = Json.parse(Files.readString(download(fabricUrl, null, cache.resolve("versions/fabric-" + version.id + ".json"))));
			mainClass = (String) fabric.get("mainClass");
			fabricJvm = arguments(object(fabric, "arguments"), "jvm");
			Set<String> fabricNames = new HashSet<>();
			for (Map<String, Object> library : objects(fabric, "libraries")) {
				String[] name = ((String) library.get("name")).split(":");
				fabricNames.add(name[0] + ":" + name[1]);
				String path = name[0].replace('.', '/') + "/" + name[1] + "/" + name[2] + "/" + name[1] + "-" + name[2] + ".jar";
				Path file = cache.resolve("libraries/" + path);
				libraries.add(file);
				jobs.add(() -> download(library.get("url") + path, (String) library.get("sha1"), file));
			}
			for (Map<String, Object> library : objects(json, "libraries")) {
				String[] name = ((String) library.get("name")).split(":");
				if (!allowed(library) || fabricNames.contains(name[0] + ":" + name[1])) continue;
				Map<String, Object> artifact = object(object(library, "downloads"), "artifact");
				Path file = cache.resolve("libraries/" + artifact.get("path"));
				libraries.add(file);
				jobs.add(() -> download(artifact, file));
			}
			Path client = cache.resolve("versions/" + version.id + ".jar");
			libraries.add(client);
			jobs.add(() -> download(object(object(json, "downloads"), "client"), client));

			Map<String, Object> assetIndex = object(json, "assetIndex");
			Path index = download(assetIndex, cache.resolve("assets/indexes/" + assetIndex.get("id") + ".json"));
			for (Object asset : object(Json.parse(Files.readString(index)), "objects").values()) {
				String hash = (String) Json.map(asset).get("hash");
				String path = hash.substring(0, 2) + "/" + hash;
				jobs.add(() -> download("https://resources.download.minecraft.net/" + path, hash, cache.resolve("assets/objects/" + path)));
			}
			String component = (String) object(json, "javaVersion").get("component");
			Path runtime = cache.resolve("java/" + component);
			for (Map.Entry<String, Object> file : runtimeFiles(component).entrySet()) {
				Map<String, Object> value = Json.map(file.getValue());
				Path target = runtime.resolve(file.getKey());
				if (value.get("type").equals("directory")) Files.createDirectories(target);
				if (value.get("type").equals("link") && !Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
					Files.createDirectories(target.getParent());
					Files.createSymbolicLink(target, Path.of((String) value.get("target")));
				}
				if (value.get("type").equals("file")) jobs.add(() -> {
					Path done = download(object(object(value, "downloads"), "raw"), target);
					if (Boolean.TRUE.equals(value.get("executable"))) done.toFile().setExecutable(true);
					return done;
				});
			}
			java = runtime.resolve(switch (os()) {
				case "windows" -> "bin/javaw.exe";
				case "osx" -> "jre.bundle/Contents/Home/bin/java";
				default -> "bin/java";
			});
			try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
				for (Future<Path> job : pool.invokeAll(jobs)) job.get();
			}
			benchmarkMod = benchmarkMod();
		}

		Path benchmarkMod() throws IOException {
			String name = "benchmark-" + version.modProject + "-1.6.0.jar";
			for (Path place : List.of(HERE.resolve("mods"), HERE.resolve("mod/" + version.modProject + "/build/libs"))) {
				if (Files.exists(place.resolve(name))) return place.resolve(name);
			}
			throw new FileNotFoundException(name + " is missing. Build it with Java 25: cd mod, then gradlew build");
		}

		Map<String, Object> runtimeFiles(String component) throws Exception {
			String platform = switch (os()) {
				case "windows" -> arm() ? "windows-arm64" : "windows-x64";
				case "osx" -> arm() ? "mac-os-arm64" : "mac-os";
				default -> "linux";
			};
			Map<String, Object> all = Json.parse(Files.readString(download(RUNTIMES, null, cache.resolve("java/all.json"))));
			Map<String, Object> manifest = object(objects(object(all, platform), component).getFirst(), "manifest");
			return object(Json.parse(Files.readString(download(manifest, cache.resolve("java/" + component + ".json")))), "files");
		}

		List<Path> mods(String setup) throws Exception {
			List<Path> mods = new ArrayList<>(List.of(benchmarkMod));
			if (List.of("sodium", "mods", "client").contains(setup)) mods.add(download(version.sodium));
			if (setup.endsWith("vulkanmod")) mods.add(download(version.vulkanMod));
			if (setup.equals("mods") || setup.startsWith("client")) {
				mods.add(download(version.fabricApi));
				for (Pinned mod : version.bundled) mods.add(download(mod));
			}
			if (setup.startsWith("client")) mods.addAll(clientJars.get(version.id));
			return mods;
		}

		/**
		 * Unpacks Fabulously Optimized as its authors ship it, with every mod, mod setting and resource pack. Returns the only
		 * line of its Minecraft settings that is kept, the resource packs. Its video settings, such as a render distance of 8,
		 * would make the picture simpler than in the other setups.
		 */
		List<String> installPack(Path dir) throws Exception {
			String packOptions = "";
			try (ZipFile zip = new ZipFile(download(version.fabulouslyOptimized).toFile())) {
				Map<String, Object> index = Json.parse(new String(zip.getInputStream(zip.getEntry("modrinth.index.json")).readAllBytes(), StandardCharsets.UTF_8));
				for (Map<String, Object> file : objects(index, "files")) {
					if (file.containsKey("env") && "unsupported".equals(object(file, "env").get("client"))) continue;
					String hash = (String) object(file, "hashes").get("sha512");
					Path target = inside(dir, (String) file.get("path"));
					Files.createDirectories(target.getParent());
					// Kept under its checksum, because two packs can use one file name for different files.
					Files.copy(download((String) ((List<?>) file.get("downloads")).getFirst(), hash, cache.resolve("packs/" + hash)), target);
				}
				for (ZipEntry entry : Collections.list(zip.entries())) {
					if (entry.isDirectory() || !entry.getName().startsWith("overrides/") && !entry.getName().startsWith("client-overrides/")) continue;
					byte[] bytes = zip.getInputStream(entry).readAllBytes();
					Path target = inside(dir, entry.getName().substring(entry.getName().indexOf('/') + 1));
					if (target.endsWith("options.txt")) packOptions = new String(bytes, StandardCharsets.UTF_8);
					Files.createDirectories(target.getParent());
					Files.write(target, bytes);
				}
			}
			return packOptions.lines().filter(line -> line.startsWith("resourcePacks:")).toList();
		}

		static Path inside(Path dir, String name) throws IOException {
			Path target = dir.resolve(name).normalize();
			if (!target.startsWith(dir)) throw new IOException("Unsafe path in the pack: " + name);
			return target;
		}

		Map<String, Object> run(String setup, String seed, Press press, boolean shortRun, Path result) throws Exception {
			System.out.println(LocalTime.now().withNano(0) + "  " + version.id + "  " + setup + "  " + result.getFileName());
			Path dir = cache.resolve("game/" + version.id + "-" + setup);
			boolean ours = setup.equals("mods") || setup.startsWith("client");
			// Everyone opens the same saved world, because it takes longer or shorter depending on where the player is in it.
			Path oldWorld = cache.resolve("game/" + version.id + "-old-world");
			delete(dir.resolve("saves"));
			if (Files.exists(oldWorld)) copy(oldWorld, dir.resolve("saves/Old world"));
			delete(dir.resolve("mods"));
			delete(dir.resolve("config"));
			delete(dir.resolve("screenshots"));
			Files.createDirectories(dir.resolve("mods"));
			delete(dir.resolve("resourcepacks"));
			for (Path mod : mods(setup)) Files.copy(mod, dir.resolve("mods").resolve(mod.getFileName()));
			if (ours) {
				// The one mod setting our install packs change.
				Files.createDirectories(dir.resolve("config"));
				Files.writeString(dir.resolve("config/entityculling.json"), "{\"configVersion\": 9, \"tickCulling\": false}");
			}
			// The same settings every time. Anything not listed is Minecraft's own default.
			List<String> options = new ArrayList<>(List.of("renderDistance:" + renderDistance, "simulationDistance:" + Math.min(renderDistance, 12),
					"maxFps:260", "enableVsync:false", "fullscreen:false", "pauseOnLostFocus:false", "inactivityFpsLimit:\"minimized\"",
					"onboardAccessibility:false", "narrator:0", "tutorialStep:none", "soundCategory_master:0.0"));
			if (setup.equals("fabulously-optimized")) options.addAll(installPack(dir));
			Files.write(dir.resolve("options.txt"), options);

			Path natives = Files.createDirectories(dir.resolve("natives"));
			Map<String, String> values = new HashMap<>();
			values.put("natives_directory", natives.toString());
			values.put("launcher_name", "client-benchmark");
			values.put("launcher_version", "1");
			values.put("classpath", libraries.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator)));
			values.put("auth_player_name", "Benchmark");
			values.put("version_name", version.id);
			values.put("game_directory", dir.toString());
			values.put("assets_root", cache.resolve("assets").toString());
			values.put("assets_index_name", (String) object(json, "assetIndex").get("id"));
			values.put("auth_uuid", "00000000000000000000000000000000");
			values.put("auth_access_token", "0");
			values.put("clientid", "0");
			values.put("auth_xuid", "0");
			values.put("version_type", "release");

			Map<String, Object> arguments = object(json, "arguments");
			List<String> command = new ArrayList<>(List.of(java.toString()));
			List<String> jvm = version.defaultJvm == null ? arguments(arguments, "default-user-jvm") : ours && !sameJava ? PACK_JVM : version.defaultJvm;
			command.addAll(jvm);
			command.addAll(extraJvm);
			command.addAll(fabricJvm);
			// Our client asks about video settings on its first start. Skipping that keeps the same settings as every other setup.
			if (setup.startsWith("client")) command.add("-Dpneumono.askToTune=false");
			command.add("-Dbenchmark.out=" + result + ".json");
			command.add("-Dbenchmark.seed=" + seed);
			command.add("-Dbenchmark.createWait=" + press.wait);
			command.add("-Dbenchmark.changeSeed=" + press.changeSeed);
			command.add("-Dbenchmark.openSaved=" + (press == Press.SAVED_WORLD));
			command.add("-Dbenchmark.loadOnly=" + shortRun);
			command.add("-Dbenchmark.longPlay=" + longPlay);
			command.addAll(arguments(arguments, "jvm"));
			command.add(mainClass);
			command.addAll(arguments(arguments, "game"));
			command.addAll(List.of("--width", size[0], "--height", size[1]));
			command.replaceAll(text -> {
				for (Map.Entry<String, String> value : values.entrySet()) text = text.replace("${" + value.getKey() + "}", value.getValue());
				return text;
			});
			ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true)
					.redirectOutput(Path.of(result + ".log").toFile());
			builder.environment().remove("JAVA_TOOL_OPTIONS");
			builder.environment().remove("_JAVA_OPTIONS");
			Process process = builder.start();
			Thread stop = new Thread(process::destroyForcibly);
			Runtime.getRuntime().addShutdownHook(stop);
			long end = System.nanoTime() + TimeUnit.MINUTES.toNanos(longPlay > 0 ? 10 + 8L * longPlay : 12);
			boolean ended;
			do {
				// Again and again, because a game can also ask for itself and take that back.
				if (os().equals("windows") && process.isAlive()) FullSpeed.ask(process.pid());
				ended = process.waitFor(5, TimeUnit.SECONDS);
			} while (!ended && System.nanoTime() < end);
			if (!ended) process.destroyForcibly().waitFor();
			Runtime.getRuntime().removeShutdownHook(stop);
			if (!Files.exists(oldWorld) && Files.exists(dir.resolve("saves/Benchmark"))) Files.move(dir.resolve("saves/Benchmark"), oldWorld);
			try (Stream<Path> pictures = Files.exists(dir.resolve("screenshots")) ? Files.list(dir.resolve("screenshots")) : Stream.empty()) {
				// The names are times, so the busy scene comes second.
				List<Path> sorted = pictures.sorted().toList();
				for (int i = 0; i < sorted.size(); i++) {
					Files.copy(sorted.get(i), Path.of(result + (i == 0 ? "" : "-" + (i + 1)) + ".png"), StandardCopyOption.REPLACE_EXISTING);
				}
			}
			Path saved = Path.of(result + ".json");
			if (!Files.exists(saved)) {
				System.out.println("  FAILED, see " + result + ".log");
				return new LinkedHashMap<>(Map.of("error", ended ? "The game closed early" : "The game took too long"));
			}
			Map<String, Object> run = Json.parse(Files.readString(saved));
			if (run.containsKey("error")) System.out.println("  FAILED: " + run.get("error"));
			run.put("javaOptions", String.join(" ", jvm));
			return run;
		}
	}

	/**
	 * Windows can put a program whose window is not in front on the slow cores of the processor. Whether the game comes to the front
	 * is luck, so this asks Windows not to save power with it, the same for every setup. It ends with the game and needs no admin rights.
	 */
	static class FullSpeed {
		private static final int SET_INFORMATION = 0x0200, POWER_THROTTLING = 4, VERSION = 1, EXECUTION_SPEED = 1;
		/** Why it did not work, or null. */
		static String problem;

		static void ask(long pid) {
			try (Arena arena = Arena.ofConfined()) {
				SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32", arena);
				MemorySegment process = (MemorySegment) call(kernel, "OpenProcess", FunctionDescriptor.of(ValueLayout.ADDRESS,
						ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)).invoke(SET_INFORMATION, 0, (int) pid);
				// The game can end at any moment.
				if (process.address() == 0) {
					if (ProcessHandle.of(pid).isPresent()) problem = "no, OpenProcess failed";
					return;
				}
				MemorySegment state = arena.allocate(ValueLayout.JAVA_INT, 3);
				state.setAtIndex(ValueLayout.JAVA_INT, 0, VERSION);
				state.setAtIndex(ValueLayout.JAVA_INT, 1, EXECUTION_SPEED);
				state.setAtIndex(ValueLayout.JAVA_INT, 2, 0);
				int done = (int) call(kernel, "SetProcessInformation", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
						ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)).invoke(process, POWER_THROTTLING, state, (int) state.byteSize());
				if (done == 0 && ProcessHandle.of(pid).isPresent()) problem = "no, SetProcessInformation failed";
				int closed = (int) call(kernel, "CloseHandle", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)).invoke(process);
			} catch (Throwable e) {
				problem = "no, " + e;
			}
		}

		private static MethodHandle call(SymbolLookup library, String name, FunctionDescriptor type) {
			return Linker.nativeLinker().downcallHandle(library.find(name).orElseThrow(), type);
		}
	}

	/** Launcher arguments that apply on this computer. */
	static List<String> arguments(Map<String, Object> arguments, String key) {
		List<String> result = new ArrayList<>();
		for (Object argument : (List<?>) arguments.getOrDefault(key, List.of())) {
			if (argument instanceof String text) {
				result.add(text);
				continue;
			}
			Map<String, Object> conditional = Json.map(argument);
			if (!allowed(conditional)) continue;
			if (conditional.get("value") instanceof List<?> list) list.forEach(value -> result.add((String) value));
			else result.add((String) conditional.get("value"));
		}
		return result;
	}

	static boolean allowed(Map<String, Object> thing) {
		if (!thing.containsKey("rules")) return true;
		boolean allowed = false;
		for (Map<String, Object> rule : objects(thing, "rules")) {
			if (rule.containsKey("features")) continue;
			Map<String, Object> system = rule.containsKey("os") ? object(rule, "os") : Map.of();
			if (system.containsKey("name") && !system.get("name").equals(os())) continue;
			if (system.containsKey("arch") && !system.get("arch").equals(arm() ? "arm64" : "x86_64")) continue;
			// Only used to tell Windows 10 and newer from older Windows, which this benchmark does not support.
			if (system.containsKey("versionRange") && !object(system, "versionRange").containsKey("min")) continue;
			allowed = rule.get("action").equals("allow");
		}
		return allowed;
	}

	static Map<String, Object> object(Map<String, Object> parent, String key) {
		return Json.map(parent.get(key));
	}

	static List<Map<String, Object>> objects(Map<String, Object> parent, String key) {
		return ((List<?>) parent.get(key)).stream().map(Json::map).toList();
	}

	static Path download(Map<String, Object> file, Path target) throws Exception {
		return download((String) file.get("url"), (String) file.get("sha1"), target);
	}

	static Path download(Pinned file) throws Exception {
		String name = URLDecoder.decode(file.url.substring(file.url.lastIndexOf('/') + 1), StandardCharsets.UTF_8);
		return download(file.url, file.sha512, cache.resolve("mods/" + name));
	}

	/** Downloads once and checks the SHA-1 or SHA-512, whichever length fits. */
	static Path download(String url, String hash, Path target) throws Exception {
		if (Files.exists(target)) return target;
		Files.createDirectories(target.getParent());
		Exception problem = null;
		for (int attempt = 1; attempt <= 4; attempt++) {
			try {
				HttpResponse<byte[]> response = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(5)).build(),
						HttpResponse.BodyHandlers.ofByteArray());
				if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode() + " for " + url);
				if (hash != null) {
					byte[] digest = MessageDigest.getInstance(hash.length() == 40 ? "SHA-1" : "SHA-512").digest(response.body());
					if (!HexFormat.of().formatHex(digest).equals(hash)) throw new IOException("Wrong checksum for " + url);
				}
				Path part = Files.createTempFile(target.getParent(), "download", ".part");
				Files.write(part, response.body());
				Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
				return target;
			} catch (IOException e) {
				problem = e;
				Thread.sleep(1000L * attempt);
			}
		}
		throw problem;
	}

	static void copy(Path from, Path to) throws IOException {
		try (Stream<Path> files = Files.walk(from)) {
			for (Path file : files.toList()) {
				Path target = to.resolve(from.relativize(file));
				if (Files.isDirectory(file)) Files.createDirectories(target);
				else Files.copy(file, target);
			}
		}
	}

	static void delete(Path path) throws IOException {
		if (!Files.exists(path)) return;
		try (Stream<Path> files = Files.walk(path)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
		}
	}

	/** One table per version: what each round of the long play test left behind, early in the session and at its end. */
	static class LongPlayReport {
		record Row(String label, int digits, String... path) {}

		static final List<Row> ROWS = List.of(
				new Row("Memory in use after leaving the world (MB)", 0, "liveMemoryMb"),
				new Row("Memory the whole game takes (MB)", 0, "processMemoryMb"),
				new Row("Old worlds never let go", 0, "stillThere", "client worlds"),
				new Row("Old servers never let go", 0, "stillThere", "servers"),
				new Row("Old players never let go", 0, "stillThere", "players"),
				new Row("Old screens never let go", 0, "stillThere", "screens"),
				new Row("Threads", 0, "threads"),
				new Row("Open the same saved world (s)", 1, "openWorldSeconds"),
				new Row("Same view: middle frame (ms)", 1, "look", "medianFrameMs"),
				new Row("Same view: 1% low FPS", 1, "look", "onePercentLowFps"),
				new Row("Same view: garbage collector (ms)", 0, "look", "garbageCollectorMs"),
				new Row("Flying over new land: 1% low FPS", 1, "fly", "onePercentLowFps"));

		static String markdown(Map<String, Object> report) {
			StringBuilder text = new StringBuilder("# Long play results\n\nEvery round opens the same saved world, every screen and many window sizes, then flies over"
					+ " new land, dies three times and visits the Nether and the End. Each cell compares the middle value of rounds 2 to 5"
					+ " with that of the last 4 rounds. A value that keeps growing means something is never given back.\n");
			List<Map<String, Object>> runs = objects(report, "runs");
			for (String version : runs.stream().map(r -> (String) r.get("version")).distinct().toList()) {
				List<Map<String, Object>> mine = runs.stream().filter(r -> version.equals(r.get("version"))).toList();
				text.append("\n## Minecraft ").append(version).append("\n\n| |");
				for (Map<String, Object> run : mine) text.append(' ').append(Report.NAMES.get(run.get("setup"))).append(" |");
				text.append("\n|---|").append("---|".repeat(mine.size())).append("\n| Rounds played |");
				for (Map<String, Object> run : mine) {
					text.append(' ').append(rounds(run).size()).append(run.containsKey("error") ? ", then: " + run.get("error") : "").append(" |");
				}
				text.append('\n');
				for (Row row : ROWS) {
					text.append("| ").append(row.label).append(" |");
					for (Map<String, Object> run : mine) text.append(' ').append(cell(rounds(run), row)).append(" |");
					text.append('\n');
				}
			}
			return text.toString();
		}

		static List<Map<String, Object>> rounds(Map<String, Object> run) {
			return run.containsKey("longPlay") ? objects(run, "longPlay") : List.of();
		}

		static String cell(List<Map<String, Object>> rounds, Row row) {
			if (rounds.size() < 2) return "";
			String early = middle(rounds.subList(1, Math.min(5, rounds.size())), row);
			return early + " to " + middle(rounds.subList(Math.max(1, rounds.size() - 4), rounds.size()), row);
		}

		static String middle(List<Map<String, Object>> rounds, Row row) {
			double[] values = rounds.stream().map(round -> {
				Object value = round;
				for (String key : row.path) value = value == null ? null : Json.map(value).get(key);
				return value;
			}).filter(Objects::nonNull).mapToDouble(value -> ((Number) value).doubleValue()).sorted().toArray();
			if (values.length == 0) return "?";
			return String.format(Locale.ROOT, "%." + row.digits + "f", (values[(values.length - 1) / 2] + values[values.length / 2]) / 2);
		}
	}

	/** Turns the raw runs into tables of middle values, with the lowest and highest next to them. */
	static class Report {
		/** Without a press, the row uses every launch. */
		record Row(String label, Press press, int digits, String... path) {}

		static final List<Row> ROWS = List.of(
				new Row("Start the game (s)", null, 1, "startupSeconds"),
				new Row("Open the Create World screen (s)", null, 2, "createScreenSeconds"),
				new Row("New world, Create pressed right away (s)", Press.RIGHT_AWAY, 2, "worldPlayableSeconds"),
				new Row("New world, after 5 s on the Create screen (s)", Press.AFTER_5_S, 2, "worldPlayableSeconds"),
				new Row("New world, after 5 s, but the seed changed right before Create (s)", Press.SEED_CHANGED, 2, "worldPlayableSeconds"),
				new Row("Saved world, opened from the list (s)", Press.SAVED_WORLD, 2, "worldPlayableSeconds"),
				new Row("Chunks loaded when you can move, right away", Press.RIGHT_AWAY, 0, "chunksWhenPlayable"),
				new Row("Chunks loaded when you can move, after 5 s", Press.AFTER_5_S, 0, "chunksWhenPlayable"),
				new Row("Chunks loaded when you can move, seed changed", Press.SEED_CHANGED, 0, "chunksWhenPlayable"),
				new Row("Chunks loaded when you can move, saved world", Press.SAVED_WORLD, 0, "chunksWhenPlayable"),
				new Row("New world until the whole view is drawn, right away (s)", Press.RIGHT_AWAY, 1, "worldFullViewSeconds"),
				new Row("New world until the whole view is drawn, after 5 s (s)", Press.AFTER_5_S, 1, "worldFullViewSeconds"),
				new Row("New world until the whole view is drawn, seed changed (s)", Press.SEED_CHANGED, 1, "worldFullViewSeconds"),
				new Row("Saved world until the whole view is drawn (s)", Press.SAVED_WORLD, 1, "worldFullViewSeconds"),
				new Row("Looking around: average FPS", Press.AFTER_5_S, 1, "look", "averageFps"),
				new Row("Looking around: 1% low FPS", Press.AFTER_5_S, 1, "look", "onePercentLowFps"),
				new Row("Looking around: stutters per minute", Press.AFTER_5_S, 1, "look", "stuttersPerMinute"),
				new Row("Flying over new land: average FPS", Press.AFTER_5_S, 1, "fly", "averageFps"),
				new Row("Flying over new land: 1% low FPS", Press.AFTER_5_S, 1, "fly", "onePercentLowFps"),
				new Row("Flying over new land: stutters per minute", Press.AFTER_5_S, 1, "fly", "stuttersPerMinute"),
				new Row("Flying over new land: view loaded (%)", Press.AFTER_5_S, 0, "fly", "averageChunksLoadedPercent"),
				new Row("Busy scene: average FPS", Press.AFTER_5_S, 1, "busy", "averageFps"),
				new Row("Busy scene: 1% low FPS", Press.AFTER_5_S, 1, "busy", "onePercentLowFps"),
				new Row("Busy scene: stutters per minute", Press.AFTER_5_S, 1, "busy", "stuttersPerMinute"),
				new Row("Busy scene: animals, items and armor there (%)", Press.AFTER_5_S, 0, "busyEntitiesPercent"),
				new Row("Memory in use after cleanup (MB)", Press.AFTER_5_S, 0, "liveMemoryMb"),
				new Row("Memory the whole game takes (MB)", Press.AFTER_5_S, 0, "processMemoryMb"));
		static final Map<String, String> NAMES = Map.of("normal", "Normal Minecraft", "sodium", "Normal + Sodium",
				"vulkanmod", "Normal + VulkanMod", "fabulously-optimized", "Fabulously Optimized", "mods", "Our client's mods without ours", "client", "Our client", "client-vulkanmod", "Our client on VulkanMod");

		static String markdown(Map<String, Object> report) {
			StringBuilder text = new StringBuilder("# Benchmark results\n\n");
			Map<String, Object> computer = object(report, "computer");
			List<Map<String, Object>> runs = objects(report, "runs");
			text.append("- Computer: ").append(computer.get("processor")).append(", ").append(computer.get("threads")).append(" threads, ")
					.append(number(computer.get("memoryGb"), 0)).append(" GB memory, ").append(computer.get("system")).append('\n');
			text.append("- Graphics: ").append(runs.stream().map(r -> r.get("graphics")).filter(Objects::nonNull).map(Object::toString)
					.distinct().collect(Collectors.joining(" / "))).append('\n');
			text.append("- ").append(number(report.get("rounds"), 0)).append(" counted rounds per setup, a different world each round, render distance ")
					.append(number(report.get("renderDistance"), 0)).append(", ").append(report.get("size")).append(" window, no FPS limit, no VSync\n");
			for (Object note : (List<?>) report.get("notes")) text.append("- ").append(note).append('\n');
			if (report.containsKey("fullSpeed")) {
				text.append("- Every setup asked Windows for full speed: ").append(FullSpeed.problem == null ? "yes" : FullSpeed.problem).append('\n');
			}
			if (runs.stream().map(r -> r.get("version") + " " + r.get("javaOptions")).filter(o -> !o.endsWith("null")).distinct().count()
					> runs.stream().map(r -> r.get("version")).distinct().count()) {
				text.append("- Java options on 1.21.11: ours are the ones from our packs, the others get the official launcher's. The memory limit is the same.\n");
			}
			text.append("\nEach cell is the middle value of the rounds, then (lowest to highest). The percentage compares with normal"
					+ " Minecraft on the same world, and is the middle one of the rounds.\n");
			for (String version : runs.stream().map(r -> (String) r.get("version")).distinct().toList()) {
				List<Map<String, Object>> mine = runs.stream().filter(r -> version.equals(r.get("version"))).toList();
				List<String> setups = Stream.of("normal", "sodium", "vulkanmod", "fabulously-optimized", "mods", "client", "client-vulkanmod").filter(s -> mine.stream().anyMatch(r -> s.equals(r.get("setup")))).toList();
				text.append("\n## Minecraft ").append(version).append("\n\n| |");
				setups.forEach(s -> text.append(' ').append(NAMES.get(s)).append(" |"));
				text.append("\n|---|").append("---|".repeat(setups.size())).append('\n');
				for (Row row : ROWS) {
					List<String> cells = setups.stream().map(s -> cell(row, mine, s)).toList();
					if (cells.stream().allMatch(String::isEmpty)) continue;
					text.append("| ").append(row.label).append(" | ").append(String.join(" | ", cells)).append(" |\n");
				}
				if (setups.stream().anyMatch(setup -> setup.startsWith("client"))) text.append("\nOur client already starts making the world while you are still in the menus.")
						.append(" So its times are the wait after pressing Create, not the time that making the world takes.")
						.append(" With the seed changed right before the press, it has to start over.\n");
				long unfocused = mine.stream().filter(r -> Stream.of("look", "fly", "busy").anyMatch(p -> r.containsKey(p)
						&& ((Number) object(r, p).get("windowActivePercent")).doubleValue() < 99)).count();
				if (unfocused > 0) text.append("\nThe game was not the active window in ").append(unfocused)
						.append(" launches. Some setups slow down on purpose then, so do not trust the FPS rows.\n");
				long failed = mine.stream().filter(r -> r.containsKey("error")).count();
				if (failed > 0) text.append("\n").append(failed).append(" of ").append(mine.size()).append(" launches failed and are left out.\n");
			}
			return text.toString();
		}

		/** The value in each round, for the launches that worked. */
		static SortedMap<Double, Double> values(Row row, List<Map<String, Object>> runs, String setup) {
			SortedMap<Double, Double> values = new TreeMap<>();
			for (Map<String, Object> run : runs) {
				if (run.containsKey("error") || !setup.equals(run.get("setup"))) continue;
				Press press = Press.valueOf((String) run.get("press"));
				if (row.press != null && row.press != press) continue;
				Object value = run;
				for (String key : row.path) value = value == null ? null : Json.map(value).get(key);
				// Rows that use every launch of a round need a key for each.
				if (value != null) values.put(((Number) run.get("round")).intValue() + press.ordinal() / 10.0, ((Number) value).doubleValue());
			}
			return values;
		}

		static double middle(Collection<Double> values) {
			List<Double> sorted = values.stream().sorted().toList();
			int half = sorted.size() / 2;
			return sorted.size() % 2 == 1 ? sorted.get(half) : (sorted.get(half - 1) + sorted.get(half)) / 2;
		}

		static String cell(Row row, List<Map<String, Object>> runs, String setup) {
			SortedMap<Double, Double> values = values(row, runs, setup);
			if (values.isEmpty()) return "";
			String text = "**" + number(middle(values.values()), row.digits) + "** (" + number(Collections.min(values.values()), row.digits)
					+ " to " + number(Collections.max(values.values()), row.digits) + ")";
			SortedMap<Double, Double> normal = values(row, runs, "normal");
			List<Double> changes = values.keySet().stream().filter(k -> normal.getOrDefault(k, 0.0) != 0)
					.map(k -> 100 * (values.get(k) / normal.get(k) - 1)).toList();
			if (setup.equals("normal") || changes.isEmpty()) return text;
			long change = Math.round(middle(changes));
			return text + " " + (change == 0 ? "same" : String.format(Locale.ROOT, "%+d%%", change));
		}

		static String number(Object value, int digits) {
			return String.format(Locale.ROOT, "%." + digits + "f", ((Number) value).doubleValue());
		}
	}

	/** Just enough JSON to read Mojang's files without a library. */
	static class Json {
		private final String text;
		private int at;

		private Json(String text) {
			this.text = text;
		}

		static Map<String, Object> parse(String text) {
			return map(new Json(text).value());
		}

		@SuppressWarnings("unchecked")
		static Map<String, Object> map(Object value) {
			return (Map<String, Object>) value;
		}

		private char peek() {
			while (Character.isWhitespace(text.charAt(at))) at++;
			return text.charAt(at);
		}

		private Object value() {
			switch (peek()) {
				case '{' -> {
					Map<String, Object> map = new LinkedHashMap<>();
					at++;
					while (peek() != '}') {
						if (peek() == ',') at++;
						peek();
						String key = string();
						peek();
						at++;
						map.put(key, value());
					}
					at++;
					return map;
				}
				case '[' -> {
					List<Object> list = new ArrayList<>();
					at++;
					while (peek() != ']') {
						if (peek() == ',') at++;
						list.add(value());
					}
					at++;
					return list;
				}
				case '"' -> {
					return string();
				}
				default -> {
					int start = at;
					while (at < text.length() && ",]} \t\r\n".indexOf(text.charAt(at)) < 0) at++;
					String word = text.substring(start, at);
					return switch (word) {
						case "true" -> true;
						case "false" -> false;
						case "null" -> null;
						default -> Double.valueOf(word);
					};
				}
			}
		}

		private String string() {
			StringBuilder result = new StringBuilder();
			at++;
			while (text.charAt(at) != '"') {
				char c = text.charAt(at++);
				if (c != '\\') {
					result.append(c);
					continue;
				}
				c = text.charAt(at++);
				switch (c) {
					case 'n' -> result.append('\n');
					case 't' -> result.append('\t');
					case 'r' -> result.append('\r');
					case 'b' -> result.append('\b');
					case 'f' -> result.append('\f');
					case 'u' -> {
						result.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
						at += 4;
					}
					default -> result.append(c);
				}
			}
			at++;
			return result.toString();
		}

		static String write(Object value, int depth) {
			String line = "\n" + "\t".repeat(depth + 1);
			String end = "\n" + "\t".repeat(depth);
			if (value instanceof Map<?, ?> map) {
				if (map.isEmpty()) return "{}";
				return map.entrySet().stream().map(e -> line + quote(e.getKey().toString()) + ": " + write(e.getValue(), depth + 1))
						.collect(Collectors.joining(",", "{", end + "}"));
			}
			if (value instanceof List<?> list) {
				if (list.isEmpty()) return "[]";
				return list.stream().map(v -> line + write(v, depth + 1)).collect(Collectors.joining(",", "[", end + "]"));
			}
			if (value instanceof Double number && number == Math.rint(number) && Math.abs(number) < 1e15) return Long.toString(number.longValue());
			if (value instanceof String string) return quote(string);
			return String.valueOf(value);
		}

		private static String quote(String text) {
			return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
		}
	}
}
