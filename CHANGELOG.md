# Changelog

## 0.10.0: rewritten core, and one file for every version

One jar now runs on Minecraft 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1.

### Fixed

- **Bees no longer forget their hive.** A bee asks for a route home and looks at it in the next line. The route was still on a worker, so the bee decided it could not get home and gave up on that hive. This was in every earlier version, and affected any mob whose AI does the same. Now a mob that looks for its route gets it there and then.
- Mobs no longer lose a route when a search fails, takes too long, or lands while they are in the air. The server thread searches instead.
- A mob keeps walking its old route while a new one is being searched. Before, it stood still for a tick.
- A mob whose target keeps moving gets a route after at most two replaced searches.
- When no route to a position exists, the mob stops, as in vanilla. Before, it kept its old route.
- Searches no longer change a frog's or axolotl's path costs while other code reads them.
- Workers no longer look up block entities or bring Lithium's block counts up to date, both of which changed shared data.
- An evaluator from a mod is only used on workers when all its settings can be copied. Before, some were copied with settings missing.
- A mod's block rule that looks at the world now works. Before, workers ignored it, or a whole group of mobs was switched off.
- Repeated errors in one mod's movement rules no longer switch off vanilla walking with it.
- "Off" now means off: no kept routes, no other changes.

### Removed

- **`compatibilityTier`, `trustedMods` and `allowModdedMobAsync`.** The check behind them only knew exact versions of a few mods, and on a real pack it switched everything off. If your settings file has it switched on (0.3 and 0.4 did that by themselves), PathWeaver switches itself **off** once and tells you in the log. Set `enabled` to `true` to use it without the check.
- The route cache and the distance option. Neither was shown to help.
- `maxResultAgeTicks`, `stalenessMoveThreshold` and `workerFailureWindowTicks`, now fixed at sensible values.

### Changed

- `repathToleranceBlocks` is now 0 unless you set it. The old default of 1 made mobs stop a block short of a moving target.
- `brainSinkAsync` is now called `villagerBrains`. Your settings file is updated for you, and the old one is kept as `pathweaver.json.old`.
- `/pathweaver status` accounts for every search once, in plain words. New: `/pathweaver reload`.
- The mod is about a sixth of its former size.

