#!/usr/bin/env python3
"""Makes the files people install the client with. See pack/README.md.

  build_pack.py update                      pick the newest stable mods and write lock.json
  build_pack.py build --version 0.1.0 --jar 26.4.1=path/to.jar [--jar 1.21.11=...]

Each entry in mods.json is one pack, named after its Minecraft version, plus "-something" for a variant. A mod goes into the
"mods" folder unless its line starts with another one. "@alpha" or "@beta" at the end also allows such early versions.
Add --private to get Prism files with our jar inside, for testing without publishing anything.
"""
import argparse
import hashlib
import json
import re
import shutil
import sys
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = "peek-chungus/magma-client"
NAME = "Magma Client"
# Prism names the installed game after the file. GitHub allows no spaces in it.
FILE_NAME = "Magma-Client"
PACK_URL = f"https://raw.githubusercontent.com/{REPO}/pack"
RELEASE_URL = f"https://github.com/{REPO}/releases/download"

# Before the game Prism runs our small program in ../updater. It only starts packwiz-installer (MIT) if there is something to
# download, because that takes two seconds to find out that there is not.
OUR_UPDATER = HERE.parent / "updater/build/libs/updater.jar"
# Both files are pinned: a different one fails the build, and packwiz-installer never updates itself.
UPDATER = {
    "packwiz-installer-bootstrap.jar": (
        "https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar",
        "a8fbb24dc604278e97f4688e82d3d91a318b98efc08d5dbfcbcbcab6443d116c"),
    "packwiz-installer.jar": (
        "https://github.com/packwiz/packwiz-installer/releases/download/v0.5.14/packwiz-installer.jar",
        "c9f646908d340d84773948a9a7d98bc1dae250d35e1016dc6e2b8459760b5598"),
    "packwiz-installer-bootstrap-LICENSE.txt": (
        "https://raw.githubusercontent.com/packwiz/packwiz-installer-bootstrap/v0.0.3/LICENSE", "feb87a2e0c305de3464cc44077da5393c52d8ca6362d37427157d04ec6f4510d"),
    "packwiz-installer-LICENSE.txt": (
        "https://raw.githubusercontent.com/packwiz/packwiz-installer/v0.5.14/LICENSE", "a15b722afd9d249a079c7e462ce96d20b401349e911860ca1853eaf7680e8a94"),
}


# Java options for Prism, which ignores the ones Mojang recommends. ZGC cleans up memory without stopping the game.
# 26.4.1 gets the ones from Mojang's version file. How much memory to use is left to Prism, which looks at the computer.
# With the ones for both versions, Java opens its class archive, if the last game made one. See ClassArchive.java.
JAVA_ARCHIVE = ("-XX:+IgnoreUnrecognizedVMOptions -XX:SharedArchiveFile=.pneumono/classes.jsa -XX:+UnlockDiagnosticVMOptions "
                "-XX:ArchiveRelocationMode=0 -Xlog:cds=off")
JAVA_OPTIONS = {
    "26.4.1": "-XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
    "1.21.11": "-XX:+UseZGC -XX:+ZGenerational",
}

# Mods in the "shader-mod" folder wait there. Fabric Loader loads them only if this file names the folder, and the client
# writes it when a player turns shaders on. In all other starts it names the second folder, if a pack has mods there.
# OnDemandMod.java and Updater.java have the same names.
SHADER_LIST = ".pneumono/shader-mod.txt"
WITHOUT_SHADERS = "no-shader-mod"

# Where a file of a pack may come from, where it may go, and what it may be called.
MOD_URL = "https://cdn.modrinth.com/data/"
MOD_FOLDERS = {"mods": ".jar", "shader-mod": ".jar", WITHOUT_SHADERS: ".jar", "shaderpacks": ".zip"}
MOD_NAME = re.compile(r"\w[\w .+-]*")


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "pneumono-pack-builder"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def modrinth(path, **query):
    query = {k: json.dumps(v) for k, v in query.items()}
    return json.loads(fetch(f"https://api.modrinth.com/v2/{path}?{urllib.parse.urlencode(query)}"))


