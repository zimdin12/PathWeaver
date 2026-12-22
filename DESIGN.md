# How PathWeaver works

## The path of one search

1. A mob's AI calls `moveTo`, vanilla decides to recompute a route, or a villager-style brain wants to walk. The mixins in `mixin/` note which of these is running (`MobSearches.during`).
2. Deep inside that call vanilla reaches its real search, the innermost `createPath`. `MobSearches.takeOver` decides whether a worker takes it.
3. `PreparedSearch` copies what the search reads from the mob: where it stands and starts from, its path costs, step height, fall distance, and a second evaluator with the same settings. It collects the chunks, as vanilla does.
4. `WorkerPool` runs vanilla's own `PathFinder` on that copy.
5. At the start and the end of each tick the server thread collects finished searches, and `MobSearches.deliver` does with the route what the vanilla caller would have done.

A direct `createPath` call from an AI stays vanilla. That caller wants the path in its hands.

All of this happens only while the mob's own tick runs (`PathWeaverRuntime.isTicking`). A request from anywhere else is vanilla's from start to end, and a question from anywhere else never sets off a search. Lithium, for one, asks a mob for its route while the mob's chunk unloads. Using a route reads blocks, which there means loading chunks in the middle of unloading them, and that crashes the server.

## The rule that matters

**A mob that was told "yes, going there" gets its route.** Either the worker's route is used, or the server thread runs vanilla's search for it. That second case happens when

- the AI asks "are you done?" or "what is your route?" before the worker is finished (`owesAnswer`, `answerNow`);
- the search threw an error, took more than a second, or the mob is more than two blocks from where it started;
- the search met something only the server thread may ask.

Versions before 0.10 dropped the search in these cases. Bees gave up on their own hive that way, because their AI looks at the route in the line after asking for it.

A request is given up only when the mob no longer wants it: it stopped, died, got another route, or asked for something else. After two such changes of mind in a row the next search runs on the spot, so a fast-moving target cannot starve a mob of routes.

Every accepted search ends in exactly one `Outcome`, except those still out when the server stops. `/pathweaver status` counts them.

## What a worker may touch

A worker reads the world while the server thread changes it. A block read gives the old block or the new one. In the moment a section gets a kind of block it did not have, the read can fail with an error, and the search is done again on the server thread. What is not safe is taken out of the worker's hands:

| Shared thing | What the worker gets |
|---|---|
| The world's cache of block types | A new one per search (`PathfindingContextMixin`) |
| The mob's path costs, which two evaluators change during a search | A copy. The mob's own are put back at once (`PreparedSearch`) |
| Where the mob is, whether it stands or swims, its attributes | Read beforehand, including the first step of the search |
| Block entities, which a chunk may delete while looking them up | None. An open shulker box counts as a closed one (`PathNavigationRegionMixin`) |
| Fabric's table of block rules | A copy of every fixed rule. A rule that looks at the world ends the search with `NeedsServerThread` (`LandRules`) |
| Lithium's block counts per section | "Not safe to skip", so it looks at each block (`LithiumPathNodeCacheMixin`) |

`BlockChanges` remembers which blocks changed while searches were out. If vanilla would have recomputed the route for one of them, the mob uses the route and recomputes it soon after.

## When Fabric or Minecraft changes

At world start one worker looks up a block rule and checks that it got the copy. If a Fabric API update moved the table, that fails, and PathWeaver stays off with a message in the log. The hooks into Minecraft itself are required: if one is missing, the game stops at startup, because running with half of them is what loses routes.

## Tests

- `src/test`: the rules above, with the worker's timing controlled by the test.
- `src/gametest`: a real server. Every mob's route compared with vanilla's, and mobs that must arrive.
- `tools/server_check.py`: the finished jar on clean servers, from the oldest supported Minecraft and loader to the newest. Run it before every release. The mod is compiled against the oldest loader on purpose; see `build.gradle`.