*Entries from here on mention documents that 0.10 removed, such as `ROADMAP.md` and `docs/evidence/`. They are all in the [0.9.0 sources](https://github.com/zimdin12/PathWeaver/tree/v0.9.0).*

## 0.9.1 for 26.3: Fabric API 0.169.4 and newer no longer crash the game

Fabric API 0.169.4+26.3 (2026-12-13) moved the land path-type map from `LandPathTypeRegistry` to
`LandPathTypeRegistryImpl`. The 0.9.0 mixin required the old location, so the class failed to load on the
first path search and took the server down.

The registration hooks now sit at the head of the public methods, and the lookup hook names both
locations. When a server starts, a worker thread makes one lookup to check that the hook is in place. If
it is not, PathWeaver stays off and says so.

Checked with the release jar on a clean 26.3 server: Fabric API 0.162.0 and 0.170.0 both dispatch and
install paths; with the lookup hook removed, the server runs and PathWeaver reports itself off.

## 0.9.0 — Correctness, one dependency less, and a setting that costs something

### Measured

Measured on the 26.1.2 build, on a 26.1.2 server; the evidence lives on the master branch.

**No regression, measured on the jar that ships.** The ladder against the 0.8.0 file from Modrinth and
against no mod, two rounds, the second reversed, with the machine's background load recorded: 0.9.0 is
0.8 to 4.7% faster than 0.8.0 at every busy rung in both rounds (below what the method resolves, so not
claimed), and saves 7.8%, 9.1% and 5.2% of tick at 2500, 5000 and 10000 zombies.
`docs/evidence/regression-2026-09-14/`. The same ladder on the build before the hot-path fixes below
measured 9.6%, 8.2% and 7.1% (`docs/evidence/regression-2026-09-13b/`); the fixes were predicted not to
move this benchmark and moved it by under 2 points in both directions. A first attempt on that build was
voided by load on the machine that nobody had recorded, and is kept. The method is in
`docs/PERFORMANCE-2026-09.md`.

**Distance LOD, in a scenario built to favour it.** 400 zombies 70 to 110 blocks from the player, terrain
changing among them every two ticks. With the mod's shipped settings and LOD switched on, 13 to 19% fewer
path searches dispatched and no measurable change in tick time, because those searches already ran off
the server thread. In a world whose terrain is not changing around distant mobs it does nothing at all.
Preregistered, and every prediction held. `docs/evidence/lod-fixed-2026-09-13/`.

The first LOD campaign is also kept, because it is how the defect below was found.
`docs/evidence/lod-2026-09/`.

### Evidence

36 witnesses, each a four-state run: green, then cause-specific red on reverting exactly the
production change, then green again on restoring it. 515 unit tests across 69 suites. Nine game-test
harnesses, one attempt each, no reruns. Both branches, re-run in full after the hot-path fixes.

### The per-node path stops charging searches PathWeaver does not take

Two hooks run once per node in every A* search on every thread. `PathWeaverThread.isWorker`,
`workerStepHeight` and `workerMaxFallDistance` were ThreadLocal reads, and on a server thread with many
thread-locals they spent their time in `ThreadLocalMap.getEntryAfterMiss`. The land path-type provider
lookup was a cancellable `@Inject`, which allocates a `CallbackInfoReturnable` on every call. Workers are
now `PathWeaverThread.Worker` and keep those values as fields; the lookup is a `@Redirect` on the one
`Map.get` in Fabric's method, and off a worker it is exactly that `get`.

Found in the client, chasing a report that spawning a cat or a monster made the game lag. That lag was
Enhanced Cats: every cat near a villager asks for a path every tick, on the client and the server, and
an estimated 88% of server-thread path requests came from it. PathWeaver was not the cause (the preregistered
prediction that it was failed), but the profiles showed synchronous search costing more with it than
without. Villager point-of-interest search as a share of tick, three runs per arm in each of two
series: 0.9.0 above every run with no PathWeaver in all six of its runs (24.1-30.2% against 19.7-23.5%),
both fixes 23.1, 23.3, 26.1%.

What does not stand: a number for how much of search time the hooks cost. Two instruments built for
that were refuted by their own controls, because the JIT moves the cost between frames from run to run,
and they are recorded as not working. The fixes are held in place by bytecode tests (no path from the
per-node checks to a ThreadLocal; no inject on the provider lookup), each with a four-state witness.
`docs/evidence/client-lag-2026-09-14/` on the master branch.

### Cloth Config is now optional

The mod needs Fabric API and nothing else. Cloth Config draws the settings screen; without it the mod
reads and writes the same `config/pathweaver.json`.

**This was green and still broke the server.** Dropping the declared dependency and the AutoConfig
base class was not enough: `CompatibilityTier` and `PathCacheMode` implemented
`SelectionListEntry.Translatable`, a Cloth GUI interface, so initialising `PathWeaverConfig` resolved
a GUI class and threw `NoClassDefFoundError` before the server finished booting. Every unit test
passed throughout and always would, because the test classpath has Cloth on it. Only booting a real
server without the library found it.

The distinction that made this invisible is worth writing down: the JVM silently drops an annotation
whose type it cannot resolve, so the `@ConfigEntry` annotations are harmless with Cloth absent, while
a missing *interface* is a hard failure. Same library, same file, opposite outcomes.

What now stands in for that boot is `NoClothOnTheServerPathTest`, which reads the compiled bytes of
the classes a server loads and refuses a `clothconfig2` reference in any of them, with `ClothScreen`
as a positive control so a silent search cannot pass for a clean one. The boot logs are in
`docs/evidence/no-cloth-2026-09/`.

The same boot found a second defect nothing else could: AutoConfig used to create the config file on
first run, and after the change nothing did. The mod worked perfectly and the file the project page
tells a server owner to edit was never written.

### Distance LOD (`lodEnabled`, off by default)

For a navigation beyond `lodMinDistanceBlocks` from every player, a path search is redone at most once
every `lodIntervalTicks` instead of vanilla's own once every 21. A mob that has just chosen a new
destination is never affected.

It ships off because it is the only thing in this mod that does not give a mob the path it would have
had anyway. Everything else is the same answer computed elsewhere; this one is that answer, later.

The decision lives in `RecomputeThrottle` as a pure function and the mixin is a pure adapter with
exactly two branches, which is the shape a test can pin. It is also the one guard in the mod that
fails **open**, because unlike everything else it guards vanilla's own action rather than ours.

**It was built on a mechanism vanilla does not have, and that is the interesting part of this
release.** The design said mobs re-run the whole search periodically, several times a second, and that
LOD would cut that to once every ten ticks. Reading the compiled `PathNavigation` instead of the
design note says otherwise:

```java
if (level.getGameTime() - timeLastRecompute > 20 && canUpdatePath()) { ...createPath... }
else { hasDelayedRecomputation = true; }
```

`recomputePath` is not periodic. It has exactly two callers in the entire game: `ServerLevel`
calls it when a block changes on a mob's route, and `PathNavigation.tick` retries it after a deferred
call. A mob in unchanging surroundings never reaches it. And vanilla already caps real searches at one
per 21 ticks per navigation, so the shipped default of 10 sat **under vanilla's own floor** and could
not remove a single search. The feature was armed with a number that did nothing, and the page
described it as halving the work.

Two fixes, and one of them was a second defect found on the way:

- The default is 40, and the clamp floor is now vanilla's period rather than a number chosen here, so
  an interval that cannot do anything is not accepted as armed.
- The hook kept its own tick counter, advanced whenever the throttle said yes. That counted *calls*,
  and vanilla answers most calls by deferring. It also swallowed the recompute that
  `pathweaver$rearmRecompute` re-arms after a failed async install, because our counter had already
  moved past it, leaving that mob on a stale route for the rest of the interval. The hook now reads
  vanilla's `timeLastRecompute` and `getGameTime` and keeps no field of its own.

**And a third, found by measuring it.** The preregistered LOD campaign
(`docs/evidence/lod-2026-09/` on the master branch) saw LOD remove more recompute work than its refresh floor allows.
Following that up found that the hook cancelled a refused refresh without setting
`hasDelayedRecomputation`, the flag vanilla uses to retry its own. So a throttled refresh was not
delayed, it was dropped, and a block changed once near a distant mob's route was never acted on. The
hook now marks the refresh pending before cancelling, exactly as vanilla does inside its 21-tick floor.
`LodDeferralGameTest` watches it in a running server, in its own harness: red on the tagged code, green
with the fix, red again with only that line reverted, green restored. The throttled refresh now arrives
at about tick 40, as the setting says.

What now stands in for the review that found the first two: `VanillaRecomputePeriodPinTest` reads the vanilla
bytecode and fails if Mojang moves the window that our constant, our clamp floor and the project-page
figures are all derived from. Watched red against a wrong constant before being trusted green.

Three more things went wrong while building it, all caught:

- The threshold used `<` where it needed `<=` on the squared distance, so a mob at exactly the
  configured distance was throttled one block early. The boundary test caught it.
- The adapter test could not fail. It asserted that a cancel call existed, and the mutation
  `if (tick < 0) ci.cancel()` passed it. The test was strengthened to count decisions rather than the
  mutation being softened, which is the temptation worth naming.
- The adapter test checked that the hook *asks* the throttle and never what it asks the throttle
  about, which is exactly the gap the counter defect lived in. It now pins both time values.

### Also in this release

- `/pathweaver status` no longer adds cache hits that saved nothing to the count of searches that did
  not run, and reports the capacity in use rather than the one in the settings file.
- Route sharing and the master switch now discard what was learned under the previous settings,
  including searches in flight when the switch moved.
- A finished search arriving at exactly `maxResultAgeTicks` is collected instead of being computed and
  thrown away.
- A result set aside for a villager is re-checked against a clock that moved backwards at collection
  time, not only on arrival.
- Every persisted setting is type-checked on read, derived from the settings themselves rather than a
  list that had already fallen behind three times.
- The Lithium audit pins the vanilla class it inspects by hash, like the other six.
- The route-sharing tooltip says what actually holds rather than "never a stale one".

### Not in this release

NeoForge. It was on the list because a competitor ships it, it is not blocked on the loader, and it
was still dropped: the compatibility gate is a 1107-line reader of `fabric.mod.json`, two of the seven
audits pin Fabric API modules with no NeoForge equivalent, and all nine game-test harnesses are Fabric
GameTest. That is a second gate rather than a port. The measurement behind the decision is in
`docs/NEOFORGE-0.9.0.md`.

## 0.8.0 — The villager release, and what it cost to get right

### Measured

Re-measured on the build that ships, after the route cache and the default changes landed: three
rounds of `brainSinkAsync=false` against `brainSinkAsync=true`, cache off in both, so the sink is the
only thing that moves. 231-jar dedicated server, 200 mobs across every evaluator family.

| | brainSinkAsync=false | brainSinkAsync=true |
|---|---|---|
| server-thread A\*, per run | 4244, 3536, 7328 ms | 2160, 1984, 2140 ms |
| MSPT, per run | 9.05, 6.86, 15.83 | 6.82, 5.68, 6.62 |

Medians: server-thread pathfinding **-49.6%**, MSPT **-26.9%**, and every run with the sink on beats
every run without it on both. Total pathfinding CPU across all threads falls 18% at the median, but
those ranges overlap, so treat that one as unproven.

The per-run spread is the more useful number and it is why it is printed rather than averaged away.
Without the sink the arena ran 6.86, 9.05 and 15.83 ms per tick; with it, 5.68, 6.82 and 6.62. The
claim this project makes is fewer spikes rather than a higher average, and that is what an unstable
column next to a tight one looks like.

Two rounds of numbers exist for this feature and they are not comparable to each other. The original
0.7.0 measurement, on a 222-jar pack before the cache and the default changes, put server-thread
pathfinding at **325 ms against 139 ms** (`120, 148, 148` against `288, 288, 400`). Different pack,
different arena, different build. Both are recorded rather than the flattering one.

It costs about **12% more CPU in total** to do that: 365 ms of pathfinding across all threads with
the sink on against 325 ms with it off. Moving work is not removing it. Earlier releases could not
have reported this, because every published profile sampled the server thread alone, which is the
one thread guaranteed to look better when the mod succeeds.

MSPT moved 5.25 to 5.13 ms with overlapping ranges on a server sitting at a tenth of its tick
budget, so this is a headroom result and not a throughput one.

This is also the first measurement of `brainSinkAsync` that exists. The benchmark on the project
page measures the master switch, and its population contained no brain-mob pathfinding at all: one
`Brain` frame totalling 4 ms and zero time in `MoveToTargetSink`. Those figures have been
re-captioned rather than deleted.

### The checked tier works on 26.2

`compatibilityTier=AUDITED` did nothing at all on 26.2. Every audit pinned 26.1.2 artifacts, so all
four refused on the version gate and all six movement families ran on the server thread. That had
been true since the port branch was created, and 0.6.1+26.2 shipped that way.

All four are re-derived against what 26.2 resolves. Three were pure hash drift whose shape proofs
already passed on the new bytes. `rabbit-pathfinding-fix` 1.4.0 changed mechanism rather than
drifting: `resetStuckTimeout` moved from an `@Inject` at TAIL to a `@ModifyConstant`. Its safety
argument is unchanged, because that argument is non-reachability from the worker's search closure
and is proved against the bytes either way.

Two real defects came out of doing it:

- **The audit enumerators silently skipped handlers they could not read.** They looked up one
  annotation descriptor and passed over every method that did not carry it, so an artifact with the
  pinned handlers plus an extra `@ModifyConstant`, `@ModifyVariable`, `@Overwrite` or MixinExtras
  injector satisfied the "modifies exactly two methods" count. The extra modification never entered
  the count meant to notice it. The class hash contained this for the artifacts pinned at the time;
  it would have bitten whoever next re-pinned, which was this work.
- **The scanner kept its own copy of an audited artifact's identity.** Re-pinning moved the pin and
  not the copy, and the scan then denied all six families on a branch that declares that artifact
  audited. It failed closed and was still wrong. On 26.1.2 the two spellings coincide, so nothing
  caught it there.

### Villager brains now path off-thread (`brainSinkAsync`, on by default)

Brain mobs — villagers, piglins, axolotls, frogs, allays, camels and about twenty other AI packages —
never call `moveTo`. Every path they walk went through one method that asks for a route and reads the
answer on the next line, so the mod could not see them at all. They were not being refused; they were
invisible. On a profile of the reference pack this was the largest slice of pathfinding left on the
server thread that could be moved.

They are now answered a tick later instead, off-thread. **That one tick is a real behaviour change**
and it is why this is a setting rather than unconditional: a brain mob sets off one tick after it
otherwise would. Nothing else differs — the path is handed back to vanilla's own reachability and
memory handling untouched.

The warden is **not** covered: its navigation builds a custom pathfinder, and dispatch requires the
stock one.

What this cost to get right, since the honest version is more useful than the confident one: seven
defects, found across four adversarial review rounds, every one of them mine. Deferring in the wrong
method made vanilla erase the mob's destination. Inferring whether a dispatch had happened gave the
wrong answer when one request superseded another, and handed a goal the route to somewhere the mob
had already abandoned. A collected path arrived without the bookkeeping that says where it leads. And
an unbounded deferral froze panicking animals — the way a burning animal reaches water is by
panicking — so the deferral is now capped at two ticks, after which vanilla answers immediately.

### Mobs can reuse each other's routes (`resultCacheMode`, measuring by default)

Two searches that agree on every input compute the same route. Running the second one is repetition,
not caution. So a finished route is now kept, and an identical later request is answered from it
instead of searching again.

"Identical" is the whole feature and it is strict. The key carries every read the vanilla evaluators
make from a mob during a search: the terrain cost for each path type, the exact position, the
bounding box, step height, fall distance, whether it is on the ground or in water, and the mob's own
class. It also carries the target set and the search's own limits. A route is refused if any block
changed along it while the search was running, and withdrawn if any block changes along it
afterwards. The mob gets exactly what its own search would have returned.

**Measured, on a 231-jar dedicated server, 200 mobs, fifteen runs across five arms.** Serving hits
took **46% off the server thread** against not having the mod installed at all (3024 ms to 1620 ms,
median of three) and dispatched **11% fewer searches** than the same build with the cache switched
off. Total pathfinding CPU across every thread rose 5.7% against not having the mod, which is the
price of moving work rather than removing it.

Being straight about the size of it: against the cache being off rather than absent, serving bought
2.9% of total pathfinding CPU and the run ranges overlap. That arena is 200 mobs walking corridors
continuously, which is close to the worst case for a key that includes the mob's exact position. A
world where mobs stand still more, at work sites or in a village, is the case this helps and it has
not been measured.

**It ships measuring rather than serving.** How often mobs really do repeat a search is a property
of your world, not of this code. On the default setting the cache is filled, every check runs, and
`/pathweaver status` prints how many searches could have been skipped, while every mob still searches
for itself. Measured hit rate on the benchmark population: **12 to 16%**, plus another 14% that
matched on everything except the mob's exact coordinates. Set `resultCacheMode` to Serve to spend
that; it takes effect immediately, no restart.

Measuring is nearly free, and it took a benchmark to make that true. The first version copied every
finished route into the cache whatever the mode, so the measuring arm ran **6.6% more total
pathfinding CPU** than the same build with the cache off, on three runs against three with no overlap
between them, and discarded every copy unused. Measuring now keeps the evidence and not the route:
the key, the tick, the position and the sections the route depended on, so a measured hit is checked
against the same terrain and age limit a served one would be. Re-measured against the fixed build,
the same comparison is **+0.6% with the ranges overlapping**.

Two things it does not do. It does not remember that a target was unreachable, which is the most
expensive kind of search and the one worth caching next. And a block change away from a route can
open a shorter way through that a reused route will not take; vanilla does not notice that either,
but it is a real difference and not worth hiding.

### Two defaults that were conservative by accident

- **Path reuse was switched off.** `repathToleranceBlocks` shipped at 0, which means the reuse never
  ran, so the cheapest available win was off unless you found the setting. It was 0 because a retired
  flag used to default it on elsewhere; the feature was advertised as working and was inert. It is 1
  now, which is the smallest value that does anything, and the reuse still only fires for a path that
  is valid, reaching, unfinished and not invalidated. This matters because the mod raises total A\*
  work by about 20% on a heavy pack: mobs that get paths move more, and re-path constantly.
- **Automatic worker sizing could produce a single worker.** `poolThreads` at 0 resolved to one
  quarter of your CPU threads, which is one worker on a four-thread machine, and one worker
  serialises every search behind the one in front. Results expire, so that queue becomes discarded
  work rather than slower work. The floor is two now. It is deliberately **not** half your cores: on
  a 32-thread machine the pool measured 99% idle at eight workers, and every extra concurrent search
  is another thread reading live chunk data.

### Also in this release

Seven parallel reviews — features, consistency, usability, architecture, wiring,
injection seams, and testing against claims — found a long tail. The ones a player or
operator would notice:

- **The log is quiet again on a healthy install.** The scan warned that N movement
  families had been forced to sync, nine to fourteen times per launch on a heavy
  pack, and then waived every one of them forty lines later. At the shipped default
  those warnings were all false. They are informational now, and say what happened.
- **Singleplayer players can run the diagnostics.** `/pathweaver` required permission
  level 2, so nobody on a world without cheats could run it — on a mod whose page
  tells them to. `status` is now open; `mobs` keeps a level, because it constructs
  every registered mob type in one tick.
- **`/pathweaver status` adds up again.** Once brain-sink results existed,
  `installed + discarded` silently stopped accounting for `dispatched`. Parked
  results are named on that line rather than folded into `installed`, which would
  claim a mob is walking a path it has not been given yet.
- **`/pathweaver mobs` no longer contradicts the running configuration.** It told
  operators that brain-driven movement stays synchronous by design, in the release
  that made it asynchronous by default.
- **A setting that claimed to need a restart, and did not.** `brainSinkAsync` was
  marked restart-required and is read live on every call.
- **A malformed config field is caught.** `brainSinkAsync` was the only setting with
  no strict type check, so `"brainSinkAsync": "yes"` would have been coerced silently
  while the same mistake in any other field was rejected loudly.
- **A compatibility hole closed.** A foreign mixin into `WallClimberNavigation`
  denied nothing, even though 0.6 began dispatching for wall-climbers.

Internal, and worth naming because the next release depends on it: the brain-sink
protocol moved out of the mixin into a plain class, so the liveness bound, the
deferral budget and all four decision paths are unit-tested instead of being
reachable only by spawning a villager and hoping. Four dispatch guards that every
test asserted the predicate of, and nothing asserted were CALLED, are now pinned —
one of them guards a documented permanent corruption of a mob's pathfinding malus,
and deleting it left the entire suite green.

### The shipping gate, and what was wrong with it

This feature set itself a gate: a game test covering the whole
`CANT_REACH_WALK_TARGET_SINCE` transition table. That test existed and had **never tested this
feature**. Its harness ran at `compatibilityTier=AUDITED`, where the development classpath denies
all six movement families, so the brain sink could not dispatch and every run recorded
`dispatched=0`. It was timing a vanilla villager, which is why it was flaky and why mutations of the
feature left it green.

It runs at `UNSAFE` now, records `dispatched=6`, and kills a mutation that removes the liveness
bound. The residual flake is measured, with the feature genuinely running for the first time, not to
be the feature: 8 runs of 10 pass with the sink on against a control at 6 of 8 with it off, and
doubling the tick budget did not change the rate.

The gate is **waived as blocking** and kept as an on-demand reproducer under `-PcantReachHarness`.
Waiving a gate this project wrote is a real cost, so the reasoning is recorded in `DESIGN.md` rather
than dropped quietly.


## 0.7.0 — Fewer wrong answers, and fewer places to hide one

Mostly defects. Twenty-odd of them, found by four parallel read-only hunts over the async, mixin,
gate and config packages, then by an adversarial review of the whole release diff.

### Player-visible

- **Mobs no longer freeze for up to a second after the world changes under them.** Vanilla nulls a
  mob's path, asks for a new one, and — because we answered a tick later — recorded a recompute that
  never produced a path. Both of its retry routes then stayed shut for twenty ticks on a mob standing
  still. It hands control back to vanilla now.
- **A goal can no longer be told a mob is reachable using a route to somewhere it abandoned.**
  During the one tick a search is in flight, `path` and `targetPos` name different destinations, and
  vanilla's own path-reuse check treats them as a pair. Direct queries got the stale route.
- **`AUDITED` now works on 26.1.1**, not only 26.1.2. The audits gate on the bytes they pinned rather
  than a version label; 26.1.1's pinned vanilla classes are byte-identical, and 26.2's are not, so
  that one still refuses.
- **Workers skip searches nobody wants any more** instead of computing them and throwing the result
  away.

### Fail-open defects, all live in 0.6.1

- A negative `workerFailureLimit` landed on the documented "never switch anything off" value,
  silently disabling the family-shutdown safety net while the GUI showed something legal.
- A config predating the tier setting inherited today's permissive default, upgrading an operator
  from "scan armed" to "waive everything" with no log line.
- `SafetyGate`'s denial set was public and mutable: any class on the classpath could clear every scan
  denial, including ones a FAILED scan installed, which no tier may waive.
- A mixin config registered after startup was invisible to the scan, because pathfinding classes are
  not transformed until a world starts. That was the one place where absent evidence produced ALLOW.
- One third-party jar with unusual capitalisation in its manifest could make the mod permanently
  inert, via a scan failure no tier can waive.
- `trustedMods: null` made the settings screen unopenable with no message.

### Reporting honesty

- `/pathweaver mobs` called a mob eligible when dispatch would refuse it.
- The status line claimed breaker-stopped families were "running anyway", contradicting a line three
  rows above it, and asserted uninspected code was running when none was.
- Both reporting sites printed the raw denial set size — `1` while five of six families were refused.
- A trimmed path was counted as a successful install, clearing the failure cooldown with no route in
  place.
- Requests left over from a previous session were divided into this session's dispatch total.

### Internal

The dispatch injection is 109 lines instead of 311, with its guard ordering now expressed as named
calls rather than instruction offsets. `PathNavigationMixin` is deliberately NOT split; the reasoning
is in `ROADMAP.md`.

375 unit tests, four game-test harnesses, and roughly thirty mutations compiled and observed to fail.
Three of those survived their first defence, including two tests of mine that passed for the wrong
reason.

## 0.6.1 — Notice, instead of predicting

PathWeaver had two modes: one that did nothing, and one that checked nothing.

The checked tier, `AUDITED`, asks *"did any mod touch this class?"* On a real modpack the answer is
always yes — 20 mods on the reference pack claim a watched pathfinding target — so it has left **0 of
187 mob types eligible since 0.3.0** on that pack with `trustedMods` empty, across five releases, and
the shipped default is `UNSAFE`, which performs no check at all. (On a lean pack the tier admits
everything on its own; that is the configuration this project's headline benchmark runs in. The
problem is not that it never works, it is that it never works on the packs the mod is for.) That tier is now **frozen**: it stays as a conservative escape hatch, and it
is no longer the answer. The reasoning, and the four independent ways the one attempt to fix it was
wrong, are in [ROADMAP.md](ROADMAP.md).

This release replaces prediction with detection.

### Added

- **A worker failure breaker.** A search that throws on a worker is counted against the movement
  family whose code ran. Past a windowed threshold that family stops dispatching for the rest of the
  session, and every mob in it paths on the server thread exactly as it would without this mod
  installed. Falling back to vanilla is the safe direction by construction, so the breaker cannot
  destabilise anything it fires on.
- **Failure attribution, which is the half that pays on every install.** The breaker may never fire —
  the reference pack ran 753 dispatches with zero search failures. The attribution fires on the
  *first* failure, needs no threshold, and turns a single rate-limited `WARN` into a block naming the
  family, the exception and, where it can, the mod. The honest limit is stated in the log itself: a
  mixin handler is merged into the class it targets, so an `@Overwrite` or an inlined `@Redirect`
  leaves nothing to attribute, and the block says so rather than printing an empty list.
- **Two settings**, `workerFailureLimit` (default 3) and `workerFailureWindowTicks` (default 1200,
  one minute). `workerFailureLimit=0` keeps dispatching no matter what and still counts and logs.
  **No `configVersion` bump**: the serializer throws on any version but 2, 1 or 0 and a load failure
  installs fail-closed defaults, so bumping it would have switched the mod off for every existing
  install. Both fields default in on an untouched config, verified on the real pack.
- **`/pathweaver status` now shows failures before they trip anything**, because the log block told
  operators the running total was there and it was not.

### Why the threshold is windowed

A counter that never decays converges on a certain trip given enough uptime, and this project's own
Lithium audit describes a concurrent-resize exception as an expected, contained event on the most
widely installed performance mod there is. Three of those over a fortnight is not an incompatibility;
three in a minute is. **A false trip is not a free no-op** — being vanilla is the thing the user
installed this mod to stop — so the window is what makes the mechanism affordable. A cumulative
backstop still catches a genuine slow leak.

### What this is not

A breaker sees **throws**. The corruption a user actually fears comes from a silent torn read that
returns the wrong block and never throws, and nothing here catches that. It is a smoke detector: it
does not stop the fire starting, it stops the house burning down and tells you which room it started
in.

### Fixed, found by reviewing the running code

- **A `workerFailureLimit` above 25 was silently capped.** The cumulative backstop was an
  unconditional `||` rather than a floor, so a setting that accepts up to 1000 tripped at 25 anyway,
  with nothing in the tooltip, the status line or the log admitting it.
- **The trip block named the threshold that had not fired.** A backstop trip printed the *window*
  rule, and the cumulative count underneath it, sending an operator to raise a setting that changes
  nothing.
- **A `VirtualMachineError` counted as evidence of an unsafe read.** On a 200-mod server an
  `OutOfMemoryError` is the likeliest throwable a worker will ever produce; three would have switched
  five families off and blamed whichever mods were on the frame.
- **A trip could outlive its server.** `shutdownNow()` does not wait, so a straggler worker past the
  threshold check installed its verdict into the *next* world — an inert movement family in a fresh
  world with no log line, because the one-shot report had already fired in the world before.
- **A cyclic cause chain spun a worker forever** during attribution.
- The two new config keys skipped the type validation every other integer key gets.

### Also

- `/pathweaver status` and `/pathweaver mobs` were `private static void (CommandSourceStack)` with no
  seam, so eight mutations inside them were invisible to every test. They now produce a `List<String>`
  the tests assert against.

358 unit tests (zero skipped), three game tests plus a dedicated end-to-end breaker harness, four
server harnesses, the client harness, and verification on the real 221-jar server pack: 184 of 187
eligible, 753 dispatched / 746 installed / 7 discarded, all six evaluator families node-for-node
identical to a synchronous oracle, and **no breaker output at all** — which is the correct result on a
healthy pack and the honest measure of this feature. Benchmarked against published 0.6.0 over six
interleaved runs on this exact jar: mean tick 50.003 ms vs 50.002 ms, p99 147.9 ms vs 144.9 ms. No regression.

Twenty-two mutations were compiled and observed to fail during development. Eight of them survived
their first defence, including both log blocks — the entire user-visible output of this feature was
deletable without a test noticing.

## 0.6.0 — Spiders, and diagnostics that tell the truth

*The diagnostics work below was briefly numbered 0.5.4 and held back rather than published: on its
own it added no capability, no coverage and no speed, and nobody should update a modpack for a
release that only stops the mod misreporting itself. It ships as part of 0.6 instead.*

### Coverage

- **Spiders path off-thread.** `WallClimberNavigation` overrides `moveTo(Entity, double)` without
  calling `super`, so the dispatch marker never ran for it and every spider chasing a player resolved
  its path on the server thread — while `/pathweaver mobs` counted spiders as eligible. Third
  instance of one mixin mistake; `NavigationOverrideCoverageTest` now derives the overriding
  navigation subclasses from Minecraft's own bytecode so a future one cannot silently opt out.

### The default now explains itself

- **The startup log says WHY `UNSAFE` is the shipped default.** It already warned that the denial had
  been ignored and that searches run alongside unaudited code. What it never said is the reason, which
  is what turns that from "this mod ships recklessly" into a trade an operator can evaluate: the
  checked tier denies every family on an ordinary modded pack — measured at **0 of 187 eligible mob
  types** on a 221-jar server pack — so shipping it as the default would ship a mod that does nothing. It is
  now stated as a trade, explicitly not as a safety claim, and followed by what to actually do: run it
  on a copy of your world, keep the setting if nothing looks wrong after a few sessions, switch to
  `AUDITED` and report it if something does.

### Diagnostics that agree with the gates

A cumulative review of everything since 0.5.0 and an adversarial concurrency bug hunt. The bug hunt
found **no blocker and no high-severity defect**, and said so explicitly rather than padding — the
epilogue pairing, the install-staleness checks, the evaluator clone, and the pool's generation
isolation were all attacked and held.

### Fixed

- **`/pathweaver mobs` called every land family eligible while dispatch refused all five.** Removing
  the command's early return so swim mobs stopped being under-reported had a cost nobody priced: the
  table is now printed in the one state where asking `SafetyGate.isAllowed` alone is wrong. Measured,
  not argued — `isAllowed(Walk)=true` against `canDispatch(Walk)=false`. The verdict consults the land
  registry, the command reads the live latch rather than a constant, and both halves are pinned by
  mutations that were compiled and observed to fail.
- **`deniedFamilies` meant two different things in two places.** On the same server in the same second,
  the startup log said `deniedFamilies=0` and `/pathweaver status` said `deniedFamilies=6`. Both were
  right — the log counts what is *enforced*, status counted what the scan *found* before the tier
  waived it — and one label with two meanings is the class of defect this release exists to end. Status
  now prints `deniedByScan=` and `enforced=` separately; the log keeps the name the README teaches.
- **A mob held back by its `PathFinder` was blamed on a mod, including when it was vanilla's.** The
  line named the class with `getSimpleName()`, which is empty for an anonymous class, so a real pack
  produced `navigates with , a mod-supplied PathFinder`. Naming it properly showed what it was:
  `Warden$1$1`, a `PathFinder` subclass **vanilla itself** constructs. It now falls back to the full
  name and says "a PathFinder subclass" rather than accusing a mod.
- **The command told operators that wall-climber chases stay synchronous** — in the release whose
  headline is that they no longer do.


- **The startup banner and `/pathweaver status` reported "ACTIVE, all six families" while five of the
  six were being refused every tick.** Dispatch consults Fabric's land path-type registry latch in
  addition to `SafetyGate`; the two reporting sites did not. On a pack where that verification fails,
  the mod announced itself fully active, `dispatched` rose only from squid and fish, and
  `/pathweaver mobs` said the opposite — the mod's own diagnostics contradicting each other on the
  first question an operator asks. All three reporting sites now answer through one predicate,
  `SafetyGate.canDispatch` — four, in fact: `/pathweaver mobs` was open-coding the same rule a fourth
  time.

  Precisely what is shared, because an earlier draft of this entry overstated it: dispatch does **not**
  call `canDispatch`. It evaluates `isAllowed`, then `requiresEmptyLandRegistry`, then the latch, as
  three separate steps. `canDispatch` is a *reconstruction* of that sequence for the reporting sites,
  and an unpinned reconstruction is exactly how this bug became re-introducible twice —
  `requiresEmptyLandRegistry` could be replaced with `return false` and `canDispatch` reduced to
  `isAllowed`, each leaving all 289 tests green. `SafetyGateDispatchParityTest` now asserts the
  reconstruction against the sequence over the whole input space rather than against itself, and the
  one-argument convenience wrapper that hid the call site is deleted rather than tested beside.

  The land-registry half covers all five land-derived families, not just the exact `Walk` class. This
  is the third time a diagnostic has been caught disagreeing with what the gates actually do.
- **A setup failure before registration was swallowed entirely — no outcome, no counter, no log.**
  Everything from the attribute captures through the evaluator clone runs before the request reaches
  the sink, and the catch only recorded an outcome if it had. A deterministic failure there meant the
  mod did nothing, forever, while reporting itself as working. It is now counted whether or not
  registration happened — as `SETUP_FAILED` when the request had already
  been counted as dispatched and `SETUP_FAILED_PRE_DISPATCH` when it had not. The split is at
  `markDispatched`, not at registration — those are different events, and choosing on the wrong one
  left a single outcome that was simultaneously "wasted dispatched work" and "not part of
  dispatched". Logged once per server session. The reachable trigger is a
  third-party evaluator whose no-argument constructor throws when invoked outside its own
  construction path: `canClone` proves a constructor resolves, never that it runs.
- **The coverage contract treated an omitted `require` as safe.** ASM only visits values that are
  present, so `require` arrived as null whenever it was left out — and null was read as fine. What
  makes omission safe is `injectors.defaultRequire: 1` in the shipped config, which the test read for
  the mixin list and never consulted for this. It now resolves `require` the way Mixin does. (That was
  verified by hand-mutating the config both ways during development; it is not pinned by a shipped
  test, and saying otherwise here would have been a claim the repo does not support.)
- **That contract's declared side was gated on a literal `Mob` receiver.** Every entity call in all six
  evaluators does have owner `Mob` on 26.1.2 — verified — but a version emitting the same call with a
  `LivingEntity` static type would have emptied the declared side and left every assertion in the
  class passing over a live attribute race.
- **Both worker `ThreadLocal` captures now happen inside the `try`.** Only an `OutOfMemoryError` could
  have separated them, but the residue is the exact failure both javadocs warn about: a step height
  left published on a pooled thread and inherited by the next mob scheduled onto it.
- **The banner blamed the compatibility tier for refusals it did not cause.** A family failing only
  the clone check got the full "you opted into AUDITED" lecture and advice to edit `trustedMods`,
  neither of which would have changed anything.

### Documentation that was actively wrong

- `DESIGN.md` §3 still said flying and amphibious evaluators were ineligible. They have been the
  default async path since 0.4.0. Anyone auditing the threading story from that file would have
  concluded axolotls, turtles, drowned, frogs and every flying mob were synchronous.
- The recompute seam's javadoc claimed vanilla has two outcomes. It has four, and the whole table is
  now written out — including the exit where a claim **is** still dropped, which is recorded as
  roadmap 2g rather than papered over. That is not a regression (0.5.0 dropped it on all three
  branches) and re-applying it there is precisely the 0.5.1 bug, so it needs the request to carry its
  origin rather than a widened condition.
- A javadoc describing `rollbackOptimisticTarget` was sitting above `abortFailedInstall`. Two more of
  the same: a javadoc in `RequestOutcome` and one in `PWNavigation` each sat directly above *another*
  javadoc, documenting nothing, and an `@param dispatchCounted` named a parameter that had been
  replaced by `stage`.
- **The README's eligibility numbers were measured with the wrong instrument.** It quoted 187 of 187
  at the shipped default, from a harness that never inspects the `PathFinder` a mob actually holds.
  `/pathweaver mobs` — the thing a user can run — says **184 of 187**, holding back the two spiders and
  the warden. Nothing regressed; the old number was optimistic. Every figure in that section has been
  re-measured on 0.6.0 and the claim that 0.4.0 dispatched the first third-party evaluator is
  withdrawn: it never dispatched, and direct measurement now says so.
- **The release page claimed path equivalence for "all seven evaluator families".** There are six, and
  the seventh row in the harness output is a spider whose third-party `PathFinder` means it never
  dispatched — so its "IDENTICAL" compared a synchronous path with itself. The claim also read as a
  proof where the README says, correctly, that this is one static scenario per family and that flying
  equivalence is not guaranteed by the design at all. Corrected in the README, the changelog and the
  Modrinth page. (The underlying result is real and is new: until 0.6.0 only Walk and Swim had an
  oracle comparison, and all six now have one.)
- **The `AUDITED` + all-nine-trusted row was quoted without the setting it was measured under.**
  `allowModdedMobAsync` defaults to false, and at that tier the origin gate then refuses 98 of the
  pack's 187 mob types. The honest pair is **86 of 187** at stock settings and 184 with the bypass on.
  The old row said 185, then 184, and never said which.
- `tools/scan_pack.py` counted mixin configs rather than mods in its totals line, and counted
  **PathWeaver itself** among the mods claiming a pathfinding target — printing 22, then 21, where the
  README says 20. The documented figure was only reproducible on a directory with PathWeaver deleted
  from it, which is not a directory anyone has. It now counts distinct third-party mods.
- `PLAN.md` was a 0.2.3 artifact sitting in the repo root, whose "Future boundary" section stated no
  engine work remained after 0.2.2 — beside a roadmap describing 0.6 through 1.0. Archived to
  `docs/PLAN-0.2-archive.md`. `DESIGN.md`'s product decision still said "hold publication", reversed
  at 0.3.0 and four releases ago.

### Added

- **A worker-reachability analysis** (`src/test/java/dev/pathweaver/reach/`), the first step of the
  0.6 plan to replace hand-written hazard lists with derivation. **It is a discovery aid, not
  evidence.** An earlier draft of this entry cited it as corroborating that no attribute hazard
  remains; a review showed it silently truncated in three places that contradicted its own stated
  guarantee. Those are fixed — it now resolves interface defaults, records every truncation instead
  of swallowing it, and no longer maps a receiver onto a type that does not implement it. The numbers
  moved from 1,735 reachable / 0 unresolved / 12 hazards to 2,060 / 168 / 45, which is what an honest
  version of the same walk looks like. Details in `docs/ROADMAP-0.6-archive.md` §6. It found no unknown bug. What building it taught is
  recorded there too: the naive version is useless rather than imprecise, reporting 1,220 hazards
  including the client renderer.
- **`tools/scan_pack.py`**, which measured why `AUDITED` leaves nothing eligible: 20 mods in a real
  221-jar server pack claim a watched target, any one of which denies everything, and 14 have no audit.
  Nine of those 14 touch only `BlockBehaviour$BlockStateBase` and are not pathfinding mods at all. The
  tool over-approximates on purpose — it reads mixin configs, not what the injected code reaches — so
  it flags five that PathWeaver's own scanner clears. The scanner names nine blockers on this pack; the
  nine that touch only `BlockStateBase` are a *different* nine, which is confusing enough to be worth
  saying out loud.
- ASM is now an explicit test dependency instead of arriving through `fabric-loader`.

318 unit tests (zero skipped), three game tests, four server harnesses, the client harness, a
benchmark showing no change against 0.5.3, and verification on a real 221-jar server pack in four
configurations: `AUDITED` with nothing trusted (0 of 187 eligible, nine mods named); `AUDITED` with
those nine trusted at stock settings (86 of 187 — the origin gate refuses 98 mod-added mob classes);
the same with `allowModdedMobAsync=true` (184 of 187, nothing enforced, 732 searches installed); and
the shipped `UNSAFE` default (184 of 187, 755 dispatched / 749 installed / 6 discarded on the
shipping jar, with no PathWeaver exception in any run). With the world held still, all **six** evaluator families produced node-for-node
identical routes to a synchronous oracle — one scenario each, which is evidence and not proof, and
which for flying mobs the design does not guarantee (README, *What is unproven*).

## 0.5.3 — The branch the fix did not reach

Review of the shipped 0.5.2. It found that the release's headline fix was correct about the branch it
covered, silent about a third one, and shipped with no test that executed it at all.

### Fixed

- **`recomputePath` has three exits, and 0.5.2 handled two.** The bytecode is
  `canUpdatePath()` → `ifeq` (no recompute) → `getfield targetPos` → **`ifnull` → return** →
  `path = null` → `createPath`. 0.5.2 moved the claimed-target re-apply into the wrap on
  `createPath`, which is correct for the recomputing branch and unreachable on the `targetPos == null`
  early return. When the pre-dispatch target was null — an idle mob handed its first destination
  asynchronously — the supersede rolls `targetPos` back to null, vanilla returns without recomputing,
  and the claim is dropped: the mob is left with neither a path nor a target while its goal was
  already told the move succeeded. It re-issues after its own cooldown, so this is a stall of a few
  ticks rather than 0.5.1's indefinite stale path, but it is a stall PathWeaver caused.
  The re-apply is now also done at the guard, conditioned on `path == null` — which is not a
  heuristic but the precondition of the 0.5.1 bug, negated: vanilla's reuse short-circuit is
  `path != null && !path.isDone() && targets.contains(targetPos)`, so with no path installed there is
  no route for a re-applied target to contradict.

### Changed

- **The recompute seam now has tests that can fail.** 0.5.2's replacement game-test assertion was a
  four-way disjunction beginning with `getPath() == null`, and in that fixture the path *is* null — so
  it short-circuited on its first term and passed whether the claim was re-applied or not. This was
  proven by reintroducing 0.5.1's bug and watching all three game tests pass. Separately, no test in
  the repo executed the wrap's re-apply at all: the claim field was left at its default `null`
  everywhere, so the headline fix of 0.5.2 shipped with zero coverage.
  There are now two arms — one per branch — and unit coverage of the wrap itself. All of it is
  mutation-tested: reintroducing 0.5.1's behaviour fails the installed-path arm, and reverting to
  0.5.2's fails the no-path arm.
- **The coverage contract keys on full call signatures and requires redirects to bind.** It compared
  bare method names, so a `@Redirect` whose target named the wrong owner (`LivingEntity` for `Mob`) or
  the wrong descriptor counted as covering a site it could never bind to — and with `require = 0` that
  is behaviourally identical to deleting the mixin, which is the failure this contract exists to
  catch. Owner and descriptor are now compared, and every confined-read redirect must declare
  `require >= 1`. Both forgeries are mutation-tested.
- `FlyNodeEvaluator`'s `getRandom()` read gained the non-vacuity pin the other two hazards already
  had; without it, deleting that name from the list *and* its redirect shrank both sides of the
  comparison symmetrically and stayed green.

### Not changed, and stated

`Mob.getPathfindingMalus()` reads the live malus map from a worker while `AmphibiousNodeEvaluator`'s
prepare can write it on the main thread — reachable because a synchronous search can run for a mob
that already has an async one in flight. It is an `EnumMap`, so the worst case is a stale float rather
than structural corruption, and it is already admitted in `DESIGN.md` as a live read. It is now an
explicit 0.6 item rather than a sentence in prose: it is the largest live-mob read still crossing the
thread boundary and no test pins it.

274 unit tests, four server harnesses, the client harness.

## 0.5.2 — What the guard did not cover

Review of the 0.5.1 hotfix. It found that the hotfix was incomplete, that one of its fixes was a
regression, and that the test written to prevent recurrence could catch neither failure.

### Fixed

- **A second attribute-backed read-modify-write is still in the A* loop, and it affects all six
  families.** `WalkNodeEvaluator.tryFindFirstGroundNodeBelow` — reached from `getNeighbors` via
  `findAcceptedNode` — calls `Mob.getMaxFallDistance()`, which for a mob with a target reads
  `getMaxHealth()`, which is `getAttributeValue(MAX_HEALTH)` → `AttributeInstance.getValue()`. The
  same `if (dirty) { cachedValue = calculateValue(); dirty = false; }` over plain non-volatile fields
  that `maxUpStep()` hides. Worse reach than the 0.5.1 blocker: it is declared by `WalkNodeEvaluator`
  itself so every admitted family hits it, and it fires exactly when a mob is chasing something. The
  corrupted value is the mob's cached max health.
- **0.5.1's own fix was a regression on the branch where vanilla does not recompute.** The re-apply of
  the claimed target ran at the `canUpdatePath()` injection point, which is upstream of the branch. On
  the false branch — a ground mob mid-jump — vanilla jumps straight to setting
  `hasDelayedRecomputation`: it never reads `targetPos` and never nulls `path`. So the re-apply left
  `targetPos` naming the claimed destination while `path` still held the route to the old one, and the
  next request for that destination hit vanilla's reuse short-circuit and was handed the stale path,
  self-sustainingly. That is precisely the pairing `rollbackOptimisticTarget` exists to prevent. The
  re-apply now happens inside the wrap that runs only where vanilla actually recomputes.
- **The game-test assertion added in 0.5.1 pinned that regression as correct.** It asserted the
  claimed target survived on the airborne branch — where vanilla acts on nothing. It now asserts the
  opposite invariant: when vanilla does not recompute, `targetPos` must not be left naming a
  destination the installed path does not lead to.

### Changed

- **`LiveMobReadCoverageContractTest` is rewritten to be structural.** 0.5.1's version keyed on class
  *names* against a hand-written literal, so it would have stayed green if the new mixin were deleted
  from `pathweaver.mixins.json`, and it could not detect a second read in a class already on the list
  — which is exactly what `getMaxFallDistance` was. Coverage is now keyed on the
  *(declaring class, declaring method, called method)* triple, and the covered side is read out of the
  `@Redirect` annotations of the mixins actually listed in the shipped config, via ASM — Mixin's
  annotations are `RetentionPolicy.CLASS`, so reflection sees none of them and a reflective version
  would have compared a populated set against an empty one. Both failure modes are mutation-tested.

### Known limitation, stated

The list of read *names* considered hazardous is still hand-maintained. The structural version walks
the call graph for the two real sinks — `AttributeInstance.getValue()` and `RandomSource` — instead of
naming their callers, and would have found both of these bugs without being told what to look for.
That is the top item on the 0.6 roadmap, and until it exists this list is the thing most likely to be
incomplete.

270 unit tests, four server harnesses, the client harness.

## 0.5.1 — The half-fixed race

Hotfix for 0.5.0, published the same day. Two independent reviews of the shipped code found a
blocker and a behavioural bug that eight earlier rounds had missed.

### Fixed

- **`Mob.maxUpStep()` was still being called from worker threads by four mob families.** 0.5.0's
  `WalkNodeEvaluatorMixin` redirects the two calls inside `WalkNodeEvaluator` and its javadoc declares
  the attribute race eliminated. It was eliminated for two of the six admitted families.
  `AmphibiousNodeEvaluator` **overrides** `getNeighbors` and makes its own `maxUpStep()` call at
  offset 72 of its own bytecode, and a mixin transforms only its target class — so axolotls, turtles,
  drowned and frogs kept racing a read-modify-write on non-volatile attribute state from inside the
  A* loop. `require = 1` passed on `WalkNodeEvaluator` and said nothing about the subclass.

  Fixed by `AmphibiousNodeEvaluatorMixin`, and guarded generally: `LiveMobReadCoverageContractTest`
  now scans every allowlisted evaluator for live-mob reads it *declares itself* and fails unless a
  mixin exists for that exact class. A seventh evaluator, or Mojang moving a call into a subclass,
  now breaks the build instead of going quiet.
- **A recompute discarded a movement request the caller had been told succeeded.** The supersede in
  `pathweaver$supersedeBeforeRecomputeGuard` rolls the optimistic `targetPos` back to its pre-dispatch
  value — and vanilla reads `targetPos` two bytecodes later to decide where to recompute. So a mob
  that had just accepted a move to A re-pathed to the destination it had abandoned, silently. The
  claimed destination is now preserved across the supersede, pinned by the routing game test.
- **The startup report printed a false family count.** `"PathWeaver is doing NOTHING on this pack.
  All N movement families…"` printed the size of the *denial set*, not the number of families — and
  `isDenied` matches with `isAssignableFrom`, so denying `WalkNodeEvaluator` alone blocks five
  families while the set size says one. A pack denying only Swim announced that nothing was running
  while five families dispatched. It now asks the gate per family and reports partial states.
- **The land-registry diagnostic counter is a `LongAdder` rather than an `AtomicLong`, and this turned
  out to be the largest single performance change the project has measured.** Fabric injects that
  lookup once per block position a search examines, so every worker in the pool was contending on one
  cache line thousands of times per search. Isolated by rebuilding 0.5.1 with only the counter type
  reverted and running the same benchmark arm:

  | | dispatched | admission refused | installed | p99 |
  |---|---|---|---|---|
  | `AtomicLong` | 56,920 | 68,454 | 83.1% | 380 ms |
  | `LongAdder` | **95,865** | **11,190** | **99.0%** | **151 ms** |

  Worker throughput rose ~69% and admission refusals fell ~84%, because the bottleneck was never the
  A* — it was every worker queueing behind one contended cache line. It cost TPS nothing either way;
  what it cost was results arriving late enough to be refused admission. Predicted by review as
  "hurts worker throughput, which shows up as later results and a worse install ratio", which is
  exactly what the control run shows.

### Documentation

- **DESIGN.md §9 carried a 0.2.2-era micro-benchmark reporting the mod as a net loss** (2.927 ms OFF
  vs 3.012 ms ON). It described the *rejected* engine of §8, was labelled "not a user-real benchmark"
  with "noisy pairs", and sat unchanged for three releases — long enough that a senior reviewer read
  it as the project's performance evidence and concluded the mod does not pay off. Replaced with
  measurements from the shipped jar, including what they do *not* establish. §1–§7 are now marked as a
  0.2.x record; they still claimed flying and amphibious were ineligible.
- `EvaluatorCloner`'s no-arg guard was commented as though it refused to rebuild a subclass carrying
  its own state. It does not — the fallback reaches the same constructor — and it could not, since
  every land evaluator declares scratch fields. The comment now describes what it actually does and
  names the real limitation.
- **New §13 records a known gap rather than patching it badly.** A recompute-originated dispatch
  leaves the mob pathless for a tick, because vanilla nulls `path` before calling `createPath`.
  Returning the pre-null path was implemented, and broke the exact-Swim witness: a non-null
  `this.path` re-enables the vanilla reuse short-circuit and Feature B elision on a seam where neither
  may fire. The correct fix needs the request to carry its origin, which belongs in a release that can
  be soaked.

### Measured

`repathToleranceBlocks` swept at 0/1/4/8, two runs each, order-reversed: **no measurable effect on
tick time.** A first pass appeared to show `1` as clearly worst, which turned out to be a single
outlier run inflating a mean over n=2.

268 unit tests, four server harnesses, the client harness, and an amphibious session run at
`repathToleranceBlocks=1`: 28,648 dispatched, 28,625 installed, **0 cost drift over 288 checks**.

## 0.5.0 — Works on arrival

### Changed

- **The default `compatibilityTier` is now `Unsafe`, so out of the box PathWeaver runs other mods'
  uninspected pathfinding code on worker threads.** This is a risk decision and not a small one, so
  the reasoning is stated rather than buried. `Audited` honours individual bytecode audits and one
  bounded call sample; any mod outside that evidence denies every movement family. On a 222-mod pack
  that left **0 of 187** mob types eligible, and it has been 0 since 0.3.0 — no release has improved
  it, because the limit is other mods touching block state, not anything this mod can fix. Shipping
  `Audited` shipped something indistinguishable from broken.

  What is being accepted: uninspected third-party code runs on worker threads. The most likely
  failure is quiet — a wrong path or a torn read, which a user will probably never report — but it is
  not the only possible one. Nothing has been proven about code that was never inspected, so a crash
  or a corrupted world is not excluded, only less likely. Nothing in this release is evidence that it
  is safe. It is a trade of an unproven risk for a mod that works on arrival.

  Unchanged and still one setting away: `compatibilityTier=Audited` for full checking, and
  `trustedMods` for naming individual mods rather than waiving everything. The startup `WARN` block
  still fires, so this is never silent — and it now names the mods in the block itself; see below.

### Fixed

- **A config carrying the retired `overrideCompatibilityScan: false` no longer migrates to
  `Unsafe`.** That key meant "do not bypass the compatibility scan", and the migration resolved it
  through the shipped default — so the moment the default became `Unsafe`, an explicit refusal to
  bypass the scan was answered by turning the scan off entirely, silently and with no log line. It
  now maps to a literal `Audited`, which is what the stored value asked for, and says so in the log
  (it is stricter than a fresh install, so an operator who sees PathWeaver refuse deserves to know
  why). Found in review; it is the one setting whose stored value is an explicit refusal of exactly
  what the new default does.
- **The test guarding that migration was a tautology.** It asserted the result against
  `new PathWeaverConfig().compatibilityTier` — the same expression the production code used — so it
  compared the code to itself, could not fail for any default, and passed unchanged through the flip
  while certifying the defect above as intended. Replaced with literal expectations plus
  `everyLegacyConfigShapeResolvesToALiteralTier`, which pins every accepted legacy config shape to a
  literal tier. The rule is now "no migration path may resolve through the shipped default", because
  a default is precisely the thing that changes under a migration written years earlier.
- Game-test harnesses now pin `compatibilityTier` on disk for **every** harness rather than only the
  audited one. The audited harness wrote that file into the shared run directory and nothing deleted
  it, so a later default run inherited it. That was invisible while the shipped default was also
  `Audited`; with the default changed it would have meant a default run silently exercising a tier
  the mod no longer ships, and only on machines that had run the audited harness at some point.
- The harness config no longer hardcodes `configVersion`; it is read from `PathWeaverConfig.java`. A
  stale literal would not have failed as "wrong version" — the serializer would reject the config,
  fall back to `enabled=false`, and every game test would fail at once pointing nowhere near the
  cause.
- The harness seeding now yields to a staged `StartupConfigMigrationProbe` fixture instead of
  overwriting it.

### Added

- **`-PunsafeTierHarness`, a live witness for the configuration this mod actually ships.** Every
  other harness pins `Audited`, because every other harness exists to watch the gate close — which
  left the shipped default, the state every new user starts in, as the only configuration with no
  end-to-end coverage. It runs at `Unsafe` at scan time, on a harness that deliberately keeps a mixin
  into sensitive pathfinding code so the scan genuinely denies something first, and asserts the chain
  an operator depends on: the denial happened, the waiver cleared it, the evaluator is admitted, a
  real mob dispatches, and a path installs. The non-vacuity assertion is the load-bearing one — at
  `Unsafe` nearly everything worth asserting is trivially true, so the test fails unless there was
  something to waive.

### Changed (also)

- The `Unsafe` startup block now names the unaudited mods **in the block**, rather than saying "the
  mods listed above" and leaving the reader to find per-config lines emitted hundreds of lines
  earlier during mixin scanning. That is the same argument that justified adding the world-start
  report in 0.4.0.
- `/pathweaver status` reports the tier **in force** rather than the field on disk. The field is what
  a settings save writes; the policy was frozen at scan time and does not follow it. Printing the
  field labelled "frozen at startup" told an operator who had just selected `Audited` that they were
  running checked, on a session still running unchecked — now the common direction of travel.
- Corrected three surviving statements that the default is the safe tier, in the startup log, in
  `COMPATIBILITY.md`, and in the Lithium exemption's javadoc.

### Fixed (thread safety)

- **`Mob.maxUpStep()` was being called from worker threads, and it is not a read.** It resolves to
  `AttributeInstance.getValue()`, which on 26.1.2 is
  `if (dirty) { cachedValue = calculateValue(); dirty = false; }` on plain non-volatile fields, while
  `calculateValue()` walks the modifier collections. `WalkNodeEvaluator` reaches it from
  `getNeighbors` and `getMobJumpHeight` — inside the A* loop, so hundreds of times per search. This
  is the one place the design's central claim (all live-mob writes live in `prepare()`/`done()`, the
  search between them only reads) was wrong: every *explicit* mutation in all six evaluators does obey
  it, and a write hidden behind an attribute getter did not.

  A dispatch-time pre-resolve was the previous mitigation and was insufficient — it clears `dirty` at
  that instant, and equipment, a potion effect or a mod re-dirties it while the request is still in
  flight. The worker is now given the value instead of the call, exactly as it already is for
  `Mob.getRandom()`. The quiet failure this removes was the dangerous one: a worker publishing
  `dirty = false` without `cachedValue` being visible to the main thread leaves a mob's step height
  wrong for the rest of the session, with nothing in any log connecting it to pathfinding.
