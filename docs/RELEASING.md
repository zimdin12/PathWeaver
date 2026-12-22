# Releasing on Modrinth

| | |
|---|---|
| Page | https://modrinth.com/mod/pathweaver |
| Project id | `ZQJOU3vB` |
| Loader, channel | Fabric, beta |
| Dependencies | Fabric API `P7dR8mSH` (required), Cloth Config `9s6osm5g` and Mod Menu `mOgUt4GM` (optional) |

`tools/publish.py` does the whole release: it uploads the jar, stops featuring old versions, replaces the page text, and reads everything back. Do not edit the page by hand in between, because the tool refuses to overwrite a page that is not the one it expects.

## Before

1. Set `mod_version` in `gradle.properties` and add the version to `CHANGELOG.md`.
2. Commit and push. GitHub has to pass for every version, and `same-jar` too.
3. Build the jar in a clean checkout of that commit: `./gradlew build`.
4. Run that exact file:
   - `python tools/server_check.py <jar> <scratch folder>`: starts on seven real servers, from the oldest supported version to the newest.
   - `python tools/chase_check.py <jar> <scratch folder> 3`: mobs arrive as fast as without the mod. Takes three minutes. With fewer rounds the drowned sometimes fail by chance.
   - `python tools/bench.py <server copy> <jar>`: only when the page quotes new speed numbers.
5. Play with it.

## The release file

`release/<version>.json` says what goes up. Copy the newest one. Next to it go the texts it names:

- `changelog-<version>.md`: shown with the version.
- `body-<version>.md`: the whole project page. `live` has to be the file that is on the page now.
- `summary-<version>.txt`: the line under the title, at most 256 characters.

To change only the page, use `"versions": []` with `body` or `summary`.

`sha256` is the hash of the jar you tested, `commit` the commit it was built from, and `tree` the clean checkout. Titles can be 64 characters, texts are plain ASCII.

## Publish

```
python tools/publish.py release/<version>.json            checks everything, sends nothing
python tools/publish.py release/<version>.json --send     publishes and reads the page back
```

`--send` needs a Modrinth access token that may create versions and edit projects, in the environment variable `MODRINTH_PAT`. Make one on Modrinth under Settings, PATs. Never put it in a file here.

If it stops halfway, run the same command again. A version that is already up with the same file is skipped.

## After

- Tag the commit `v<version>` and push the tag.
- Look at the page in a browser. Links on it point at `master`, so what they show has to be merged there.

A version that people downloaded stays up. Fix a bad one with a new version, and stop featuring the old one.
