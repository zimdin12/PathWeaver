**Update if you run 0.9.0 on Minecraft 26.3.** It crashes the game with Fabric API 0.169.4 or newer.

Fabric API moved its path-type table into a new class in December. PathWeaver 0.9.0 expected it in the old
place, so the game crashed a few seconds after a world loaded, as soon as a mob looked for a path.

- 0.9.1 works with both the old and the new Fabric API.
- If Fabric API moves things again, PathWeaver now turns itself off, says so in the log, and mobs use
  normal Minecraft pathfinding. It no longer takes the game down.

Nothing else changed. A larger update with more fixes and Minecraft 26.4 support is next.
