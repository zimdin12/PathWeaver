"""Run one built jar on clean, real servers for every supported Minecraft version. Run before each release.

    python tools/server_check.py build/26.4.1/libs/pathweaver-0.10.0.jar C:/some/scratch/folder [case ...]

For each case it installs a Fabric server, starts it with the jar, spawns mobs, reads /pathweaver status and
stops it. It exits non-zero unless every server searched on workers and logged no error. Game tests cannot
replace this: they run from Gradle's class path, not from the jar and the loader that players have.
"""
import concurrent.futures
import glob
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.parse
import urllib.request

AGENT = {"User-Agent": "pathweaver-server-check (+https://github.com/Zimdin12/PathWeaver)"}
# name: (Minecraft, Fabric Loader, Fabric API, with Lithium). Oldest and newest of what people run.
CASES = {
    "26.1.1-oldest": ("26.1.1", "0.19.3", "0.145.4+26.1.1", False),
    "26.1.2": ("26.1.2", "0.19.3", "0.155.5+26.1.2", True),
    "26.2": ("26.2", "0.20.1", "0.161.2+26.2", True),
    "26.3-old-api": ("26.3", "0.19.5", "0.162.0+26.3", False),
    "26.3": ("26.3", "0.20.1", "0.170.0+26.3", True),
    "26.4": ("26.4", "0.20.1", "0.169.5+26.4.1", False),
    "26.4.1": ("26.4.1", "0.20.1", "0.170.0+26.4.1", True),
}
FLAT = {"biome": "minecraft:plains", "layers": [{"block": "minecraft:bedrock", "height": 1},
                                               {"block": "minecraft:dirt", "height": 3}]}
MOBS = ["zombie", "villager", "bee", "cow", "spider", "axolotl", "wolf", "piglin", "frog", "goat"]


def get(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=120).read()


def modrinth(project, game, number=None):
    query = urllib.parse.urlencode({"game_versions": json.dumps([game]), "loaders": '["fabric"]'})
    versions = json.loads(get(f"https://api.modrinth.com/v2/project/{project}/version?{query}"))
    return next(v for v in versions if number in (None, v["version_number"]))["files"][0]["url"]


def install(folder, jar, case, port):
    game, loader, api, lithium = case
    if not os.path.exists(f"{folder}/launcher.jar"):
        os.makedirs(f"{folder}/mods")
        installer = json.loads(get("https://meta.fabricmc.net/v2/versions/installer"))[0]["version"]
        files = {"launcher.jar": f"https://meta.fabricmc.net/v2/versions/loader/{game}/{loader}/{installer}/server/jar",
                 "mods/fabric-api.jar": modrinth("fabric-api", game, api)}
        if lithium:
            files["mods/lithium.jar"] = modrinth("lithium", game)
        for name, url in files.items():
            with open(f"{folder}/{name}", "wb") as f:
                f.write(get(url))
        # Fetched here because the launcher's own download can hang without a time limit.
        os.makedirs(f"{folder}/.fabric/server")
        listed = json.loads(get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))["versions"]
        meta = json.loads(get(next(v["url"] for v in listed if v["id"] == game)))
        with open(f"{folder}/.fabric/server/{game}-server.jar", "wb") as f:
            f.write(get(meta["downloads"]["server"]["url"]))
    for old in glob.glob(f"{folder}/mods/pathweaver*.jar"):
        os.remove(old)
    shutil.copy(jar, f"{folder}/mods")
    shutil.rmtree(f"{folder}/world", ignore_errors=True)
    with open(f"{folder}/eula.txt", "w") as f:
        f.write("eula=true\n")
    with open(f"{folder}/server.properties", "w") as f:
        f.write(f"server-port={port}\nserver-ip=127.0.0.1\nlevel-type=flat\nview-distance=4\npause-when-empty-seconds=0\n"
                "generator-settings=" + json.dumps(FLAT) + "\n")


def run(name, jar, scratch, port):
    folder = f"{scratch}/{name}"
    install(folder, jar, CASES[name], port)
    java = os.path.join(os.environ["JAVA_HOME"], "bin", "java")
    with open(f"{folder}/out.log", "w") as log:
        server = subprocess.Popen([java, "-Xmx2G", "-jar", "launcher.jar", "nogui"], cwd=folder, text=True,
                                  stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT)

    def output():
        with open(f"{folder}/out.log", encoding="utf-8", errors="replace") as f:
            return f.read()

    def say(*commands):
        server.stdin.write("".join(c + "\n" for c in commands))
        server.stdin.flush()

    try:
        deadline = time.time() + 180
        while "Done (" not in output():
            if server.poll() is not None or time.time() > deadline:
                return name, ["the server did not start"], output()[-1500:]
            time.sleep(1)
        say("forceload add 0 0 31 31", *(f"summon {mob} {2 + 3 * i} -59 {3 * j}" for i, mob in enumerate(MOBS) for j in range(3)))
        time.sleep(25)
        say("pathweaver status", "pathweaver mobs", "pathweaver reload", "stop")
        server.wait(60)
    except (subprocess.TimeoutExpired, OSError) as failure:
        return name, [f"the server broke off: {failure}"], output()[-1500:]
    finally:
        if server.poll() is None:
            server.kill()
    text = output()
    used = sum(int(n) for n in re.findall(r"used (\d+) \(", text))
    problems = []
    if used < 10:
        problems.append(f"only {used} searches were used from workers")
    problems += [line for line in text.splitlines() if re.search(r"/(ERROR|FATAL)\]|threw an error|could not set up|Mixin.*WARN|pathweaver.*WARN", line)]
    report = [line.split("]: ", 1)[-1] for line in text.splitlines() if re.search(r"PathWeaver is|It can|Workers:|Searches sent|used \d|again on|no longer|Stays on", line)]
    return name, problems, "\n".join(report)


def main():
    jar, scratch, *chosen = sys.argv[1:]
    names = chosen or list(CASES)
    failed = False
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        for name, problems, report in pool.map(lambda i: run(names[i], os.path.abspath(jar), scratch, 25700 + i), range(len(names))):
            print(f"== {name}: {'FAILED' if problems else 'passed'}")
            print("\n".join(["  ! " + p for p in problems[:8]] + ["  " + line for line in report.splitlines()]))
            failed |= bool(problems)
    sys.exit(failed)


if __name__ == "__main__":
    main()