def update():
    lock = {}
    for pack, slugs in json.loads((HERE / "mods.json").read_text()).items():
        minecraft = pack.split("-")[0]
        loaders = json.loads(fetch(f"https://meta.fabricmc.net/v2/versions/loader/{minecraft}"))
        mods = {}
        todo = list(slugs)
        while todo:
            folder, _, wanted = todo.pop(0).rpartition("/")
            wanted, _, early = wanted.partition("@")
            # "mod:26.4" takes what the mod's page lists for that Minecraft. Only for a file that was tried with ours.
            wanted, _, listed = wanted.partition(":")
            project = modrinth(f"project/{wanted}")
            slug = project["slug"]
            if slug in mods:
                continue
            shader_pack = project["project_type"] == "shader"
            versions = modrinth(f"project/{slug}/version", game_versions=[listed or minecraft], loaders=["iris" if shader_pack else "fabric"])
            allowed = [v for v in versions if v["version_type"] in ("release", early)]
            if not allowed:
                sys.exit(f"{slug} has no stable version for Minecraft {minecraft}")
            version = max(allowed, key=lambda v: v["date_published"])
            file = next((f for f in version["files"] if f["primary"]), version["files"][0])
            if shader_pack:
                # The same name for every version, because Iris remembers the player's choice by file name.
                file["filename"] = re.sub(r"[^\w .-]", "", project["title"]) + ".zip"
            mods[slug] = {
                "name": project["title"],
                "license": project["license"]["id"],
                "version": version["version_number"],
                "filename": file["filename"],
                "url": file["url"],
                "size": file["size"],
                "sha1": file["hashes"]["sha1"],
                "sha512": file["hashes"]["sha512"],
            }
            if folder:
                mods[slug]["folder"] = folder
            todo += [d["project_id"] for d in version["dependencies"]
                     if d["dependency_type"] == "required" and d["project_id"]]
        lock[pack] = {
            "fabric_loader": next(l["loader"]["version"] for l in loaders if l["loader"]["stable"]),
            "mods": dict(sorted(mods.items())),
        }
    (HERE / "lock.json").write_text(json.dumps(lock, indent="\t") + "\n")
    for pack, entry in lock.items():
        print(f"{pack}, Fabric Loader {entry['fabric_loader']}")
        for mod in entry["mods"].values():
            print(f"  {mod['name']} {mod['version']} ({mod['license']})")


def q(text):
    return json.dumps(text)  # a JSON string is also a valid TOML string


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def check(pack, mods):
    """lock.json is long, and nobody reads each line of a change to it. So a wrong one stops the build."""
    for slug, mod in mods.items():
        ending = MOD_FOLDERS.get(mod.get("folder", "mods"))
        if not ending or not mod["url"].startswith(MOD_URL) or not MOD_NAME.fullmatch(slug) \
                or not MOD_NAME.fullmatch(mod["filename"]) or not mod["filename"].endswith(ending):
            sys.exit(f"{slug} in {pack} is not a plain file from Modrinth, stopping")


def own_jar(minecraft, version, path, release_url):
    """Describes our jar like a lock.json entry, after checking it is the right one."""
    data = path.read_bytes()
    with zipfile.ZipFile(path) as jar:
        meta = json.loads(jar.read("fabric.mod.json"))
    wants = meta["depends"]["minecraft"]
    if meta["id"] != "pneumono" or minecraft not in wants:
        sys.exit(f"{path} is {meta['id']} for Minecraft {wants}, not pneumono for {minecraft}")
    if meta["version"].split("+")[0] != version:
        sys.exit(f"{path} is version {meta['version']}, not {version}")
    filename = f"magma-client-{version}+mc{minecraft}.jar"
    return data, {
        "name": NAME,
        "version": version,
        "filename": filename,
        # GitHub turns some characters in file names into dots, but keeps "+".
        "url": f"{release_url}/v{version}/{urllib.parse.quote(filename)}",
        "size": len(data),
        "sha1": hashlib.sha1(data).hexdigest(),
        "sha512": hashlib.sha512(data).hexdigest(),
    }


