**One file for Minecraft 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1.** The part that hands out searches is rewritten.

Fixed:

- Bees no longer forget their hive. A bee asks for a route home and looks at it right away. The search was still running, so the bee thought it could not get home and gave up on that hive. Every earlier version did this.
- Mobs no longer lose their route when a search fails or takes too long. The server thread searches instead.
- Mobs keep walking while a new route is being searched.
- Mobs whose target keeps moving always get a route.
- Other mods' block rules that depend on the world ("avoid this stove") now work.
- Repeated errors in one mod's movement rules no longer switch off normal walking too.
- `enabled: false` now switches everything off.

**Check your settings if you changed `compatibilityTier`, `trustedMods` or `overrideCompatibilityScan`.** The compatibility check is gone. It only knew exact versions of a few mods, and on a real modpack it switched everything off. If your settings file has it switched on (versions 0.3 and 0.4 did that by themselves), PathWeaver switches itself off once and says so in the log. Set `enabled` to `true` in `config/pathweaver.json` to use it without the check.

Also removed: the route cache and the distance option, because neither was shown to help. `repathToleranceBlocks` now starts at 0, because 1 made mobs stop a block short of a moving target. Your settings file is updated for you, and the old one is kept as `pathweaver.json.old`.

New: `/pathweaver reload`, and a `/pathweaver status` that accounts for every search in plain words.