- **Dispatch now also requires the navigation's `PathFinder` to be exactly vanilla's.** Dispatch
  builds its own `new PathFinder(...)`, ignoring whatever `createPathFinder(int)` returned, while the
  gate only checked the evaluator class. A mod shipping a `PathFinder` subclass paired with a stock
  `WalkNodeEvaluator` passed, and its mobs would run the mod's A* on every synchronous fallback and
  vanilla's on every async dispatch — routing that flips with worker-pool load.
- The startup report now warns when `Unsafe` has waived the land path-type latch and a mod has
  registered an uncertified "mobs should avoid this block" rule. Workers cannot read that rule, so
  off-thread searches treat those blocks as ordinary ground while synchronous ones avoid them. The
  tier waiving it was defensible as an explicit opt-in and is weaker as the shipped default, so it is
  at least no longer silent. Certification already covers the audited providers, so this fires only
  for genuinely unknown ones.
- **A hard server stop no longer abandons every owed epilogue.** `clear(false)` dropped all of them
  when the worker pool failed to quiesce, on the grounds that running `done()` against a live search
  is worse than leaking. True for searches a worker actually entered — and over-broad for the rest.
  The gate is now carried with the owed epilogue, so a request whose `SearchStartGate` was never
  opened (no worker was ever authorised to read that evaluator, so nothing can be raced) still runs
  its `done()`. The leak this closes is not cosmetic: `AmphibiousNodeEvaluator.prepare()` sets the
  mob's `WALKABLE` cost to 6.0 and `WATER_BORDER` to 4.0, and only `done()` restores them, so an
  abandoned epilogue left a drowned or axolotl carrying search-time costs for as long as it stayed
  loaded — outliving the shutdown the abandonment was protecting.