def configs(mods):
    """Our starting settings for the mods in a pack: config/<mod>/<file> here becomes config/<file> in the game."""
    return {f"config/{file.name}": file.read_bytes()
            for slug in mods for file in sorted((HERE / "config" / slug).glob("*"))}


def write_update_feed(folder, minecraft, version, loader, mods, inside=None):
    """The packwiz files that installed copies read to update themselves.

    File names carry versions, so a cached file from an older release never mixes with newer ones.
    """
    (folder / "mods").mkdir(parents=True)
    index = 'hash-format = "sha256"\n'
    for slug, mod in mods.items():
        text = (f'name = {q(mod["name"])}\nfilename = {q(mod["filename"])}\nside = "client"\n\n'
                f'[download]\nurl = {q(mod["url"])}\nhash-format = "sha512"\nhash = {q(mod["sha512"])}\n')
        name = f"{mod.get('folder', 'mods')}/{slug}-{mod['sha512'][:12]}.pw.toml"
        (folder / name).parent.mkdir(exist_ok=True)
        (folder / name).write_text(text)
        index += f'\n[[files]]\nfile = {q(name)}\nhash = {q(sha256(text.encode()))}\nmetafile = true\n'
    for filename, data in (inside or {}).items():
        (folder / "mods" / filename).write_bytes(data)
        index += f'\n[[files]]\nfile = {q("mods/" + filename)}\nhash = {q(sha256(data))}\n'
    for name, data in configs(mods).items():
        (folder / "config").mkdir(exist_ok=True)
        (folder / name).write_bytes(data)
        # "preserve" keeps the player's own file if there is one.
        index += f'\n[[files]]\nfile = {q(name)}\nhash = {q(sha256(data))}\npreserve = true\n'
    index_name = f"index-{sha256(index.encode())[:12]}.toml"
    (folder / index_name).write_text(index)
    (folder / "pack.toml").write_text(
        f'name = {q(NAME)}\nversion = {q(version)}\npack-format = "packwiz:1.1.0"\n\n'
        f'[index]\nfile = {q(index_name)}\nhash-format = "sha256"\nhash = {q(sha256(index.encode()))}\n\n'
        f'[versions]\nfabric = {q(loader)}\nminecraft = {q(minecraft)}\n')


def write_prism(path, pack, minecraft, loader, updater, pack_toml, feed=None):
    # Java on Windows can't open a file by a name with letters that the system's old character set doesn't have, and Prism names
    # the folder after the game, "PvP ⚔" for example. From the game's folder, where this runs, the name isn't needed. On other
    # systems that folder can be a link to another place. Windows splits the list at ";" and the others split it at ":", so each
    # finds what it needs in it, and nothing where the rest should be.
    updater_jar = '"../updater.jar;$INST_DIR/updater.jar;:$INST_DIR/updater.jar"'
    # The two Java options make small programs start faster.
    command = (f'"$INST_JAVA" -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -cp {updater_jar} dev.pneumono.updater.Updater {pack_toml} '
               '-jar "$INST_DIR/packwiz-installer-bootstrap.jar" --bootstrap-no-update '
               '--bootstrap-main-jar "$INST_DIR/packwiz-installer.jar" '
               f'--title "{NAME}" {pack_toml}')
    escaped = command.replace("\\", "\\\\").replace('"', '\\"')
    options = f"{JAVA_OPTIONS[minecraft]} {JAVA_ARCHIVE} -Dfabric.addMods=@{SHADER_LIST}"
    if not feed:
        # The client looks there for a new version while the game runs, so that the updater doesn't have to before every start.
        options += f" -Dpneumono.pack={pack_toml}"
    config = ("[General]\nConfigVersion=1.3\nInstanceType=OneSix\n"
              f"name={NAME} {pack}\n"
              f'OverrideCommands=true\nPreLaunchCommand="{escaped}"\n'
              f"OverrideJavaArgs=true\nJvmArgs={options}\n")
    components = {"formatVersion": 1, "components": [
        {"uid": "net.minecraft", "version": minecraft, "important": True},
        {"uid": "net.fabricmc.fabric-loader", "version": loader},
    ]}
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("instance.cfg", config)
        z.writestr("mmc-pack.json", json.dumps(components, indent=4))
        for name, data in updater.items():
            z.writestr(name, data)
        z.writestr("minecraft/", "")
        for file in sorted(feed.rglob("*")) if feed else []:
            if file.is_file():
                z.write(file, Path("feed", file.relative_to(feed)).as_posix())


