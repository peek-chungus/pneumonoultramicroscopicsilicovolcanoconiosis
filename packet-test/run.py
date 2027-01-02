"""Plays one fixed set of actions in a real client and records its packets.

    python3 run.py --mc /path/to/mc-26.4.1 --packets packets.json --out vanilla.jsonl
    python3 run.py ... --launch client.json --out ours.jsonl

The client is driven through ordinary keyboard and mouse events on a virtual
screen, so the game itself needs no test code. The server is started here, on
this machine only. --launch takes {"main": class, "classpath": [jars],
"jvm": [args], "game": [args], "mods": [jars], "files": {path: json}} for a
modded client. setup.py writes these files. --server takes "main",
"classpath" and "mods", for a server with an anticheat.
"""
import argparse, ctypes, hashlib, http.server, io, json, math, os, pathlib, shutil, signal, struct, subprocess, tempfile, threading, time, uuid, zipfile
from fight import Player, fights
from recorder import BREAKS, Recorder, varint

ap = argparse.ArgumentParser()
ap.add_argument("--mc", required=True); ap.add_argument("--packets", required=True)
ap.add_argument("--out", required=True); ap.add_argument("--launch")
ap.add_argument("--server")
ap.add_argument("--only", nargs="*", help="run just these actions, for example --only idle to test joining")
ap.add_argument("--fps", type=int, default=60, help="frame rate limit of the game")
ap.add_argument("--size", default="480x270", help="window size; small is fast without a graphics card")
ap.add_argument("--freeze", nargs="*", type=int, default=[], metavar="MS", help="also stop the game this long while walking")
ap.add_argument("--ping", type=int, default=0, metavar="MS", help="how far away the server seems to be")
ap.add_argument("--bad-connection", action="store_true", help="with --ping: up to twice as far away by chance, and nothing gets through for a moment every few seconds")
ap.add_argument("--again", action="store_true", help="start the game and close it, then play in its second start. Ours keeps some of its work from the first one")
ap.add_argument("--wait", type=int, default=0, metavar="S", help="how long the server takes to answer at first, so that the game has settled before it joins")
ap.add_argument("--unfocused", action="store_true", help="also spend 30 seconds with the window in the background, being dropped from 6 blocks up every 5 seconds")
ap.add_argument("--toggle", action="store_true", help="also play with the sprint and sneak keys set to Toggle")
ap.add_argument("--always-sprint", action="store_true", help="play with the sprint key held down from before joining until the end. Ours does not press it, but has Always sprint on")
ap.add_argument("--more", action="store_true", help="also swim, climb, fly, ride, bridge, get hit, use a chest, visit the End and be moved to another server")
ap.add_argument("--rare", action="store_true", help="also ride a horse and a minecart, get blown and pushed around, climb, throw, sleep, die, write a sign and use the creative inventory")
ap.add_argument("--pack", action="store_true", help="the server has its own resource pack, which the player accepts while joining, and sends another one while they walk")
ap.add_argument("--crowd", action="store_true", help="also fight between dropped items, item displays, stained glass and thousands of particles")
ap.add_argument("--mobs", action="store_true", help="also use items on every kind of mob that thinks with a brain")
ap.add_argument("--duel", action="store_true", help="also fight a player-like target that runs around the player")
ap.add_argument("--foe", action="store_true", help="also fight a second player, with normal Minecraft on the cores of the other slot")
ap.add_argument("--zoom", action="store_true", help="also look around while holding C, set as our zoom key")
ap.add_argument("--break", dest="fault", choices=BREAKS, help="damage the packets on purpose, to test the checks")
ap.add_argument("--slot", type=int, default=0, help="separates parallel runs")
ap.add_argument("--shots", help="folder for screenshots")
a = ap.parse_args()

