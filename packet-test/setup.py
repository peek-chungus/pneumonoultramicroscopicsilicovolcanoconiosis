"""Downloads what run.py needs for one Minecraft version, from the official sites.

    python3 setup.py 26.4.1 LAB [--mod our.jar other-mod.jar ...]

Fills LAB with the normal game and server, the packet name table, Fabric, Sodium
and the Grim anticheat. Nothing it downloads belongs in this repository.
"""
import argparse, concurrent.futures as cf, hashlib, io, json, os, pathlib, subprocess, sys, urllib.parse, urllib.request, zipfile

PACK = pathlib.Path(__file__).resolve().parent.parent / "pack"
sys.path.append(str(PACK))
from build_pack import JAVA_ARCHIVE, JAVA_OPTIONS

ap = argparse.ArgumentParser()
ap.add_argument("version"); ap.add_argument("lab"); ap.add_argument("--mod", nargs="*", default=[])
a = ap.parse_args()
v, lab = a.version, pathlib.Path(a.lab).resolve()
mc = lab / f"mc-{v}"; mods = lab / f"mods-{v}"
for d in (mc, mods): d.mkdir(parents=True, exist_ok=True)


def get(url):
    for i in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "packet-test"})
            return urllib.request.urlopen(req, timeout=60).read()
        except OSError as e: err = e
    raise SystemExit(f"{url}: {err}")


def save(url, path, sha=None):
    path = pathlib.Path(path)
    if path.exists() and (not sha or hashlib.sha1(path.read_bytes()).hexdigest() == sha): return
    data = get(url)
    if sha and hashlib.sha1(data).hexdigest() != sha: raise SystemExit(f"bad checksum: {url}")
    path.parent.mkdir(parents=True, exist_ok=True); path.write_bytes(data)


# The game, its server, libraries, assets and Java, as the official launcher gets them
index = json.loads(get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))
raw = get(next(x["url"] for x in index["versions"] if x["id"] == v))
(mc / "version.json").write_bytes(raw); game = json.loads(raw)
jobs = [(game["downloads"][k]["url"], mc / f"{k}.jar", game["downloads"][k]["sha1"]) for k in ("client", "server")]
for l in game["libraries"]:
    ok = True
    for r in l.get("rules", []):
        ok = (r["action"] == "allow") == (r.get("os", {}).get("name") in (None, "linux"))
    f = l.get("downloads", {}).get("artifact")
    if ok and f: jobs.append((f["url"], mc / "libraries" / f["path"], f["sha1"]))
ai = game["assetIndex"]; raw = get(ai["url"])
(mc / "assets/indexes").mkdir(parents=True, exist_ok=True); (mc / f"assets/indexes/{ai['id']}.json").write_bytes(raw)
for o in json.loads(raw)["objects"].values():
    h = o["hash"]; jobs.append((f"https://resources.download.minecraft.net/{h[:2]}/{h}", mc / "assets/objects" / h[:2] / h, h))
jre = json.loads(get("https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json"))
programs = []
for name, f in json.loads(get(jre["linux"][game["javaVersion"]["component"]][0]["manifest"]["url"]))["files"].items():
    p = mc / "jre" / name
    if f["type"] == "file":
        jobs.append((f["downloads"]["raw"]["url"], p, f["downloads"]["raw"]["sha1"]))
        if f["executable"]: programs.append(p)
    elif f["type"] == "link" and not os.path.lexists(p):
        p.parent.mkdir(parents=True, exist_ok=True); p.symlink_to(f["target"])

# Fabric, plus mods for the client and the anticheat for the server
loader = json.loads(get("https://meta.fabricmc.net/v2/versions/loader"))[0]["version"]
profile = json.loads(get(f"https://meta.fabricmc.net/v2/versions/loader/{v}/{loader}/profile/json"))
libs = []
for l in profile["libraries"]:
    g, n, ver = l["name"].split(":")
    path = f"{g.replace('.', '/')}/{n}/{ver}/{n}-{ver}.jar"
    libs.append(str(mc / "fabric" / path)); jobs.append((l["url"] + path, libs[-1]))