- Corrected a `SafetyGate` claim that the frog's and creaking's evaluators touch the mob solely
  through `getBoundingBox`. The creaking's reads `SynchedEntityData` via `getHomePos()`. It is still
  admitted — a stale home position only shifts the 1024-block cutoff against a slightly old anchor —
  but that is a judgement, and stating it as the absence of a read was wrong.

### Fixed (the safety gate)

- **A scan *failure* is no longer waivable by the tier.** `decide` converts any failure into a blanket
  denial of every family, and the `Unsafe` branch cleared the denial set unconditionally — so an
  unreadable `fabric.mod.json`, two mods claiming one config name, Mixin internals drifting, or a
  declared config that never prepared all terminated in ALLOW on a stock install. Thirteen
  fail-closed paths, every one of them ending in "run anyway". The reporting made it worse: the
  warning block names mods from configs that were read *successfully*, so a pack denied purely by a
  scanner malfunction would have been told nothing was responsible. The tier waives what the scan
  found; it does not waive the scan being unable to look.
- **`EvaluatorCloner` no longer guesses between constructors, and no longer prefers a no-arg
  constructor over the mob's actual configuration.** `getDeclaredConstructors()` has no specified
  order, so a third-party evaluator with two resolvable single-argument constructors could be rebuilt
  differently between JVM runs, with the loser's field left at its default and the result cached for
  the process lifetime. Ambiguity is now refused, the same way field ambiguity already was. Separately,
  a subclass keeping its own state *and* offering a convenience no-arg constructor was rebuilt with
  that constructor's defaults — so an async search used one configuration and every synchronous
  fallback another, for the same mob.