mc = pathlib.Path(a.mc).resolve(); java = str(mc / "jre/bin/java")
version = json.load(open(mc / "version.json")); vid = version["id"]
work = pathlib.Path(tempfile.mkdtemp(prefix=f"pt-{vid}-"))
game, srv = work / "game", work / "server"
srv.mkdir()
modded = json.load(open(a.server)) if a.server else None
port, front, display = 26000 + a.slot, 27000 + a.slot, f":{70 + a.slot}"
env = {k: v for k, v in os.environ.items() if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS")}
env["DISPLAY"] = display
# Drawing in software would starve the game's own ticks, so it gets one thread, and
# each parallel run gets its own pair of cores.
env["LP_NUM_THREADS"] = "1"
if a.slot and os.cpu_count() >= 2 * a.slot + 2:
    os.sched_setaffinity(0, {2 * a.slot, 2 * a.slot + 1})
elif os.cpu_count() >= 4:
    os.sched_setaffinity(0, {0, 1})
procs = []


def give_up(why):
    """Ends the run and shows how both logs end, because nobody can look into them on GitHub."""
    for log in sorted(work.glob("*.log")):
        print(f"--- the end of {log.name}:", *log.read_text(errors="replace").splitlines()[-12:], sep="\n")
    raise SystemExit(f"{why}; logs in {work}")


def wait(what, test, limit=180):   # enough for a slow machine that plays two games
    end = time.time() + limit
    while time.time() < end:
        if test(): return
        time.sleep(.1)
    give_up(f"timed out waiting for {what}")


def x(*args):
    subprocess.run(["xdotool", *map(str, args)], env=env, check=True)


def close_window():
    """Asks the game to stop, as the X of a window does. xdotool can only destroy the window, which looks like a crash."""
    x11 = ctypes.CDLL("libX11.so.6"); x11.XOpenDisplay.restype = ctypes.c_void_p
    screen = ctypes.c_void_p(x11.XOpenDisplay(display.encode()))
    window = int(subprocess.run(["xdotool", "getwindowfocus"], env=env, check=True, capture_output=True, text=True).stdout)
    protocols, delete = (x11.XInternAtom(screen, name, 0) for name in (b"WM_PROTOCOLS", b"WM_DELETE_WINDOW"))
    message = struct.pack("iLiPLLi5l", 33, 0, 1, 0, window, protocols, 32, delete, 0, 0, 0, 0)   # an XClientMessageEvent
    x11.XSendEvent(screen, ctypes.c_ulong(window), 0, ctypes.c_long(0), message.ljust(192, b"\0"))
    x11.XCloseDisplay(screen)

def resource_pack():
    """Offers a tiny resource pack for download on this machine. Returns where, and its checksum."""
    number = json.load(open(mc / "client-version.json"))["pack_version"]["resource_major"]
    data = io.BytesIO()
    with zipfile.ZipFile(data, "w") as z:
        z.writestr("pack.mcmeta", json.dumps({"pack": {"description": "Packet test", "pack_format": number, "min_format": number, "max_format": number}}))
        z.writestr("assets/minecraft/lang/en_us.json", json.dumps({"item.minecraft.wooden_sword": "Sword of the resource pack"}))
    data = data.getvalue()
    class Download(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200); self.send_header("Content-Length", str(len(data))); self.end_headers(); self.wfile.write(data)
        def log_message(self, *args): pass
    web = http.server.ThreadingHTTPServer(("127.0.0.1", 28000 + a.slot), Download)
    threading.Thread(target=web.serve_forever, daemon=True).start()
    return f"http://127.0.0.1:{28000 + a.slot}/pack.zip", hashlib.sha1(data).hexdigest()


pack, pack_hash = resource_pack() if a.pack else ("", "")
pack_setting = pack.replace(":", "\\:")
(srv / "eula.txt").write_text("eula=true\n")
(srv / "server.properties").write_text(f"""server-port={port}
server-ip=127.0.0.1
online-mode=false
white-list=false
enforce-secure-profile=false
network-compression-threshold=-1
level-type=minecraft\\:flat
level-seed=1
generate-structures=false
difficulty=peaceful
spawn-protection=0
view-distance=4
simulation-distance=4
accepts-transfers=true
require-resource-pack=true
resource-pack-id={uuid.UUID(int=1)}
resource-pack={pack_setting}
resource-pack-sha1={pack_hash}
""")
try:
    java_server = [java, "-Xmx2G", "-DMC_DEBUG_ENABLED", "-DMC_DEBUG_DEV_COMMANDS"]   # for its /debugconfig command
    cmd = [*java_server, "-jar", str(mc / "server.jar"), "nogui"]
    if modded:
        (srv / "mods").mkdir()
        for m in modded["mods"]: shutil.copy(m, srv / "mods")
        for name, value in modded.get("files", {}).items():
            (srv / name).parent.mkdir(parents=True, exist_ok=True); (srv / name).write_text(value)
        cmd = [*java_server, f"-Dfabric.gameJarPath={mc / 'server.jar'}", "-cp", ":".join(modded["classpath"]),
               modded["main"], "nogui"]
    log = open(work / "server.log", "w+")
    server = subprocess.Popen(cmd, cwd=srv, stdin=subprocess.PIPE, stdout=log, stderr=log, text=True, env=env)
    procs.append(server)
    say = lambda s: (server.stdin.write(s + "\n"), server.stdin.flush())
    slog = lambda: (work / "server.log").read_text(errors="replace")
    procs.append(subprocess.Popen(["Xvfb", display, "-screen", "0", "854x480x24", "+extension", "GLX"],
                                  stderr=subprocess.DEVNULL))
    wait("server", lambda: "Done (" in slog() or server.poll() is not None)
    if server.poll() is not None: give_up("server stopped")
    rec = Recorder(front, port, a.packets, a.fault, a.ping, a.wait, a.bad_connection)
    alert_times = []   # to the millisecond, which the server's log does not give
    target = []        # when and where the server put the target of --duel
    def watch():
        with open(work / "server.log", errors="replace") as f:
            part = ""
            while server.poll() is None:
                part += f.readline()
                if not part.endswith("\n"): time.sleep(.005); continue
                if "Tester" in part and "failed" in part:
                    alert_times.append([time.perf_counter() - rec.start, part.split("failed ")[1].strip()])
                part = ""
    threading.Thread(target=watch, daemon=True).start()

    launch = json.load(open(a.launch)) if a.launch else {}
    ours = any("pneumono" in pathlib.Path(m).name for m in launch.get("mods", []))
    libs = [str(mc / "libraries" / l["downloads"]["artifact"]["path"]) for l in version["libraries"]
            if (mc / "libraries" / l["downloads"]["artifact"]["path"]).exists()]
    def prepare(game, launch, player):
        """Makes a game folder and returns the command that starts the game in it."""
        game.mkdir()
        (game / "options.txt").write_text("""version:%d
onboardAccessibility:false
skipMultiplayerWarning:true
joinedFirstServer:true
tutorialStep:none
pauseOnLostFocus:false
narrator:0
renderDistance:4
simulationDistance:5
maxFps:%d
enableVsync:false
soundCategory_master:0.0
autoJump:false
rawMouseInput:true
""" % (json.load(open(mc / "client-version.json"))["world_version"], a.fps))
        if launch.get("mods"):
            (game / "mods").mkdir()
            for m in launch["mods"]: shutil.copy(m, game / "mods")
        for name, value in launch.get("files", {}).items():
            (game / name).parent.mkdir(parents=True, exist_ok=True); (game / name).write_text(json.dumps(value))
        cp = launch.get("classpath", []) + libs + [str(mc / "client.jar")]
        return [java, "-Xmx3G", "--enable-native-access=ALL-UNNAMED", "--add-exports",
                "java.base/jdk.internal.misc=ALL-UNNAMED",
                "-Drenderpearl.vulkan.allowcpudevice=true",   # software Vulkan, for machines with no graphics card
                *launch.get("jvm", []), "-cp", ":".join(cp),
                launch.get("main", version["mainClass"]), "--username", player, "--version", vid,
                "--gameDir", str(game), "--assetsDir", str(mc / "assets"), "--assetIndex", version["assetIndex"]["id"],
                "--uuid", "0" * 32, "--accessToken", "0", "--versionType", "release", "--width", a.size.split("x")[0], "--height", a.size.split("x")[1],
                *launch.get("game", [])]
    def start(command, game, log="client.log", env=env):
        procs.append(subprocess.Popen(command, cwd=game, env=env, stdout=open(work / log, "w"), stderr=subprocess.STDOUT))
        return procs[-1]
    command = prepare(game, launch, "Tester")
    with open(game / "options.txt", "a") as f:
        if a.toggle and not ours: f.write("toggleSprint:true\ntoggleCrouch:true\n")   # our client switches them on itself, see the launch file
        if a.zoom and ours: f.write("key_key.pneumono.zoom:key.keyboard.c\n")   # it has no key until the player picks one
    clog = lambda: (work / "client.log").read_text(errors="replace")
    if a.again:
        client = start(command, game)
        wait("the first start", lambda: "atlas/blocks" in clog() or client.poll() is not None)
        time.sleep(3); close_window()
        try: client.wait(60)
        except subprocess.TimeoutExpired: give_up("the game did not close")
        # With the Java options of our packs, a small program now puts the classes that the game used in an archive for the next start
        wait("the class archive", lambda: not (game / ".pneumono/new-classes.txt").exists())
    if a.always_sprint: rec.wait = max(rec.wait, 6)
    client = start([*command, "--quickPlayMultiplayer", f"127.0.0.1:{front}"], game)
    try:
        if a.always_sprint and not ours:
            wait("the game to connect", lambda: "Connecting to" in clog() or client.poll() is not None)
            time.sleep(2); x("keydown", "ctrl")
        if a.pack:
            wait("the resource pack", lambda: rec.count("resource_pack_push", "clientbound") or client.poll() is not None, 180 + a.wait)
            for _ in range(10):
                time.sleep(1.5)
                if rec.count("resource_pack") or client.poll() is not None: break
                x("key", "Tab"); time.sleep(.2); x("key", "Return")   # "Proceed" is the first button
        wait("client to join", lambda: rec.count("player_loaded") or rec.count("login_disconnect", "clientbound") or client.poll() is not None, 180 + a.wait)
    except SystemExit:
        rec.save(a.out + ".failed", {"version": vid, "finished": False})
        subprocess.run(["import", "-window", "root", a.out + ".failed.png"], env=env)
        raise
    if client.poll() is not None:
        give_up("client stopped")
    x("mousemove", *(int(n) // 2 for n in a.size.split("x")))
    time.sleep(3)

    def look(yaw=0, pitch=0):
        if a.always_sprint: say("fill 0 -63 0 1 -61 9 dirt")   # the step that digs leaves a hole in the way
        say(f"tp Tester 0.5 -60 0.5 {yaw} {pitch}"); time.sleep(.5)
    def hold(*keys, t=1.0):
        if a.always_sprint: keys = [k for k in keys if k != "ctrl"]   # it is held already
        # Two ticks between keys, so that each press always lands on its own tick
        for k in keys: x("keydown", k); time.sleep(.1)
        time.sleep(t)
        for k in reversed(keys): x("keyup", k); time.sleep(.1)
    def turn(dx, dy, n): x(*["mousemove_relative", "--", dx, dy, "sleep", .03] * n)   # one command, so that it always takes equally long
    def sweep(button, clicks, size):
        """Moves the mouse 125 times a second, back and forth, clicking on the way."""
        moves = [(size, 0)] * 8 + [(-size, 1)] * 16 + [(size, -1)] * 8
        line = []
        for i in range(clicks * 32):
            dx, dy = moves[i % 32]
            line += ["mousemove_relative", "--", dx, dy, "sleep", .008]
            if i % 32 == 5: line += ["mousedown", button]
            if i % 32 == 14: line += ["mouseup", button]
        x(*line)
    def click(b, t=.06): x("mousedown", b); time.sleep(t); x("mouseup", b); time.sleep(.3)
    menu_key = "62" if ours else "Escape"   # Right Shift by its number, because by its name xdotool presses Left Shift too
    def tap(k): x("keydown", k); time.sleep(.1); x("keyup", k); time.sleep(.2)
    def typed(open_key, text): x("key", open_key); time.sleep(.4); x("type", "--delay", 30, text); x("key", "Return")

    steps = {
        "idle": lambda: time.sleep(2),
        "walk": lambda: hold("w", t=1.5),
        "strafe": lambda: (hold("a", t=.7), hold("d", t=.7), hold("s", t=.7)),
        "sprint": lambda: hold("ctrl", "w", t=1.5),
        "sprint_jump": lambda: hold("ctrl", "w", "space", t=2),
        "jump": lambda: hold("space", t=.8),
        "sneak": lambda: hold("shift", "w", t=1.2),
        "look": lambda: (turn(7, 0, 30), turn(-3, 2, 30), turn(1, -1, 30)),
        "walk_look": lambda: (x("keydown", "w"), turn(9, 1, 50), x("keyup", "w")),
        "hotbar": lambda: [(x("key", k), time.sleep(.2)) for k in "23491"],
        "scroll": lambda: [click(5, .02) for _ in range(3)] + [click(4, .02) for _ in range(3)],
        "swing_air": lambda: [click(1) for _ in range(4)],
        "dig": lambda: (say("tp Tester 0.5 -60 0.5 0 70"), time.sleep(.5), x("mousedown", 1), time.sleep(2.5), x("mouseup", 1)),
        "place": lambda: (say("tp Tester 4.5 -60 4.5 0 60"), time.sleep(.5), x("key", "2"), time.sleep(.3), click(3), click(3)),
        "eat": lambda: (say("tp Tester 8.5 -60 8.5 0 -30"), time.sleep(.5), x("key", "3"), time.sleep(.3), x("mousedown", 3), time.sleep(2.5), x("mouseup", 3)),
        "attack": lambda: (say("tp Tester -7.5 -60 -9.5 0 25"), x("key", "1"), time.sleep(.8), [click(1) for _ in range(4)]),
        "use_entity": lambda: (say("tp Tester -7.5 -60 -9.5 0 25"), time.sleep(.5), click(3)),
        "turn_swing": lambda: sweep(1, 8, 14),
        "turn_attack": lambda: (say("tp Tester -7.5 -60 -9.5 0 25"), time.sleep(.8), sweep(1, 8, 3)),
        "turn_use": lambda: (say("tp Tester -7.5 -60 -9.5 0 25"), time.sleep(.8), sweep(3, 5, 3)),
        "inventory": lambda: (x("key", "e"), time.sleep(.5), x("key", "e")),
        "drop": lambda: (x("key", "2"), time.sleep(.3), x("key", "q")),
        "swap_hands": lambda: (x("key", "f"), time.sleep(.3), x("key", "f")),
        "chat": lambda: typed("t", "hello there"),
        "command": lambda: typed("t", "/list"),
        # Our menu against the game's own, so that opening it cannot send anything either
        "menu": lambda: (hold("w", t=.5), x("key", menu_key), time.sleep(1), x("key", "Escape"), time.sleep(.3), hold("w", t=.5)),
    }
    built = []
    offline_id = uuid.UUID(bytes=hashlib.md5(b"OfflinePlayer:Tester").digest(), version=3)   # as the server calls the player
    def output(*args): return subprocess.run([str(v) for v in args], env=env, check=True, capture_output=True, text=True).stdout
    def window(): return output("xdotool", "getwindowfocus").strip()
    def point(width, height, dx, dy):
        """Points at a spot in an open menu of this size, counted from its corner."""
        size = dict(l.split("=") for l in output("xdotool", "getwindowgeometry", "--shell", window()).split())   # 26.4.1 makes small windows taller
        x("mousemove", "--window", window(), (int(size["WIDTH"]) - width) // 2 + dx, (int(size["HEIGHT"]) - height) // 2 + dy); time.sleep(.15)
    def slot(i):
        """Points at a slot of an open chest: 0 to 26 are the chest's, 100 to 108 the player's hotbar."""
        row, col = (0, i - 100) if i >= 100 else divmod(i, 9)
        point(176, 168, 16 + 18 * col, 151 if i >= 100 else 26 + 18 * row)
    def away_and_back(*commands):
        """Has the server send the player away, and waits until the game has loaded the world again."""
        before = rec.count("player_loaded")
        for c in commands: say(c); time.sleep(1)
        wait("the player to come back", lambda: rec.count("player_loaded") > before or client.poll() is not None)
        time.sleep(1); hold("w", t=.7)
    if a.more:
        built = [
            "fill 18 -63 0 22 -61 30 water",
            "fill 29 -60 6 31 -48 6 stone", "fill 30 -60 5 30 -48 5 ladder[facing=north]",
            "fill 8 -56 -20 10 -56 -18 stone",
            'setblock 6 -60 -8 chest[facing=north]{Items:[{Slot:0b,id:"minecraft:dirt",count:32},{Slot:1b,id:"minecraft:apple",count:5}]}',
            "fill -21 -61 2 -19 -61 5 ice", "fill -21 -61 6 -19 -61 8 slime_block", "fill -21 -61 9 -19 -61 11 soul_sand",
            "fill -21 -61 12 -19 -61 13 honey_block", "fill -21 -60 16 -19 -60 16 cobweb", "fill -21 -60 18 -19 -60 18 stone_slab",
            "fill -21 -60 19 -19 -60 21 stone",
            "summon marker 0.5 -60 3.5", "execute in the_end run forceload add 96 0 111 15",
        ]
        steps |= {
            "swim": lambda: (say("tp Tester 20.5 -62.5 2.5 0 0"), time.sleep(.5), hold("ctrl", "w", t=2), hold("space", t=1.2)),
            "ladder": lambda: (say("tp Tester 30.5 -60 4.2 0 0"), time.sleep(.5), hold("w", t=2), hold("shift", t=.6), time.sleep(1)),
            "terrain": lambda: (say("tp Tester -19.5 -60 0.5 0 0"), time.sleep(.5), hold("ctrl", "w", t=7)),
            # The game clicks every 4 ticks. From this spot the edge is reached between two clicks, so that a tick more or less changes nothing.
            "bridge": lambda: (say("tp Tester 9.5 -55 -18.43 180 82"), x("key", "2"), time.sleep(.5), x("keydown", "shift"), time.sleep(.3),
                               x("keydown", "s"), time.sleep(.4), x("mousedown", 3), time.sleep(4.5), x("mouseup", 3), x("keyup", "s"), time.sleep(.1), x("keyup", "shift")),
            "knockback": lambda: ([(say("damage Tester 1 player_attack by @e[type=marker,limit=1]"), time.sleep(.8)) for _ in range(3)], x("keydown", "w"),
                                  [(say("damage Tester 1 player_attack by @e[type=marker,limit=1]"), time.sleep(.8)) for _ in range(3)], x("keyup", "w")),
            "bow": lambda: (say("tp Tester 0.5 -60 0.5 0 -20"), say("item replace entity Tester hotbar.4 with bow"), say("give Tester arrow 16"),
                            time.sleep(.3), x("key", "5"), time.sleep(.3), x("mousedown", 3), time.sleep(1.2), x("mouseup", 3)),
            "shield": lambda: (say("item replace entity Tester weapon.offhand with shield"), x("key", "1"), time.sleep(.3), x("mousedown", 3), time.sleep(.5),
                               hold("w", t=.6), x("mouseup", 3), time.sleep(.2), say("item replace entity Tester weapon.offhand with air")),
            "chest": lambda: (say("tp Tester 6.5 -60 -10.5 0 24"), time.sleep(.5), click(3), time.sleep(.4), slot(0), x("keydown", "shift"), time.sleep(.1), click(1),
                              x("keyup", "shift"), time.sleep(.1), slot(1), click(1), slot(12), click(1), x("key", "9"), time.sleep(.3), slot(101), click(3), slot(20), click(1), x("key", "e")),
            "boat": lambda: (say("tp Tester 20.5 -60 -0.5 0 37"), say("summon oak_boat 20.5 -60.4 2"), time.sleep(1), click(3), time.sleep(.3), hold("w", t=1.5),
                             hold("w", "a", t=.8), hold("shift", t=.2), time.sleep(.3), say("kill @e[type=oak_boat]")),
            "elytra": lambda: (say("item replace entity Tester armor.chest with elytra"), say("item replace entity Tester hotbar.3 with firework_rocket 8"),
                               say("tp Tester 0.5 -10 0.5 0 10"), x("key", "4"), time.sleep(.6), tap("space"), time.sleep(.6), click(3), time.sleep(1.5),
                               say("item replace entity Tester armor.chest with air")),
            # Another world has its own loading screen, which our client closes sooner
            "the_end": lambda: (say("execute in the_end run fill 96 60 0 104 60 8 obsidian"), away_and_back("execute in the_end run tp Tester 100.5 61 1.5 0 0"), away_and_back("tp Tester 0.5 -60 0.5 0 0")),
            # The two ways in which a big server moves players between its lobby and its games
            "switch_server": lambda: away_and_back("debugconfig config Tester", f"debugconfig unconfig {offline_id}"),
            "transfer": lambda: away_and_back(f"transfer 127.0.0.1 {front} Tester"),
        }
    if a.rare:
        built += [
            "fill 18 -63 0 22 -61 30 water", "fill 38 -60 0 40 -59 10 stone", "fill 39 -60 1 39 -59 9 air", "setblock 39 -60 1 water",   # flows away from the player
            "fill 43 -60 0 45 -53 2 glass", "fill 44 -60 1 44 -53 1 water", "setblock 44 -61 1 soul_sand",   # and one that flows up
            "fill 48 -60 4 50 -60 4 oak_stairs[facing=south]", "fill 48 -60 5 50 -60 7 stone", "fill 48 -59 5 50 -59 5 oak_stairs[facing=south]", "fill 48 -59 6 50 -59 7 stone",
            "fill 48 -59 14 50 -59 18 stone_slab[type=top]",   # too low to stand
            "fill 52 -60 3 54 -60 4 sweet_berry_bush[age=1]", "fill 52 -61 6 54 -61 7 powder_snow", "fill 53 -60 12 53 -55 12 scaffolding",
            "fill 60 -61 0 60 -61 14 redstone_block", "fill 60 -60 0 60 -60 14 powered_rail[shape=north_south]",
            "setblock 36 -60 20 piston[facing=east]", "setblock 34 -60 -6 red_bed[facing=south,part=head]", "setblock 34 -60 -7 red_bed[facing=south,part=foot]",
        ]
        def give(slot, item): say(f"item replace entity Tester hotbar.{slot - 1} with {item}"); x("key", slot); time.sleep(.3)
        def ride(mob, act):
            say(f"summon {mob}"); time.sleep(.5); say("ride Tester mount @e[tag=ride,limit=1]"); time.sleep(.5)
            act(); hold("shift", t=.2); time.sleep(.3); say("kill @e[tag=ride]")
        def blow(): say("execute at Tester run summon wind_charge ~ ~2 ~1 {Motion:[0.0,-1.0,0.0]}"); time.sleep(1.4)
        def death_screen():
            before = rec.count("player_loaded")
            say("gamerule immediate_respawn false"); time.sleep(.3); say("kill Tester"); time.sleep(2)   # the button can't be pressed in the first second
            x("key", "Tab"); time.sleep(.2); x("key", "Return")
            wait("the player to respawn", lambda: rec.count("player_loaded") > before or client.poll() is not None)
            time.sleep(1); hold("w", t=.5); say("gamerule immediate_respawn true")
        steps |= {
            "explosion": lambda: (blow(), x("keydown", "w"), blow(), blow(), x("keyup", "w")),
            "current": lambda: (say("tp Tester 39.5 -60 2.5 180 0"), time.sleep(1.5), hold("w", t=1)),
            "bubbles": lambda: (say("tp Tester 44.5 -60 1.5"), time.sleep(3)),
            "stairs": lambda: (say("tp Tester 49.5 -60 2.5 0 0"), time.sleep(.5), hold("ctrl", "w", t=1.8)),
            "low_roof": lambda: (say("tp Tester 49.5 -60 12.5 0 0"), time.sleep(.5), hold("shift", "w", t=1.5), hold("w", t=1.5)),
            "snags": lambda: (say("tp Tester 53.5 -60 1.5 0 0"), time.sleep(.5), hold("w", t=2.5), hold("w", "space", t=2)),
            "scaffolding": lambda: (say("tp Tester 53.5 -60 12.5"), time.sleep(.5), hold("space", t=1.2), hold("shift", t=.8), time.sleep(.5)),
            "pushed": lambda: ([say("summon cow %s {NoAI:1b,Silent:1b,Tags:[\"push\"]}" % at) for at in ("56.9 -60 3.2", "57.9 -60 3.8", "57.4 -60 5")],
                               say("tp Tester 57.5 -60 3.5 0 0"), time.sleep(1.5), hold("w", t=1), say("kill @e[tag=push]")),
            "piston": lambda: (say("tp Tester 37.5 -60 20.5"), time.sleep(.5), [(say(f"setblock 35 -60 20 {b}"), time.sleep(.6)) for b in ("redstone_block", "air", "redstone_block", "air")]),
            "horse": lambda: ride('horse 57.5 -60 12.5 {Tame:1b,Silent:1b,Tags:["ride"],equipment:{saddle:{id:"saddle",count:1}},attributes:[{id:"movement_speed",base:.2d},{id:"jump_strength",base:.7d}]}',
                                  lambda: (hold("w", t=1), hold("w", "space", t=.6), time.sleep(1))),
            "minecart": lambda: ride('minecart 60.5 -60 2 {Tags:["ride"]}', lambda: hold("w", t=1.5)),
            "effects": lambda: (say("effect give Tester speed 9 1"), say("effect give Tester jump_boost 9 1"), hold("ctrl", "w", "space", t=1.5), say("effect give Tester levitation 1 4"), time.sleep(1),
                                say("effect give Tester slow_falling 9"), hold("w", t=1.5), say("effect clear Tester"), time.sleep(.5)),
            "riptide": lambda: (say("tp Tester 20.5 -62 2.5 0 -20"), give(5, "trident[enchantments={riptide:3}]"), x("mousedown", 3), time.sleep(1), x("mouseup", 3), time.sleep(2)),
            "pearl": lambda: (say("tp Tester 0.5 -60 0.5 0 -20"), give(5, "ender_pearl"), click(3), time.sleep(2)),
            "crossbow": lambda: (give(5, "crossbow"), say("give Tester arrow 4"), time.sleep(.3), x("mousedown", 3), time.sleep(1.6), x("mouseup", 3), time.sleep(.3), click(3)),
            "spear": lambda: (say("tp Tester -7.5 -60 -10.5 0 15"), give(5, "iron_spear"), click(1), time.sleep(1), click(1), time.sleep(1), x("mousedown", 3), time.sleep(.5), hold("w", t=.4), x("mouseup", 3)),
            "sign": lambda: (say("tp Tester 4.5 -60 -4.5 0 60"), give(5, "oak_sign"), click(3), time.sleep(.5), x("type", "--delay", 30, "hello"), x("key", "Escape"), time.sleep(.3)),
            "bed": lambda: (say("time set midnight"), say("tp Tester 32.5 -60 -5.5 -90 35"), time.sleep(.5), click(3), time.sleep(1.5), x("key", "Escape"), time.sleep(.5), say("time set noon")),
            "creative": lambda: (say("gamemode creative Tester"), time.sleep(1.5), x("key", "e"), time.sleep(1), point(195, 136, 35, 26), click(1), point(195, 136, 107, 120), click(1),
                                 x("key", "e"), time.sleep(.3), say("gamemode survival Tester"), time.sleep(.3)),
            "death_screen": death_screen,
        }
    # Every step presses each key an even number of times, so that it ends with nothing switched on
    if a.toggle: steps |= {
        "toggle_sprint": lambda: (tap("ctrl"), hold("w", t=1.2), hold("w", t=.7), tap("ctrl"), hold("w", t=.7)),
        "toggle_sprint_walking": lambda: (x("keydown", "w"), time.sleep(.5), tap("ctrl"), time.sleep(.8), tap("ctrl"), time.sleep(.5), x("keyup", "w")),
        "toggle_sprint_held": lambda: (hold("ctrl", "w", t=1), hold("w", t=.7), hold("ctrl", "w", t=.7)),
        "toggle_sprint_jump": lambda: (tap("ctrl"), hold("w", "space", t=1.5), tap("ctrl")),
        # Walks towards the cow without touching it, because being pushed back would make each run different
        "toggle_sprint_attack": lambda: (say("tp Tester -7.5 -60 -10.9 0 25"), x("key", "1"), time.sleep(.8), tap("ctrl"),
                                         x("keydown", "w", "sleep", .15, "mousedown", 1, "sleep", .06, "mouseup", 1, "sleep", .1, "keyup", "w"), time.sleep(.3), tap("ctrl")),
        "toggle_sprint_inventory": lambda: (tap("ctrl"), x("keydown", "w"), time.sleep(.5), x("key", "e"), time.sleep(.5), x("key", "e"), time.sleep(.8),
                                            x("keyup", "w"), time.sleep(.1), tap("ctrl")),
        "toggle_sprint_chat": lambda: (tap("ctrl"), typed("t", "hello"), time.sleep(.3), hold("w", t=.8), tap("ctrl")),
        "toggle_sneak": lambda: (tap("shift"), hold("w", t=1), hold("space", t=.5), tap("shift"), hold("w", t=.7)),
        "toggle_sneak_inventory": lambda: (tap("shift"), x("key", "e"), time.sleep(.5), x("key", "e"), time.sleep(.3), hold("w", t=.8), tap("shift")),
        "toggle_sneak_menu": lambda: (tap("shift"), x("key", menu_key), time.sleep(.7), x("key", "Escape"), time.sleep(.3), hold("w", t=.8), tap("shift")),
        "toggle_sneak_attack": lambda: (say("tp Tester -7.5 -60 -9.5 0 25"), x("key", "1"), time.sleep(.8), tap("shift"), click(1), click(1), click(3), tap("shift")),
        "toggle_both": lambda: (tap("ctrl"), tap("shift"), hold("w", t=.8), tap("shift"), hold("w", t=.8), tap("ctrl")),
        # Dying switches both off, in the game itself
        "toggle_respawn": lambda: (tap("ctrl"), tap("shift"), say("kill Tester"), time.sleep(1.5), hold("w", t=.8)),
    }
    if a.always_sprint:
        for name in ("chat", "command", "drop", "sign"): steps.pop(name, None)   # with Ctrl held, letters type nothing and Q drops all
        built += ["fill 11 -60 18 17 -58 18 stone"]
        def hunger():
            """Takes the food of a full player down to 2 of 20. With 6 or less nobody can sprint."""
            say("difficulty easy"); say("effect give Tester saturation 1 255"); time.sleep(1.3)
            say("effect give Tester hunger 20 255"); time.sleep(5.9); say("effect clear Tester")
        def respawn_button():
            before = rec.count("player_loaded")
            say("gamerule immediate_respawn false"); time.sleep(.3); say("kill Tester"); time.sleep(2)   # the button can't be pressed in the first second
            x("key", "Tab"); time.sleep(.2); x("key", "Return")
            wait("the player to respawn", lambda: rec.count("player_loaded") > before or client.poll() is not None)
            time.sleep(1); hold("w", t=.7); say("gamerule immediate_respawn true")
        steps |= {
            "always_ways": lambda: (hold("w", t=.8), hold("s", t=.6), hold("a", t=.6), hold("d", t=.6), hold("w", "a", t=.7), hold("s", "d", t=.6)),
            "always_short": lambda: [hold("w", t=.2) for _ in range(4)],
            "always_turn_back": lambda: (x("keydown", "w"), time.sleep(.6), x("keydown", "s"), time.sleep(.5), x("keyup", "w"), time.sleep(.5), x("keydown", "w"), time.sleep(.3), x("keyup", "s"), time.sleep(.6), x("keyup", "w")),
            "always_jump": lambda: (hold("w", "space", t=1.6), time.sleep(.3), hold("space", t=.7)),
            "always_wall": lambda: (say("tp Tester 14.5 -60 14.5 0 0"), time.sleep(.5), hold("w", t=1.6), hold("w", "a", t=.6)),
            "always_sneak": lambda: (hold("shift", t=.6), x("keydown", "w"), time.sleep(.6), x("keydown", "shift"), time.sleep(.6), x("keyup", "shift"), time.sleep(.6), x("keyup", "w")),
            "always_hit": lambda: (say("tp Tester -7.5 -60 -9.5 0 25"), x("key", "1"), time.sleep(.8), click(1), time.sleep(.5), click(1)),
            # Walks towards the cow without touching it, because being pushed back would make each run different
            "always_hit_running": lambda: (say("tp Tester -7.5 -60 -10.9 0 25"), x("key", "1"), time.sleep(.8),
                                           x("keydown", "w", "sleep", .15, "mousedown", 1, "sleep", .06, "mouseup", 1, "sleep", .1, "keyup", "w"), time.sleep(.5)),
            "always_eat": lambda: (x("key", "3"), time.sleep(.3), x("keydown", "w"), time.sleep(.5), x("mousedown", 3), time.sleep(2.2), x("mouseup", 3), time.sleep(.6), x("keyup", "w"), x("key", "1")),
            "always_inventory": lambda: (x("key", "e"), time.sleep(.5), x("key", "e"), time.sleep(.5), x("keydown", "w"), time.sleep(.6), x("key", "e"), time.sleep(.6), x("key", "e"), time.sleep(.8), x("keyup", "w")),
            "always_pause": lambda: (x("keydown", "w"), time.sleep(.5), x("key", "Escape"), time.sleep(.8), x("key", "Escape"), time.sleep(.6), x("keyup", "w"), time.sleep(.3), x("key", "Escape"), time.sleep(.6), x("key", "Escape")),
            "always_chat": lambda: (hold("w", t=.5), x("key", "t"), time.sleep(.6), x("key", "Escape"), time.sleep(.3), hold("w", t=.6)),
            "always_hungry": lambda: (hunger(), time.sleep(.3), hold("w", t=1), say("effect give Tester saturation 1 255"), time.sleep(1.3), hold("w", t=.8), say("difficulty peaceful")),
            "always_blind": lambda: (say("effect give Tester blindness 9"), time.sleep(.5), x("keydown", "w"), time.sleep(.8), say("effect clear Tester"), time.sleep(.8), x("keyup", "w")),
            "always_creative": lambda: (say("gamemode creative Tester"), time.sleep(.5), x("keydown", "space", "sleep", .07, "keyup", "space", "sleep", .07, "keydown", "space", "sleep", .2, "keyup", "space"),
                                        time.sleep(.3), hold("w", t=1), hold("shift", t=1.2), say("gamemode survival Tester"), time.sleep(.5)),
            "always_respawn": lambda: (say("kill Tester"), time.sleep(1.5), hold("w", t=.8)),
            "always_death_screen": lambda: respawn_button(),
        }
    def freeze(ms):
        x("keydown", "w"); time.sleep(1.5)
        client.send_signal(signal.SIGSTOP); time.sleep(ms / 1000); client.send_signal(signal.SIGCONT)
        time.sleep(1.5); x("keyup", "w")
    for ms in a.freeze: steps[f"freeze_{ms}"] = lambda ms=ms: freeze(ms)
    if a.zoom:
        steps["zoom_look"] = lambda: (x("keydown", "c"), time.sleep(.4), turn(7, 0, 30), turn(-3, 2, 30), turn(1, -1, 30), x("keyup", "c"))
    def crowd():
        say("tp Tester -7.5 -60 -9.5 0 25"); x("key", "1"); say("fill -12 -60 -5 -3 -57 -5 red_stained_glass")
        for i in range(48): say('summon item %.1f -59 %.1f {Item:{id:"%s",count:1},PickupDelay:32767}' % (-10 + i % 8 * .7, -11 + i // 8 * .7, ("dirt", "apple", "iron_sword")[i % 3]))
        for i in range(16): say('summon item_display %.1f -58.5 %.1f {item:{id:"diamond_sword",count:1}}' % (-10 + i % 8 * .7, -8 + i // 8))
        time.sleep(1.5)
        for _ in range(10):
            for p in ("crit", "flame", "cloud", "enchant"): say(f"particle {p} -7.5 -59 -8.5 2 1 2 0.1 300 force")
            sweep(1, 1, 3)
        hold("w", "space", t=.8); hold("s", t=.8)
        for c in ("fill -12 -60 -5 -3 -57 -5 air", "kill @e[type=item]", "kill @e[type=item_display]"): say(c)
    if a.crowd: steps["crowd"] = crowd
    def duel():
        """Follows a target with the mouse and hits it close to the longest reach, while moving and being hit."""
        say("tp Tester -40.5 -60 -40.5 0 14"); x("key", "1"); time.sleep(.5)
        say('summon mannequin -40.5 -60 -37.7 {Tags:["foe"],NoGravity:1b,Health:1000f,attributes:[{id:"max_health",base:1000d},{id:"knockback_resistance",base:1d}]}')
        time.sleep(1.2)
        keys = {0: ("keydown", "a"), 5: ("keyup", "a"), 12: ("keydown", "d"), 17: ("keyup", "d"), 24: ("keydown", "w"), 27: ("keyup", "w"), 32: ("keydown", "s"), 35: ("keyup", "s")}
        px, pz, yaw, angle, seen = -40.5, -40.5, 0., 0., len(rec.events)
        # The game shows others where they were a few ticks ago. The control sees them another 10 ticks later.
        lag = 16 if a.fault == "late-targets" else 6
        for i in range(460):
            start = time.time()
            with rec.lock: new = rec.events[seen:]
            seen += len(new)
            for e in new:
                if e.get("side") != "serverbound" or not e["name"].startswith("move_player"): continue
                raw = bytes.fromhex(e["data"])
                if "_pos" in e["name"]: px, _, pz = struct.unpack_from(">ddd", raw)
                if "_rot" in e["name"]: yaw = struct.unpack_from(">f", raw, 24 if "_pos" in e["name"] else 0)[0]
            # The target circles one way, then the other, and comes closer and goes away
            angle += 4.6 * math.sin(i / 23); far = 2.95 + .35 * math.sin(i / 9)
            tx, tz = px - far * math.sin(math.radians(angle)), pz + far * math.cos(math.radians(angle))
            say(f"tp @e[tag=foe,limit=1] {tx:.3f} -60 {tz:.3f} {angle + 180:.1f} 0")
            target.append((time.perf_counter() - rec.start, tx, tz))
            if i % 30 == 29: say("damage Tester 1 player_attack by @e[tag=foe,limit=1]")
            _, tx, tz = target[max(0, i + 1 - lag)]
            off = (math.degrees(math.atan2(px - tx, tz - pz)) - yaw + 180) % 360 - 180
            counts = max(-120, min(120, off / .15 * .7)); moves = []
            for k in range(4):
                moves += ["mousemove_relative", "--", round(counts * (k + 1) / 4) - round(counts * k / 4), 0]
                if i % 3 == 0 and k in (0, 3): moves += ["mouseup" if k else "mousedown", 1]
                moves += ["sleep", .008]
            x(*moves, *keys.get(i % 40, ()))
            time.sleep(max(0, .05 - (time.time() - start)))
        for k in "adws": x("keyup", k)
        say("kill @e[tag=foe]")
    if a.duel: steps["duel"] = duel
    def late_pack():
        before = rec.count("resource_pack")
        x("keydown", "w"); time.sleep(.5)
        text = lambda s: varint(len(s)) + s.encode()
        rec.push("resource_pack_push", uuid.UUID(int=2).bytes + text(pack) + text(pack_hash) + bytes(2))   # not required, and no message
        # The game answers that it accepts, has downloaded and now uses the pack
        wait("the second resource pack", lambda: rec.count("resource_pack") >= before + 3 or client.poll() is not None)
        time.sleep(2); x("keyup", "w")
    if a.pack: steps["late_pack"] = late_pack
    def use_on(mob, away, *items):
        """The game decides from its own copy of a mob whether to swing the arm, so that copy has to know the same as the server's."""
        say(f'summon {mob} 0.5 -60 {.5 + away} {{NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:["mob"]}}'); x("key", "1"); time.sleep(.6)
        for item in items:
            say(f"item replace entity Tester hotbar.0 with {item}")
            say("execute anchored eyes run tp Tester 0.5 -60 0.5 facing entity @e[tag=mob,limit=1] eyes"); time.sleep(.5); click(3); time.sleep(.2)
        say("kill @e[tag=mob]"); say("item replace entity Tester hotbar.0 with air")
    if a.mobs:
        for mob, away, *items in (
                ("villager", 2.2, "air", "bread"), ("piglin", 2.2, "gold_ingot", "dirt"), ("piglin_brute", 2.2, "gold_ingot"), ("allay", 2, "dirt", "air"),
                ("axolotl", 2, "tropical_fish_bucket", "dirt"), ("goat", 2.3, "bucket", "wheat"), ("frog", 2, "slime_ball", "dirt"), ("tadpole", 1.8, "slime_ball", "dirt"),
                ("camel", 2.9, "cactus", "dirt"), ("sniffer", 3.1, "torchflower_seeds", "dirt"), ("armadillo", 2, "spider_eye", "brush"), ("happy_ghast", 4.5, "snowball", "dirt"),
                ("copper_golem", 2, "honeycomb", "air"), ("hoglin", 2.7, "crimson_fungus", "dirt"), ("zoglin", 2.7, "dirt"), ("warden", 2.4, "dirt"), ("breeze", 2.2, "dirt"),
                ("creaking", 2.4, "dirt"), ("nautilus", 2.4, "dirt", "pufferfish_bucket")):
            steps[f"use_on_{mob}"] = lambda args=(mob, away, *items): use_on(*args)
    def unfocused():
        game_window = window()
        root = output("xwininfo", "-root").split("Window id: ")[1].split()[0]
        x("windowfocus", root)
        for _ in range(6): say("tp Tester 0.5 -54 0.5"); time.sleep(5)
        x("windowfocus", game_window); time.sleep(.5)
    if a.unfocused: steps["unfocused"] = unfocused
    pair = []
    def foe_joins():
        """Only now, so that nobody is in the way of the steps before."""
        screen, folder, rest = f":{80 + a.slot}", work / "foe", set(range(os.cpu_count())) - os.sched_getaffinity(0)
        procs.append(subprocess.Popen(["Xvfb", screen, "-screen", "0", "854x480x24", "+extension", "GLX"], stderr=subprocess.DEVNULL))
        foe = Player("Foe", Recorder(front + 2000, port, a.packets), env | {"DISPLAY": screen})
        cores = ["taskset", "-c", ",".join(map(str, rest))] if rest else []
        start([*cores, *prepare(folder, {}, "Foe"), "--quickPlayMultiplayer", f"127.0.0.1:{front + 2000}"], folder, "foe.log", foe.env)
        wait("the second player to join", lambda: foe.rec.count("player_loaded"))
        pair.extend((Player("Tester", rec, env), foe))
        time.sleep(3)
    if a.foe: steps |= {"foe_joins": foe_joins} | fights(say, pair)
    # An animal that wanders by would push the player around, which looks like extra movement packets
    for c in ("gamerule spawn_mobs false", "gamerule mob_drops false", "kill @e[type=!player]",
              "gamerule immediate_respawn true", "gamerule keep_inventory true",
              "scoreboard objectives add kills dummy", "scoreboard objectives setdisplay sidebar kills",
              "scoreboard players set Tester kills 3", "give Tester minecraft:wooden_sword", "give Tester minecraft:stone 64", "give Tester minecraft:golden_apple 8",
              'summon minecraft:cow -7.5 -60 -7.5 {NoAI:1b,Silent:1b,Health:1000f,attributes:[{id:"minecraft:max_health",base:1000d}]}'):
        say(c)
    for c in built: say(c)
    if a.mobs: say("difficulty easy")   # half of them can't be in a peaceful world
    time.sleep(4 if built else 1)   # drawing the new blocks takes a moment
    def stopped():   # a server that transfers a player elsewhere loses the connection on purpose
        return client.poll() is not None or slog().count("Tester lost connection") > slog().count("Transferring Tester to")
    def alerts_in(step, text): return [f"{step}: {l}" for l in text.splitlines() if "Tester" in l and "failed" in l]
    seen = len(slog()); alerts = alerts_in("join", slog()[:seen])
    for name, act in steps.items():
        if a.only and name not in a.only and not name.startswith(("freeze_", "unfocused", "use_on_", "foe_")): continue
        look(); rec.mark(name); act(); time.sleep(.7)
        text = slog()
        alerts += alerts_in(name, text[seen:])
        seen = len(text)
        if a.shots:
            os.makedirs(a.shots, exist_ok=True)
            subprocess.run(["import", "-window", "root", f"{a.shots}/{name}.png"], env=env)
        if stopped(): break
    rec.mark("end")
    rec.save(a.out, {"version": vid, "client": a.launch or "vanilla", "break": a.fault, "server": a.server or "vanilla", "alerts": alerts, "alert_times": alert_times, "target": target, "fps": a.fps, "size": a.size, "ping": a.ping, "finished": not stopped(),
                     "server_warnings": [l for l in slog().splitlines() if "WARN" in l or "lost connection" in l or "moved" in l]})
    if a.again: print(*(l for l in clog().splitlines() if "Quick start:" in l), sep="\n")   # says whether ours used what it kept
    print("saved", a.out, len(rec.events), "events,", len(alerts), "anticheat alerts; logs in", work)
finally:
    for p in reversed(procs):
        p.terminate()
        try: p.wait(15)
        except subprocess.TimeoutExpired: p.kill()
