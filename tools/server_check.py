"""Run one built jar on clean, real servers for every supported Minecraft version. Run before each release.

    python tools/server_check.py build/26.4.1/libs/pathweaver-0.10.0.jar C:/some/scratch/folder [case ...]

For each case it installs a Fabric server and starts it with the jar twice. The first time a few mobs walk around.
The second time hundreds do, with a single worker that cannot keep up, while the chunks under them unload and load
again. It exits non-zero unless workers found routes, nothing was logged as an error and both servers stopped
cleanly. Game tests cannot replace this: they run from Gradle's class path, not from the jar and the loader that
players have, and their chunks never unload.

What it does not show: a client, a big modpack, or whether routes are right. The game tests do the last one.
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

AGENT = {"User-Agent": "fabric-server-check/1.0"}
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
    # Nothing else may stay: with two PathWeaver jars there, whatever their names, the loader quietly picks one.
    for old in glob.glob(f"{folder}/mods/*.jar"):
        if os.path.basename(old) not in ("fabric-api.jar", "lithium.jar"):
            os.remove(old)
    shutil.copy(jar, f"{folder}/mods/pathweaver-under-test.jar")
    for old in ("world", "config"):
        shutil.rmtree(f"{folder}/{old}", ignore_errors=True)
    with open(f"{folder}/eula.txt", "w") as f:
        f.write("eula=true\n")
    with open(f"{folder}/server.properties", "w") as f:
        f.write(f"server-port={port}\nserver-ip=127.0.0.1\nlevel-type=flat\nview-distance=4\npause-when-empty-seconds=0\n"
                "generator-settings=" + json.dumps(FLAT) + "\n")


class Server:
    def __init__(self, folder, log, *java_options):
        self.log = f"{folder}/{log}"
        java = os.path.join(os.environ["JAVA_HOME"], "bin", "java")
        with open(self.log, "w") as out:
            self.process = subprocess.Popen([java, "-Xmx2G", *java_options, "-jar", "launcher.jar", "nogui"], cwd=folder, text=True,
                                            stdin=subprocess.PIPE, stdout=out, stderr=subprocess.STDOUT)
        deadline = time.time() + 180
        while "Done (" not in self.output():
            if self.process.poll() is not None or time.time() > deadline:
                self.process.kill()
                raise RuntimeError("the server did not start")
            time.sleep(1)

    def output(self):
        with open(self.log, encoding="utf-8", errors="replace") as f:
            return f.read()

    def say(self, *commands):
        self.process.stdin.write("".join(c + "\n" for c in commands))
        self.process.stdin.flush()

    def stop(self):
        """Stops it like an owner would, and returns what went wrong during its life."""
        try:
            self.say("stop")
            code = self.process.wait(60)
        except (subprocess.TimeoutExpired, OSError):
            self.process.kill()
            return ["the server did not stop by itself"] + self.errors()
        return ([f"the server ended with exit code {code}"] if code else []) + self.errors()

    def errors(self):
        bad = r"/(ERROR|FATAL)\]|Exception|threw an error|could not set up|Mixin.*WARN|pathweaver.*WARN"
        # Said now and then by the library that reads the computer's details for crash reports, with or without mods.
        harmless = "Failed to enumerate Processes"
        return [line for line in self.output().splitlines() if re.search(bad, line) and harmless not in line][:8]


def summon(count):
    return [f"summon {MOBS[i % len(MOBS)]} {2 + 3 * (i % 10)} -59 {(i // 10) % 31}" for i in range(count)]


def quiet(folder):
    server = Server(folder, "quiet.log")
    server.say("forceload add 0 0 31 31", *summon(30))
    time.sleep(25)
    server.say("pathweaver status", "pathweaver mobs", "pathweaver reload")
    time.sleep(2)
    problems = server.stop()
    text = server.output()
    routes = sum(int(n) for n in re.findall(r"used (\d+) \([\d.]+%\): route", text))
    if routes < 10:
        problems.append(f"only {routes} routes came from workers")
    shown = r"PathWeaver is|It can|Workers:|Searches sent|used \d|again on|no longer|Stays on"
    return problems, [line.split("]: ", 1)[-1] for line in text.splitlines() if re.search(shown, line)]


def busy(folder):
    with open(f"{folder}/config/pathweaver.json", "w") as f:
        json.dump({"configVersion": 4, "poolThreads": 1, "maxInFlight": 4096}, f)
    # Zombies hunting villagers that cannot die never stop asking for new routes.
    hunters = [f"summon zombie {1 + i % 30} -59 {1 + (i // 30) % 30} {{PersistenceRequired:1b,Invulnerable:1b}}" for i in range(900)]
    prey = [f"summon villager {2 + 3 * (i % 10)} -59 {2 + 3 * (i // 10)} {{Invulnerable:1b}}" for i in range(100)]
    server = Server(folder, "busy.log", "-XX:ActiveProcessorCount=2")
    server.say("forceload add 0 0 31 31", "gamerule max_entity_cramming 0", "time set midnight", *hunters, *prey)
    time.sleep(8)
    for _ in range(8):
        server.say("forceload remove all")
        time.sleep(2)
        server.say("forceload add 0 0 31 31")
        time.sleep(3)
    server.say("pathweaver status")
    time.sleep(1)
    problems = server.stop()
    return problems, ["busy: " + " ".join(re.findall(r"Searches sent[^\n]*|(?:searched again|no longer wanted) [^\n]*", server.output()))]


def run(name, jar, scratch, port):
    folder = f"{scratch}/{name}"
    install(folder, jar, CASES[name], port)
    problems, report = [], []
    for phase in (quiet, busy):
        try:
            wrong, shown = phase(folder)
        except (RuntimeError, OSError) as failure:
            wrong, shown = [f"{phase.__name__}: {failure}"], []
        problems += wrong
        report += shown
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