- **`canClone` can no longer throw out of the safety gate.** `getDeclaredConstructors()` and
  `getDeclaredFields()` raise `NoClassDefFoundError` — an `Error`, not an exception — when a parameter
  or field type comes from a soft dependency the user did not install. It propagated through
  `ClassValue`, past `SafetyGate.isAllowed`, and out of the entity tick, before the dispatch path's
  protective `try`. A gate whose failure mode is a server crash is worse than the risk it screens for.

### Added (also)

- **A world-start recommendation on machines too small to benefit.** PathWeaver does not make
  pathfinding cheaper — it moves the work off the server thread and adds a little of its own on the
  way, so the trade only pays when a core is free for the worker. At **2 cores or fewer** it now says
  so and recommends `enabled=false`; at **4 or fewer** it warns the benefit will be small and points
  at `/pathweaver status`. Nothing is switched off automatically, for the same reason the
  self-defeating settings are reported rather than clamped. Stated as a structural argument about
  scheduling rather than as a measurement, because both published benchmarks ran on many-core
  hardware — which is precisely why it is advice and not enforcement.

### Fixed (found by release bug hunts)

- **A superseded request left its epilogue owed, and nothing stopped the same mob starting a second
  search while it stood — permanently corrupting amphibious mobs' pathfinding costs.**
  `AmphibiousNodeEvaluator.prepare` saves the mob's `WALKABLE` and `WATER_BORDER` costs and writes
  6.0/4.0; `done` restores what it saved. `supersede()` deliberately keeps the epilogue owed because a
  worker may still be inside the search, but the dispatch guard only checked `isRegistered`, so a
  second `prepare` could run against the same live mob. It then saved 6.0/4.0 as "the originals", and
  since epilogues run in completion order the mob was left carrying search-time costs **permanently**
  — self-perpetuating, because every later request captured them too. Axolotls, turtles, frogs and
  drowned; the malus is not serialised, so it lasts the mob's loaded lifetime; nothing was logged. The
  existing test pinned that exact interleaving and passed, because it counted `done()` invocations
  rather than the values. Dispatch now refuses while such an epilogue is owed and falls back to
  synchronous, which nests correctly. Scoped to that evaluator family on purpose — Walk/Swim/Fly/
  Creaking use `onPathfindingStart`/`Done` hooks rather than a save/restore pair.