def write_mrpack(path, pack, minecraft, version, loader, mods):
    # This file cannot set Java options, so a shader mod would load in every start. It comes without shaders.
    mods = {slug: mod for slug, mod in mods.items() if mod.get("folder") in (None, WITHOUT_SHADERS)}
    index = {
        "formatVersion": 1,
        "game": "minecraft",
        "versionId": version,
        "name": f"{NAME} {pack}",
        "files": [{
            "path": f"mods/{mod['filename']}",
            "hashes": {"sha1": mod["sha1"], "sha512": mod["sha512"]},
            "env": {"client": "required", "server": "unsupported"},
            "downloads": [mod["url"]],
            "fileSize": mod["size"],
        } for mod in mods.values()],
        "dependencies": {"minecraft": minecraft, "fabric-loader": loader},
    }
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("modrinth.index.json", json.dumps(index, indent="\t"))
        for name, data in configs(mods).items():
            z.writestr(f"overrides/{name}", data)


def build(version, jars, out, pack_url, release_url, private):
    lock = json.loads((HERE / "lock.json").read_text())
    for pack, entry in lock.items():
        check(pack, entry["mods"])
    updater = {name: fetch(url) for name, (url, _) in UPDATER.items()}
    for name, data in updater.items():
        if sha256(data) != UPDATER[name][1]:
            sys.exit(f"{name} is not the pinned file, stopping")
    updater[OUR_UPDATER.name] = OUR_UPDATER.read_bytes()

    shutil.rmtree(out, ignore_errors=True)
    release = out / "release"
    release.mkdir(parents=True)
    for pack, entry in lock.items():
        minecraft = pack.split("-")[0]
        if minecraft not in jars:
            continue
        loader = entry["fabric_loader"]
        data, own = own_jar(minecraft, version, jars[minecraft], release_url)
        prism = release / f"{FILE_NAME}-{pack}.zip"
        feed = out / "feed" / pack
        if private:
            # Relative to the game folder, so it works wherever Prism keeps the game.
            write_update_feed(feed, minecraft, version, loader, entry["mods"], {own["filename"]: data})
            write_prism(prism, pack, minecraft, loader, updater, "../feed/pack.toml", feed)
            continue
        (release / own["filename"]).write_bytes(data)
        mods = {"pneumono": own, **entry["mods"]}
        write_update_feed(feed, minecraft, version, loader, mods)
        write_prism(prism, pack, minecraft, loader, updater, f"{pack_url}/{pack}/pack.toml")
        write_mrpack(release / f"{FILE_NAME}-{pack}.mrpack", pack, minecraft, version, loader, mods)
    sums = "".join(f"{sha256(f.read_bytes())}  {f.name}\n" for f in sorted(release.iterdir()))
    (release / "SHA256SUMS.txt").write_text(sums)
    print(sums, end="")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("update")
    b = commands.add_parser("build")
    b.add_argument("--version", required=True)
    b.add_argument("--jar", action="append", required=True, metavar="MINECRAFT=JAR")
    b.add_argument("--out", type=Path, default=HERE / "build")
    b.add_argument("--pack-url", default=PACK_URL, help="where installed copies look for updates (for tests)")
    b.add_argument("--release-url", default=RELEASE_URL, help="where our own jar is downloaded from (for tests)")
    b.add_argument("--private", action="store_true", help="only make Prism files, with our jar inside")
    args = parser.parse_args()
    if args.command == "update":
        update()
    else:
        jars = {k: Path(v) for k, v in (j.split("=", 1) for j in args.jar)}
        build(args.version, jars, args.out, args.pack_url, args.release_url, args.private)


if __name__ == "__main__":
    main()
