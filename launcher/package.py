#!/usr/bin/env python3
"""Puts everything together that goes onto a player's PC next to the launcher, and makes the installer.

  package.py --jar 26.4.1=path/to.jar --jar 1.21.11=path/to.jar --exe target/release/Magma.exe

Afterwards target/files has the program, catalog.json (what the client is made of), our own jars in "client" and licenses.txt.
target/Magma-Client.msi installs all that, and target/launcher.json tells the launchers that are out there about it, once it is on the
branch "pack". That needs Windows with the WiX Toolset 3. Without --exe there is only the catalog and the jars, for trying the launcher out.

The list of mods comes from pack/lock.json, as for the packs for Prism, so there is only one list to keep.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
FILES = HERE / "target/files"
sys.path.insert(0, str(REPO / "pack"))
import build_pack  # noqa: E402

# How a game can draw, by the mod that does it. The texts are for people who choose between them.
DRAWERS = {
    "vulkanmod": ("vulkan", "Vulkan", "Vulkan is the fastest. Some mods can't run with it, for example Xaero's maps."),
    "sodium": ("sodium", "Sodium", "Sodium runs nearly every mod, for example Xaero's maps. Vulkan is faster."),
}
# "resource_major" in the file version.json inside of Minecraft's own jar.
RESOURCE_FORMATS = {"26.4.1": 104, "1.21.11": 75}
# The client can't do without these.
FIXED = {"pneumono", "fabric-api", "sodium", "vulkanmod"}
# The mods that crash next to VulkanMod. The client has the list too, for players who don't use the launcher.
CLASHES = REPO / "common/src/main/java/dev/pneumono/client/start/VulkanClash.java"
# Libraries for Windows' web view that come without a licence file. Theirs is in the folder "licenses".
NO_LICENSE_FILE = {"webview2-com", "webview2-com-macros", "webview2-com-sys"}


def drawer(pack, entry, own):
    # What nobody chose for the pack is only there because another mod can't start without it.
    chosen = {re.sub("^.*/|:.*$", "", mod) for mod in json.loads((REPO / "pack/mods.json").read_text())[pack]}
    # A mod that is only there for games with shaders doesn't count.
    mod = next(slug for slug in DRAWERS if entry["mods"].get(slug, {}).get("folder", "mods") in ("mods", "no-shader-mod") and slug in entry["mods"])
    name, title, text = DRAWERS[mod]
    clashes = re.findall(r'new Clash\("([^"]+)", "([^"]+)"\)', CLASHES.read_text()) if mod == "vulkanmod" else []
    if mod == "vulkanmod" and not clashes:
        sys.exit(f"Found no mods in {CLASHES}, stopping")
    mods = [{
        "slug": slug,
        "name": mod["name"],
        # "mc26.4-0.9.4-fabric" and "1.18.1+26.4.1-fabric" are only 0.9.4 and 1.18.1 for people.
        "version": re.sub(r"^mc[\d.]+-|[-+].*$", "", mod["version"]),
        "folder": mod.get("folder", "mods"),
        "filename": mod["filename"],
        "url": mod.get("url"),
        "size": mod["size"],
        "sha512": mod["sha512"],
        "fixed": slug in FIXED or slug not in chosen,
    } for slug, mod in {"pneumono": own, **entry["mods"]}.items()]
    return {
        "id": name,
        "name": title,
        "text": text,
        "loader": entry["fabric_loader"],
        "mods": mods,
        "config": {file.removeprefix("config/"): data.decode() for file, data in build_pack.configs(entry["mods"]).items()},
        "clashes": dict(clashes),
    }


def catalog(version, jars):
    lock = json.loads((REPO / "pack/lock.json").read_text())
    shutil.rmtree(FILES, ignore_errors=True)
    (FILES / "client").mkdir(parents=True)
    games = []
    for minecraft, path in (jar.split("=", 1) for jar in jars):
        data, own = build_pack.own_jar(minecraft, version, Path(path), "")
        (FILES / "client" / own["filename"]).write_bytes(data)
        own = {**own, "name": "Magma Client", "url": None}
        # The pack without anything after the version is the usual one.
        packs = sorted(pack for pack in lock if pack.split("-")[0] == minecraft)
        for pack in packs:
            build_pack.check(pack, lock[pack]["mods"])
        games.append({
            "id": minecraft,
            "resource_format": RESOURCE_FORMATS[minecraft],
            "java_options": f"{build_pack.JAVA_OPTIONS[minecraft]} {build_pack.JAVA_ARCHIVE}",
            "drawers": [drawer(pack, lock[pack], own) for pack in packs],
        })
    (FILES / "catalog.json").write_text(json.dumps({"games": games}, indent="\t") + "\n")
    for game in games:
        print(game["id"], ", ".join(f"{one['name']} with {len(one['mods'])} files" for one in game["drawers"]))


def licenses():
    """The libraries inside of the program want their licences to come along with it."""
    command = ["cargo", "metadata", "--format-version=1", "--locked", "--filter-platform=x86_64-pc-windows-msvc"]
    about = json.loads(subprocess.run(command, cwd=HERE, check=True, stdout=subprocess.PIPE).stdout)
    packages, graph = ({one["id"]: one for one in part} for part in (about["packages"], about["resolve"]["nodes"]))
    root = about["resolve"]["root"]
    todo, used = [root], set()
    while todo:
        if (one := todo.pop()) not in used:
            used.add(one)
            todo += [other["pkg"] for other in graph[one]["deps"] if any(kind["kind"] is None for kind in other["dep_kinds"])]
    texts = {}
    for package in sorted((packages[one] for one in used - {root}), key=lambda one: (one["name"], one["version"])):
        folder = Path(package["manifest_path"]).parent
        files = [file for file in sorted(folder.iterdir()) if re.match("licen[sc]e|copying|copyright|notice|unlicense", file.name, re.I) and file.is_file()]
        if not files and package["name"] not in NO_LICENSE_FILE:
            sys.exit(f"{package['name']} has no licence file. Put its licence into {HERE / 'licenses'} and its name into NO_LICENSE_FILE")
        # Many can be used under either of two licences. This is the short one.
        choice = " AND " not in package["license"] and [file for file in files if "mit" in file.name.lower()]
        for file in choice or files:
            texts.setdefault(file.read_text(errors="replace").strip(), []).append(f"{package['name']} {package['version']}")
    for file in sorted((HERE / "licenses").iterdir()):
        texts[file.read_text().strip()] = [file.stem]
    texts[(REPO / "common/src/main/resources/assets/pneumono/letters/ofl.txt").read_text().strip()] = ["Rubik, the font"]
    line = "\n\n" + "-" * 80 + "\n\n"
    (FILES / "licenses.txt").write_text("The launcher is made with these libraries and files of other people." + "".join(
        f"{line}{', '.join(dict.fromkeys(names))}\n\n{text}" for text, names in texts.items()) + "\n", encoding="utf-8")


def installer(version, setup):
    tools, parts = Path(os.environ["WIX"]) / "bin", setup.with_suffix(".wixobj")
    jars = ";".join(file.name for file in sorted((FILES / "client").iterdir()))
    values = [f"-dVersion={version}", f"-dFiles={FILES}", f"-dJars={jars}"]
    subprocess.run([tools / "candle", "-nologo", "-arch", "x64", *values, "-out", parts, "installer.wxs"], cwd=HERE, check=True)
    # These only want to hear that it is for one player, that it also replaces newer versions, and that it replaces every file.
    known = [f"-sice:{rule}" for rule in ("ICE91", "ICE61", "ICE40")]
    subprocess.run([tools / "light", "-nologo", "-spdb", *known, "-out", setup, parts], cwd=HERE, check=True)
    print(setup, f"{setup.stat().st_size / 1e6:.1f} MB")


def news(version, setup):
    """What the launchers that are out there look at."""
    data = setup.read_bytes()
    newest = {
        "version": version,
        "url": f"{build_pack.RELEASE_URL}/v{version}/{setup.name}",
        "size": len(data),
        "sha512": hashlib.sha512(data).hexdigest(),
    }
    FILES.with_name("launcher.json").write_text(json.dumps(newest, indent="\t") + "\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--jar", action="append", required=True, metavar="MINECRAFT=JAR")
    parser.add_argument("--exe", type=Path)
    parser.add_argument("--newer", action="store_true", help="also make target/newer.msi, the same as version 99.0.0, for try_setup.mjs")
    args = parser.parse_args()
    version = re.search(r"^version=(.+)$", (REPO / "gradle.properties").read_text(), re.M)[1]
    catalog(version, args.jar)
    if args.exe:
        licenses()
        shutil.copy(args.exe, FILES / "Magma.exe")
        setup = FILES.with_name("Magma-Client.msi")
        installer(version, setup)
        news(version, setup)
        if args.newer:
            installer("99.0.0", FILES.with_name("newer.msi"))


if __name__ == "__main__":
    main()