- **The waste sampler counted `NO_PATH` as waste**, the exact conflation `RequestOutcome` and
  `discardedCount()` exist to prevent, and would have sent operators to tune `maxInFlight` for
  searches that were never late.
- **`/pathweaver status` told users they were taking a risk they were not taking.** The waiver became
  conditional on the scan succeeding, but the report still derived it from the tier alone — so after a
  scan failure it announced uninspected code running on workers while every family was in fact
  synchronous, inventing a risk and concealing that the mod was inert.
- **Per-outcome shares could exceed 100%.** `POOL_SATURATED` is neither a dispatch nor a discard and
  is recorded before `markDispatched()`, yet its share used `dispatched` as the denominator — printing
  e.g. `34000 admission refused (17000.0%)` on the row that means "your configuration is the
  bottleneck", in green, under a footer reading "only the amber rows are wasted work".
- **`/pathweaver mobs` ignored the master switch and the land-provider latch**, reporting every mob
  type eligible with the mod switched off. Its summary now says "eligible" rather than "can path
  off-thread": eligibility means nothing blocks dispatch, not that a mob's AI routes through a
  dispatching call site — brain-driven movement and wall-climber chases are synchronous by design.
- **Unbounded `ERROR` spam** from `logCompletionFailure` on the worker completion path, twice per
  request when the fallback also threw. Now rate-limited like its sibling.
- **One-shot log flags survived world boundaries**, silencing the *first* failure of every later world
  in the same JVM. Re-armed in `clear()`.
- **`SERVER_RESET` counts were zeroed by the same method that recorded them**; counters are now
  cleared first, and a non-zero count is logged, since it only happens after an unclean stop.
- **The sources jar was a loadable pseudo-mod** — `fabric.mod.json` with an unexpanded version
  placeholder plus the mixin config and no classes, so dropping it into `mods/` was a duplicate mod id
  crash naming PathWeaver. Loader metadata is now excluded from it.
- `defaultRequire` raised from 0 to 1, so a future injector added without an explicit `require` fails
  loudly rather than silently not applying.
- Resolved a direct contradiction about the release's central risk decision: `CompatibilityTier` said
  `Unsafe` "can be a crash or a corrupted world" while `PathWeaverConfig`, the README and this file
  said "not a crash and not a corrupt region file". The reassuring version was the overclaim, and it
  was the one being used to argue for the default. Nothing has been proven about code that was never
  inspected.

### Fixed (tests that could not fail)

- **The client singleplayer game test had no assertions at all.** Every observation was reported and
  printed; its only two `assert`/`check` matches were inside comments. It covered the one path no
  other harness reaches — an integrated server, which is how nearly everyone runs this — and would
  have passed with dispatch disabled or the settings screen failing to open. It now asserts that all
  three mobs accept a move, that the integrated server dispatches, that the amphibious prologue raised
  the cost and the epilogue gave it back, that a search actually installed, and that the config screen
  really rendered. Verified by mutation: disabling dispatch now fails it.
- **Two tests named "throwing…" used fixtures that threw nothing** — anonymous subclasses with empty
  bodies. Both `catch (Throwable)` blocks around the navigation callbacks had no coverage; deleting
  either changed nothing. The fixtures now throw, and removing the catch fails both.
- **`absentTierTakesTheShippedDefault` was still a tautology** after its sibling was fixed, asserting
  against the same expression the production code uses. Now a literal, and added to the legacy-shape
  table.

### Known limitation (documented, not fixed)

- **`SHARED_PATHFINDING_TARGETS` is incomplete, and its javadoc no longer claims otherwise.** It
  listed `PathNavigationRegion` but not the tail of the block read — `LevelChunk`,
  `LevelChunkSection`, `PalettedContainer`, `BlockGetter`. On an ordinary performance pack that is not
  hypothetical: Lithium `@Overwrite`s `LevelChunk.getBlockState`, Lithium and FerriteCore both replace
  `PalettedContainer`'s threading detector, and ServerCore mixes into `BlockGetter` through a config
  whose bytes this project already pins — so the audit read the file and looked past the target.

  Adding those classes was tried and measured: it makes `AUDITED` deny every family on any pack
  containing Lithium, because Lithium's chunk mixins sit outside its pinned pathfinding exemption.
  That is the gate working correctly, and it is a product decision rather than a bug fix, so it is
  recorded rather than half-done. The shipped default waives this list wholesale, so the gap changes
  nothing out of the box; it matters to an operator who chose `AUDITED` believing it covered the whole
  read path, which is precisely why the completeness claim had to go.

