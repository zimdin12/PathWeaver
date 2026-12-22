"""Publish one release to Modrinth from a release file.

    python tools/publish.py release/0.9.1+26.3.json            check everything, send nothing
    python tools/publish.py release/0.9.1+26.3.json --send     check, publish, read back

--send needs MODRINTH_PAT in the environment. Every check runs before the first byte is sent, and any
mismatch, before or after, exits non-zero.

The release file:
  versions   list of {number, title, game_versions, jar, sha256, commit, tree, changelog}
             tree is the clean checkout the jar was built in; commit must be on the public remote
  unfeature  version numbers that stop being featured once the new ones are up
  body       optional {new, live}: the page text to publish, and the file the live page must equal now
  summary    optional {new, live}: the same for the one-line summary
"""
import hashlib
import json
import os
import re
import subprocess
import sys

import requests

PROJECT = "ZQJOU3vB"
API = "https://api.modrinth.com/v2"
UA = {"User-Agent": "CasualZ/pathweaver-publish (+https://github.com/zimdin12/PathWeaver)"}
DEPENDENCIES = [
    {"project_id": "P7dR8mSH", "dependency_type": "required"},  # Fabric API
    {"project_id": "9s6osm5g", "dependency_type": "optional"},  # Cloth Config
    {"project_id": "mOgUt4GM", "dependency_type": "optional"},  # Mod Menu
]
ATTRIBUTION = re.compile(r"co-authored-by:.*(claude|anthropic)|claude-session:|generated with .*claude", re.I)


def fail(message):
    raise SystemExit(f"ABORT: {message}")


def text(path):
    with open(path, encoding="utf-8", newline="") as f:
        value = f.read().replace("\r\n", "\n")
    if not value.isascii():
        fail(f"{path} contains non-ASCII characters")
    if ATTRIBUTION.search(value):
        fail(f"{path} carries a tool attribution line")
    return value


def git(tree, *args):
    return subprocess.run(["git", "-C", tree, *args], capture_output=True, text=True, check=True).stdout.strip()


def call(method, path, **kwargs):
    response = requests.request(method, f"{API}/{path}", timeout=120, **kwargs)
    if response.status_code >= 300:
        fail(f"{method} {path} answered {response.status_code}: {response.text[:400]}")
    return response


def live():
    """The public listing, past the cache, without credentials."""
    fresh = lambda path: call("GET", path, headers=UA, params={"cb": os.urandom(4).hex()}).json()
    return fresh(f"project/{PROJECT}"), {v["version_number"]: v for v in fresh(f"project/{PROJECT}/version")}


def check_artifact(v):
    """The jar is the pinned bytes, from a clean checkout of a commit the public can read."""
    if len(v["title"]) > 64:
        fail(f"{v['number']}: the title is {len(v['title'])} characters, Modrinth allows 64")
    if git(v["tree"], "status", "--porcelain"):
        fail(f"{v['tree']} is not clean")
    if git(v["tree"], "rev-parse", "HEAD") != v["commit"]:
        fail(f"{v['tree']} is not at {v['commit']}")
    git(v["tree"], "fetch", "--quiet", "origin")
    if not git(v["tree"], "branch", "-r", "--contains", v["commit"]):
        fail(f"{v['commit']} is not on the public remote, so nobody could read the source of this jar")
    path = os.path.join(v["tree"], v["jar"])
    with open(path, "rb") as f:
        blob = f.read()
    if hashlib.sha256(blob).hexdigest() != v["sha256"]:
        fail(f"{path} is not the pinned jar")
    v["path"], v["sha1"], v["text"] = path, hashlib.sha1(blob).hexdigest(), text(v["changelog"])


def expected_versions(before, new, unfeature):
    """What every version on the page must look like afterwards: number -> (sha1, game versions, featured)."""
    wanted = {n: (v["files"][0]["hashes"]["sha1"], v["game_versions"], v["featured"] and n not in unfeature)
              for n, v in before.items()}
    wanted.update({v["number"]: (v["sha1"], v["game_versions"], True) for v in new})
    return wanted


def main(release_file, send):
    with open(release_file, encoding="utf-8") as f:
        release = json.load(f)
    new, unfeature = release["versions"], release.get("unfeature", [])
    for v in new:
        check_artifact(v)
    edits = {field: (text(release[key]["new"]).strip(), text(release[key]["live"]).strip())
             for key, field in (("body", "body"), ("summary", "description")) if key in release}

    project, before = live()
    for v in new:
        if v["number"] in before:
            fail(f"{v['number']} is already published")
    for number in unfeature:
        if number not in before:
            fail(f"{number} is not listed, so it cannot be unfeatured")
    for field, (_, current) in edits.items():
        if project[field].strip() != current:
            fail(f"the live {field} is not what this release expects; someone edited it")

    for v in new:
        print(f"{v['number']}  {v['game_versions']}  sha256 {v['sha256'][:16]}  commit {v['commit'][:10]}  '{v['title']}'")
    print(f"unfeature: {unfeature or 'none'}   page edits: {list(edits) or 'none'}")
    if not send:
        print("CHECKED. Nothing was sent.")
        return

    token = os.environ.get("MODRINTH_PAT") or fail("MODRINTH_PAT is not set")
    auth = {**UA, "Authorization": token}
    for v in new:
        data = {"name": v["title"], "version_number": v["number"], "changelog": v["text"],
                "dependencies": DEPENDENCIES, "game_versions": v["game_versions"], "version_type": "beta",
                "loaders": ["fabric"], "featured": True, "project_id": PROJECT,
                "file_parts": ["file"], "primary_file": "file"}
        with open(v["path"], "rb") as f:
            call("POST", "version", headers=auth, data={"data": json.dumps(data)},
                 files={"file": (os.path.basename(v["path"]), f, "application/java-archive")})
        print("uploaded", v["number"])
    for number in unfeature:
        call("PATCH", f"version/{before[number]['id']}", headers=auth, json={"featured": False})
    if edits:
        call("PATCH", f"project/{PROJECT}", headers=auth, json={field: value for field, (value, _) in edits.items()})

    project, after = live()
    found = {n: (v["files"][0]["hashes"]["sha1"], v["game_versions"], v["featured"]) for n, v in after.items()}
    wanted = expected_versions(before, new, unfeature)
    problems = [f"{n}: expected {wanted.get(n)}, the page shows {found.get(n)}"
                for n in sorted(wanted.keys() | found.keys()) if wanted.get(n) != found.get(n)]
    problems += [f"{v['number']}: the changelog differs" for v in new
                 if v["number"] in after and after[v["number"]]["changelog"].strip() != v["text"].strip()]
    problems += [f"the {field} differs" for field, (value, _) in edits.items() if project[field].strip() != value]
    if problems:
        fail("sent, but the public page does not match (it may be cached; re-read before acting):\n  "
             + "\n  ".join(problems))
    print("PUBLISHED and read back.")


if __name__ == "__main__":
    arguments = [a for a in sys.argv[1:] if a != "--send"]
    if len(arguments) != 1:
        raise SystemExit(__doc__)
    main(arguments[0], "--send" in sys.argv)
