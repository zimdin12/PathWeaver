**The biggest update so far, and one file for Minecraft 26.1.1 to 26.4.1.** The heart of the mod is rewritten: simpler, sturdier, and at its best in big cities. In our test city with 1,900 villagers, ticks were about 30% shorter than without the mod.

New:

- Minecraft 26.4 and 26.4.1.
- One download for every supported version.
- `/pathweaver reload`, and a `/pathweaver status` in plain words.

Fixed:

- Bees find their way home again. They could forget their hive.
- Mobs always get their route, also when a search fails or takes long, or when their target keeps moving.
- Mobs keep walking while a new route is being found.
- Other mods' block rules that depend on the surroundings ("avoid this stove") now work.
- An error in one mod's movement rules no longer affects normal walking.
- `enabled: false` now switches everything off.

Settings:

- Your settings file is updated for you, and the old one is kept as `pathweaver.json.old`.
- Mobs no longer stop a block short of a moving target: `repathToleranceBlocks` now starts at 0.
- The route cache, the distance option and the compatibility check are gone. The first two did not help, and the check switched the mod off on most modpacks.
- If you had that check on (`compatibilityTier`; versions 0.3 and 0.4 did this by themselves), PathWeaver starts switched off and says so in the log. Set `enabled` to `true` to use it.