### Notes

- **Reviewed and deliberately NOT changed:** the supersede at `recomputePath`'s `canUpdatePath()`
  call. It fires upstream of the branches where vanilla then recomputes nothing, which looks like an
  ordering bug and has now been raised twice. It is deliberate: what invalidates the pending search
  is the world change that caused `recomputePath` to be called, not whether vanilla can act on it
  this tick. Deferring the cancel would keep work computed against the pre-change world alive across
  every tick where `canUpdatePath()` is false and then install it. The cost is a wasted search on
  those ticks; the alternative is a wrong path. Reasoning now recorded at the injection site.
- Two things reported as defects during profiling were re-checked against the code and are **not**
  defects, recorded here so they are not "fixed" later by someone reading the same profile. Idle
  `PathWeaver-Worker` threads in a profile taken with the mod disabled are a pool decaying after the
  live master switch was flipped: the executor creates core threads on demand and
  `allowCoreThreadTimeOut(true)` retires them after 30s, so a disabled mod creates none. And
  `poolThreads` is a ceiling, not an allocation — observing eight live workers means burst demand
  actually reached eight, so lowering it would serialise those bursts.

## 0.4.0 — Every vanilla mob, and counters that mean something

_There are two tiers from this release: `Audited` (default) and `Unsafe`. The tier named `ALL` in
older entries is `Unsafe`, and `Strict` no longer exists. Entries for 0.3.0 and earlier keep the old
names deliberately: they describe what those versions actually shipped._

### Added

- **Flying and amphibious mobs now path off-thread, along with the frog's and creaking's evaluators.
  All six concrete vanilla evaluators are eligible.** The old exclusion said these evaluators mutate
  the live mob during a search. They mutate it — but only in `prepare()` and `done()`, never in the
  search between them: all five of the amphibious evaluator's `setPathfindingMalus` calls sit in
  those two methods, and the flying evaluator's single `Mob.getRandom()` read is in start-node
  selection. So the two ends now run on the main thread and the search keeps running on a worker. The
  frog's and creaking's evaluators came along unchanged, touching the mob only through
  `getBoundingBox`.
- `/pathweaver status` and `/pathweaver mobs`, answering in-game which mob types can path off-thread
  and, for each one that cannot, why. Diagnosing that previously meant building a throwaway probe
  against the mod's internals.
- **PathWeaver now says at world start whether it is going to do anything.** The scan already logged a
  line per offending mod, but those appear during early mixin scanning, hundreds of lines before a
  world loads, phrased as a warning about the other mod rather than a statement that this one is
  switched off. The result was a mod that installs, does nothing, and never mentions it. On a
  heavily-modded pack that is the normal outcome, not an edge case. When inert, the log now names the
  mods responsible, says plainly that every movement family is running on the server thread exactly as
  vanilla, and gives the one-line override. Measured on a 222-mod pack: nine mods named.

### Fixed

- **The unsafe tier's evaluator-subclass waiver had never dispatched a single search.** The safety
  gate admitted third-party subclasses; a table of callback counts then rejected them on exact class
  identity, and a third check — the evaluator rebuilder — rejected them again. Every admitted
  subclass built a region, cloned an evaluator, submitted to the pool, counted a dispatch, and
  unwound to a synchronous search, invisibly, because the fallback is correct. The table is gone: the
  epilogue is now the evaluator's own `done()`, and the rebuilder resolves a constructor shape rather
  than naming classes.
- **A foreign mixin into `WalkNodeEvaluator` denied only walking mobs.** Flying, amphibious, frog and
  creaking evaluators all execute Walk's code, so they kept dispatching through exactly the code the
  scan had objected to. Denials now match by inheritance.
- **`discarded` was counting successful searches as waste.** It conflated at least eight outcomes,
  including searches that ran to completion and correctly proved no route exists. Each outcome is now
  counted separately, and the shutdown line and `/pathweaver status` report the breakdown. This also
  explains why the adaptive admission controller attempted during 0.3.0 could never converge: it
  steered on a ratio that mobs stopping normally held above target regardless of the admission bound.
- Documentation claims falsified by the 0.3.0 tier rename, including a README line stating that
  evaluator subclasses always stay synchronous and a compatibility-matrix line calling `STRICT` the
  default. Historical measurement records keep the tier name they were measured under.

### Changed

- The modded-mob toggle is labelled unsafe again and no longer refers to a tier name that does not
  exist. It waives exactly one gate, the mob-origin check; the unsafe tier waives three and includes
  this one.
- Game tests read the runtime's counters through public accessors instead of reflecting into a
  private field, which is why renaming that field broke three of them at once.

### Removed

- **The `Strict` tier is gone.** It honoured only structural proofs, and the exemption covering Fabric
  API's own interaction module is a bounded call sample rather than a proof — so it denied every
  install containing Fabric API, which this mod requires. It could not do anything on any pack that
  has ever existed. A setting that is inert everywhere is not a safety option. Configs holding it
  migrate to `Audited`, which is now the most conservative tier, and the migration says so in the log
  because it is still a loosening.

### Introduced and fixed during this release (never shipped)

Recorded because each one looked correct and did nothing, which is the failure mode this project keeps
producing and the only reason to write them down.

- **Hoisting the prologue silently defeated `PathfindingContextMixin`.** That mixin swaps the level's
  shared `PathTypeCache` for a thread-confined one, keyed on whether the *calling thread* is a worker.
  Once `prepare()` ran on the main thread that condition was false, so every async search was built
  around the shared cache and handed to a worker that writes through it — the exact unsynchronised
  shared write the mixin exists to prevent. It stayed present, mandatory and passing its own contract
  test throughout. It now keys on whether the *search* runs off-thread.
- **The epilogue raced the worker that still owned the evaluator.** `done()` clears two caches and
  nulls the pathfinding context, and `supersede()`/`stop()` invoked it while the search could still be
  running. The epilogue is now owed and released on the drain path, keyed by request rather than by
  navigation.
- **The prologue scope was set and cleared rather than saved and restored**, so a mod override that
  started another mob navigating would have cleared it for the outer search.

### Known gaps

- **The four newly eligible families have no path-equivalence evidence.** The static-world oracle
  comparison covers Walk and Swim only and has not been re-run. Their safety is argued from bytecode.
- **Flying searches deliberately do not reproduce vanilla's start node**, because a worker draws from
  thread-confined randomness rather than the mob's. Vanilla picks that candidate arbitrarily, so both
  are valid, but they are not identical.
- **Amphibious mobs carry their search costs for roughly one tick** rather than only during the
  search, because the malus is applied at dispatch and restored at install.

## 0.3.0 — Compatibility tiers, audited exemptions, and the first shipped-config benchmark

_Published to Modrinth as `YT7oDxzQ`. The audits below are version-exact; see COMPATIBILITY.md._

### Added

- Add `compatibilityTier` (`STRICT` / `AUDITED` / `ALL`), replacing the blunt
  `overrideCompatibilityScan` boolean. `STRICT` only runs off-thread where a worker provably cannot
  observe another mod's change. `AUDITED` additionally honours exemptions resting on bounded evidence
  rather than proof, and the four mechanisms behind it are not equally strong: a field-write-opcode
  check for Lithium and Diagonal Blocks, a direct-call inventory over six pinned classes for Fabric's
  interaction module, a purity assumption for generic block-danger providers, and one artifact's
  bytecode for Farmer's Delight. `ALL` ignores the scan entirely. **`AUDITED` is the shipped default**, because `STRICT` admits only structural proofs and
  the Fabric interaction exemption is a bounded call-sample, so `STRICT` denies any pack containing
  Fabric API and would ship a mod that does nothing on install. Configs carrying the retired boolean
  migrate to `ALL` when it was on and to the shipped default otherwise — that boolean selected the
  then-current scanner rather than a tier that existed, so mapping it to `STRICT` would take working
  installs inert on upgrade. An explicit tier always wins, and an unreadable tier fails closed.
- Audit Farmer's Delight `26.1-3.6.7+refabricated` so its stove no longer switches PathWeaver off.
  It registers a *dynamic* land path-type provider, which normally denies Walk for the whole process
  because such a provider receives the world. This one never loads it: the provider forwards to a
  method whose entire body reads the `LIT` property, so its answers are precomputable exactly like a
  static provider's. The audit pins the artifact, resolves the single provider lambda from its
  bootstrap handle, requires that lambda to forward and nothing more, proves the decider never
  references the `BlockGetter` or `BlockPos` locals, and rules out any other implementation in the
  jar, in a nested jar, or in the registered block's own class hierarchy. Honoured at `AUDITED`.
  Generalising this is deliberately not attempted: it needs a transitive escape analysis, and both
  cheap substitutes are unsound -- invoking with a null world misreads a provider that branches on
  null, and checking only the entry method's locals fails on Farmer's Delight itself.
- Audit and exempt Lithium `0.24.6+mc26.1.2` at the `AUDITED` tier. Lithium ships in most
  performance modpacks and previously kept PathWeaver switched off in exactly the packs that want
  it. All eight of its sensitive claims are pinned by artifact hash and verified at startup.

### Changed

- Enforce the Lithium audit structurally rather than by assertion: every field write in the audited
  classes must occur in a constructor, a static initializer, or one of the two eager cache
  initializers, and no other method may call those initializers, so a worker cannot trigger a lazy
  write. The region mixin must additionally write only from a constructor injection, which is what
  makes its writes safe given PathWeaver builds the region on the main thread at dispatch.
  Lithium's inactive-navigations hook does mutate shared state, and is exempt on non-reachability
  instead: `PathFinder.findPath` has no call edge into `PathNavigation`.
- Lithium's mixin plugin is not inert, so it is pinned by hash and every exempted claim carries its
  plugin identity. A pack with different Lithium options produces different claims and falls back to
  denial rather than reusing this audit.

### Fixed

- Apply the compatibility tier at dispatch rather than at provider registration. Mods register blocks
  from their own initializer, which for Farmer's Delight runs before PathWeaver has loaded its config,
  so a tier read at registration saw the fail-closed default and denied regardless of the operator's
  setting. The audit outcome is published to the registry latch and the policy applied where config
  is known to be loaded.
- Warn when almost no search result is being used. Sweeping `maxInFlight` on a 371-mod pack showed it
  is an admission bound rather than a buffer: widening it converts refusals into latency, and a result
  that lands after its mob has asked again is superseded and dropped. At 1024 mobs repathing every 6
  ticks, measured as the share of dispatches not installed within the capture window: 13.5% at the
  shipped 256, 90.7% at 1024, and nothing installed at all while observing at 4096 -- with no errors
  logged and the server still at 20 TPS, so the pool spent CPU on work that was not being used while
  looking healthy. The counters record dispatches and installs and the harness then halts, so these
  are shares of work unused in time rather than proven terminal discards. The install ratio is now
  sampled once a minute and a warning names `maxInFlight` and `poolThreads` when under a quarter of
  completed searches are used. The README previously advised raising `maxInFlight` when that share
  climbs, which was backwards; corrected.
- Make `compatibilityTier=ALL` waive the mob-origin gate as well. The origin gate refuses mob classes
  defined by a mod because their navigation overrides have not been inspected — a compatibility check
  like any other — so leaving it armed under "ignore every check" kept most of a heavily-modded
  pack's mobs synchronous while the startup log reported `moddedBypass=false` and nothing denied.
  `allowModdedMobAsync` remains the way to reach that bypass from `STRICT` or `AUDITED`. The startup
  warning now distinguishes the two causes. Verified on a dedicated server outside the dev classpath:
  `moddedBypass` is `false` at `AUDITED` and `true` at `ALL`.
