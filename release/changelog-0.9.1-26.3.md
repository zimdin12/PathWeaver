**Update if you run 0.9.0 on Minecraft 26.3.** It crashes the game with Fabric API 0.169.4 or newer.

Fabric API moved its path-type table into a new class in December. PathWeaver 0.9.0 expected it in the old
place, so the game crashed a few seconds after a world loaded, as soon as a mob looked for a path.

- 0.9.1 works with both the old and the new Fabric API on the default settings.
- If Fabric API moves that table again, PathWeaver turns its background searches off, says so in the log,
  and leaves the game running.
- If you set `compatibilityTier=AUDITED`: that tier only recognises Fabric API 0.162.0 on 26.3. With a
  newer Fabric API it does nothing and mobs use normal Minecraft pathfinding. 0.9.0 was the same.

Nothing else changed. A larger update with more fixes and Minecraft 26.4 support is next.