found = {}
for slug in ("fabric-api", "sodium", "grimac"):
    q = urllib.parse.urlencode({"game_versions": json.dumps([v]), "loaders": '["fabric"]'})
    versions = json.loads(get(f"https://api.modrinth.com/v2/project/{slug}/version?{q}"))
    if not versions: print(f"no {slug} for {v}"); continue
    f = versions[0]["files"][0]; found[slug] = str(mods / f["filename"]); jobs.append((f["url"], found[slug], f["hashes"]["sha1"]))
with cf.ThreadPoolExecutor(16) as pool: list(pool.map(lambda j: save(*j), jobs))
for p in programs: p.chmod(0o755)

env = {k: x for k, x in os.environ.items() if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS")}
if not (lab / f"packets-{v}.json").exists():
    gen = lab / f"gen-{v}"; gen.mkdir(exist_ok=True)
    subprocess.run([mc / "jre/bin/java", "-DbundlerMainClass=net.minecraft.data.Main", "-jar", mc / "server.jar", "--reports"],
                   cwd=gen, env=env, check=True, stdout=subprocess.DEVNULL)
    (lab / f"packets-{v}.json").write_bytes((gen / "generated/reports/packets.json").read_bytes())
(mc / "client-version.json").write_bytes(zipfile.ZipFile(mc / "client.jar").read("version.json"))


def launch(name, jars, **more):
    (lab / f"launch-{name}-{v}.json").write_text(json.dumps(
        {"main": profile["mainClass"], "classpath": libs, "mods": jars, **more}, indent=1))


api, sodium = [found[k] for k in ("fabric-api",) if k in found], [found[k] for k in ("sodium",) if k in found]
own = [str(pathlib.Path(m).resolve()) for m in a.mod]
launch("fabric", api)
launch("sodium", api + sodium)
if own:
    # The mods of a pack bring their own renderer, and the pack sets up some of them
    if any(r in pathlib.Path(m).name.lower() for m in own for r in ("sodium", "vulkanmod")): sodium = []
    files = {f"config/{f.name}": json.loads(f.read_text()) for f in (PACK / "config").glob("*/*.json")}
    # Java starts as in the packs. There must be no first-launch question over the title screen.
    options = [*JAVA_OPTIONS.get(v, "").split(), *JAVA_ARCHIVE.split(), "-Dpneumono.askToTune=false"]
    launch("ours", api + sodium + own, jvm=options, files=files)
    # For run.py --toggle, and for "Always sprint", which has to send what a player sends who never lets go of the sprint key
    for name, toggles in (("toggle", {"sneak": True}), ("always", {"always": True})):
        config = {"version": 2, "sprint_toggle": {"enabled": True, **toggles}}
        launch(f"ours-{name}", api + sodium + own, jvm=options, files=files | {"config/pneumono.json": config})
if "grimac" in found:
    def find(jar, name):   # Grim's default settings sit in a jar inside a jar
        z = zipfile.ZipFile(io.BytesIO(jar))
        if name in z.namelist(): return z.read(name).decode()
        return next(filter(None, (find(z.read(n), name) for n in z.namelist() if n.endswith(".jar"))), None)
    settings = find(pathlib.Path(found["grimac"]).read_bytes(), "config/en.yml")
    loud = settings.replace("verbose:\n    print-to-console: false", "verbose:\n    print-to-console: true")
    if loud == settings: raise SystemExit("Grim's settings changed; cannot turn on verbose output")
    # "grim" prints every single flag; "grim-default" prints only the alerts that server staff would see
    for name, text in (("grim", loud), ("grim-default", settings)):
        files = {"config/GrimAC/config.yml": text, "config/bStats/config.yml": "enabled: false\n"}
        (lab / f"{name}-{v}.json").write_text(json.dumps({"main": "net.fabricmc.loader.impl.launch.knot.KnotServer", "classpath": libs, "mods": api + [found["grimac"]], "files": files}))
print("ready", v, "loader", loader, {k: pathlib.Path(x).name for k, x in found.items()})