- Correct the shipped-configuration benchmark headline from a 44.8% mean tick-time reduction to
  about 40% (median 40.1%, range 36.2–48.2% over four pairs). The original figure came from a single
  pair whose synchronous baseline was the heaviest of four such runs; the asynchronous arm is stable
  at 49–50 ms across two builds while the synchronous baseline varies 78–96 ms with ambient load.
  The unused-work caveat widens from 14.8% to a 13.6–20.6% range for the same reason, and is now
  stated as dispatches not installed within the capture window rather than as a discard rate.
- Fix the game-test harness self-check, which asserted the harness contributes no sensitive mixin
  claim using `allMatch` over a stream that is empty before any scan publishes a report. It
  therefore returned true and failed open. It also could not observe a harness config that no
  `fabric.mod.json` declares, because such a config never reaches the attributed list and is
  recorded as a failure instead. Both paths now fail closed.

### Master Enabled switch (schema v2)

### Changed

- Replace `asyncEnabled` plus the lower `syncFallbackOnly` panic switch with one first-listed,
  default-on `Enabled` master. OFF gates both new async dispatch and repath reuse while work accepted
  before the save drains through its existing exact registration.
- Add raw-JSON schema-v2 migration. Legacy state maps with
  `enabled = asyncEnabled && !syncFallbackOnly`; explicit save removes both legacy keys while
  preserving subordinate settings subject to existing clamps. Malformed or future schemas fail closed.

- Add one narrow Swim-only compatibility candidate for the exact audited tuple Minecraft `26.1.2`,
  `fabric-content-registries-v0` `11.2.1+76b0b6bb4c`, module/config/mixin/vanilla-class hashes,
  and prepared declaration shape. Runtime ASM verifies Fabric modifies only
  `PathfindingContext.getPathTypeFromState`, while exact `SwimNodeEvaluator` and its shared search
  route reach only `getBlockState`/`level` and contain no land-provider lookup. Any version, hash,
  class shape, declaration, plugin, parse, or route drift denies both families. The independent
  `WalkNodeEvaluatorMixin` claim continues to deny Walk; subclasses and Amphibious remain ineligible.

### Accepted review nonblockers

- The Phase-1 CFG test's small dominator helper does not model exception-handler edges. The three
  asserted sites occur before the later guarded setup block in this exact method, and independent
  `javap` inspection confirms the required branch/return shape; accepted without broadening the helper.
- The live GameTest mutates the already-published config instance in place. Its assertions deliberately
  exercise the current live-save boundary, and manager review accepted that test shape; no refactor was
  stacked onto the independently approved Phase-1 tree.

### Publish blocker

- Publication remains held pending Phase-2 replica validation and independent exact-tree review. Normal
  aggregate Fabric API retains Walk denial. Swim is permitted only when every exact runtime fingerprint
  and ASM proof passes; any mismatch falls back to the prior synchronous denial.

## 0.2.3 — ModMenu category cleanup (2026-07-19)

### Fixed

- Prevent Cloth AutoConfig from materializing an empty raw `catalog.default` tab. AutoConfig groups
  excluded static implementation fields before excluding their entries; those fields now share the
  translated, populated General category instead of implicitly creating `default`.
- Add a regression contract requiring every declared field to have a non-default category, every
  generated category to be translated, and every generated category to contain a visible option.

## 0.2.2 — Whole-mod quality pass (2026-07-18)

### Fixed

- Safely publish live config saves across render/server threads, and force synchronous panic defaults
  when Cloth registration or loading fails instead of silently leaving async enabled.
- Retain Cloth's swallowed JSON-deserialization failure signal so malformed or unreadable persisted
  config also forces synchronous runtime defaults until a valid config is saved.
- Reconcile active Mixin configs against metadata for the current client/server environment; integrated
  servers no longer fail closed merely because a client-only config has no recorded owner.
- Normalize internal slash-form Mixin target names before every sensitive-target comparison, seed the
  safety gate denied until discovery completes, and replace final denial state atomically.
- Return safely to ModMenu when the generated config screen is unavailable.
- Report accepted deferred movement as successful so goals do not abandon pending work, while direct
  path queries remain synchronous and immediate.
- Gate each accepted worker search until its main-thread `onPathfindingStart` callback completes; every
  setup/rejection/exception path releases the gate, and callback effects happen-before worker reads.
- Bind each accepted movement's exact speed value through installation, including `0`, negative, and
  `NaN`, and refresh it when the same target is requested again while pending.
- Apply vanilla's cheap path-creation preconditions before tolerance reuse and clear recompute
  invalidation in a `finally` scope so exceptions cannot poison later navigation.
- Supersede accepted pre-change work before recompute's vanilla `canUpdatePath` guard and preserve the
  exact accepted movement speed across replacement dispatch.
- Keep mod-defined mob subclasses synchronous by default through a cached, fail-closed vanilla-origin
  gate; expose a clearly unsafe advanced override that bypasses only that gate.

### Compatibility boundary

- The origin gate closes direct and indirect mod-defined mob overrides. Remaining experimental surface:
  Mixins into vanilla `Entity`/`LivingEntity`/`Mob`, plus live vanilla mob/world/block reads without an
  immutable snapshot. Fabric content-registry hooks remain denied; no full-safety claim is made.

### Simplified

- Removed the permanently unused distance-throttle option, inert Fly evaluator mixin, production-dead
  annotation reader, test-only repath wrappers, and stale worklog comment prefixes.
- Restricted evaluator cloning to the only two async-eligible exact classes and changed routing-depth
  tests from compiler-opcode snapshots to normal/exceptional behavioral checks.

## 0.2.1 — Working ModMenu persistence and complete option help (2026-07-18)

### Fixed

- Excluded PathWeaver's static constants and runtime singleton from Cloth AutoConfig's generated entries. Cloth previously tried to write the first static-final field during `saveAll`, threw before serialization, and left `config/pathweaver.json` unchanged.
- Added short, honest tooltips for all nine persisted fields and grouped general, performance, and repath controls while keeping `asyncEnabled` first and the synchronous panic switch low in the general group. The unused `distanceThrottleEnabled` compatibility field is now explicitly labeled unavailable/no-op rather than implying behavior that does not exist.
- Saved values are normalized and republished to the live runtime configuration; `poolThreads` and `maxInFlight` are marked as restart-required because the worker generation is created at server start.

## 0.2.0 — Correctness, lifecycle isolation, and honest fail-closed final form (2026-07-18)

### Changed

- Added an explicit ModMenu entrypoint. `asyncEnabled` is the first persistent Cloth Config option with a short experimental warning; `syncFallbackOnly` remains the lower panic switch.
- Server start/stop advances an epoch; every async dispatch carries that epoch plus a process-unique request token and entity identity through worker completion and main-thread install.
- Every worker-pool generation owns its executor, in-flight capacity, and failure counters. Late interrupt-ignoring workers cannot mutate replacement-generation accounting.
- Install validation binds UUID/removal state, world/dimension, exact navigation/current-path identity, semantic target revision, movement, and bounded result age. Changed targets, recompute, stop, shutdown, and stale results terminally supersede or discard exact registrations.
- Worker completion is explicitly tagged `SUCCESS`, `NO_PATH`, or `FAILED`; ordinary vanilla no-path results do not trigger exception cooldown.
- Exact Walk searches replay one main-thread start/done callback pair; exact Swim searches replay none. All accepted terminal paths balance registration, including exceptional callbacks and diagnostics.
- Positive repath reuse requires a reached active path, exact reach agreement, valid endpoint, update-eligible navigation, and no recompute invalidation. Valid reuse advances target intent; block-change recomputation supersedes same-target pending work and uses fresh world facts. Default tolerance remains `0`.

### Honest compatibility and performance status

- PathWeaver remains fail-closed and synchronous in standard Fabric content-registry packs because dynamic path-type providers do not declare worker purity/safety.
- No universal-speed, vanilla-equivalence, or blanket thread-safety claim is made. Retained Spark profiles prove isolated server-thread A* offload but no reliable net MSPT improvement.
- A private immutable snapshot evaluator/A* was designed and cost-measured. Its simplified lower-bound capture failed the agreed relative-cost gate; correct cave/detour/provider coverage would cost more. The private engine and its load/scaling matrix were cancelled rather than forced through.
- An upstream immutable-chunk/provider-purity API is the only identified future path and is not part of 0.2.0.

## 0.1.2 — Default-on routing and fail-closed compatibility (2026-07-15)

### Changed

- Async search defaults **on** for newly generated configs. Existing files retain their explicit value;
  set `asyncEnabled=false` or `syncFallbackOnly=true` to opt out.
- Async routing is armed only by genuine navigation/recompute operations; direct and query-only
  `createPath` calls remain synchronous and do not dispatch or mutate navigation path/speed state.
- Foreign-mixin discovery now fails closed, reads Fabric-declared configs for every Loader-resolved
  container (including JiJ mods), inspects Mixin's prepared target sets including plugin contributions,
  and covers `NodeEvaluator`, concrete evaluators, `PathfindingContext`, `PathNavigation`,
  `GroundPathNavigation`, and `PathFinder`.
- Prefix and whole-mod trust rules were removed. Exemptions are exact mod-version/config/mixin-class/
  target audit tuples; none are currently granted.
- Scanner diagnostics report scanned, failed, and denied counts. The standard Fabric API stack is
  intentionally forced synchronous because its content-registry module exposes dynamic path-type
  providers through sensitive pathfinding mixins that are not proven worker-safe.

### Still unresolved

The worker still reads live chunk and mob state. True immutability required the then-approved but later
cancelled benchmark-gated private snapshot evaluator/A* port. Epoch/token/staleness, callback
accounting, tagged outcomes, and positive-tolerance repath validity remain separate slices. Default-on
does not imply proven safety, vanilla equivalence, or a net MSPT improvement.

## 0.1.1 — Honesty and default-off patch (2026-07-15)

### Changed

- Async search defaults off for newly generated configs; users must opt in explicitly.
- Repath tolerance defaults to `0`.
- Invalid pool-thread, in-flight, tolerance and staleness values are clamped before startup.
- Async eligibility is restricted to exact vanilla `WalkNodeEvaluator` and `SwimNodeEvaluator`.
- `FlyNodeEvaluator` is synchronous because its start-node selection consumes the live mob RNG off-thread.
- Documentation now calls `PathNavigationRegion` a read-only view backed by live chunks, not an immutable copy.
- Safety/equivalence/universal-speedup claims were removed. Real Spark evidence supports server-thread A* offload for the tested isolated Walk workload, but did not show a reliable net MSPT improvement.

### Known limitations

The current worker still reads live chunk and mob state. General `createPath` interception can alter query-only caller semantics. Lifecycle/staleness identity, callback accounting, result typing, repath invalidation and foreign-mixin discovery require the v0.2 rework. Dispatch rejection leaves the invocation synchronous; a worker exception only forces later requests synchronous during a cooldown and does not recompute the failed request.

Existing config files are preserved; users upgrading from 0.1.0 should inspect `asyncEnabled` explicitly.

## 0.1.0 — Initial release (2026-07-10)

First public alpha release of asynchronous A* search and conservative repath elision for Minecraft 26.1.x (Fabric).

The 0.1.0 release text described the design as “safe by construction” and the region as an immutable snapshot. The 0.1.1 review found those claims were not supported: the region is backed by live chunks, evaluators read live mob state, and additional API/lifecycle/scanner defects remain. Those earlier statements are historical claims, not current guarantees.

### Features

- Bounded-worker A* dispatch behind an exact evaluator-class gate.
- Configurable repath tolerance.
- Fresh finder/evaluator and per-thread path-type cache per async request.
- Main-thread completion/install path, synchronous fall-through on dispatch rejection, and a later-request sync cooldown after worker failure.
- Startup foreign-mixin scan that reduces eligible coverage for recognized evaluator targets.

### Requirements

Fabric API, Cloth Config, Minecraft 26.1.x and Java 25.
