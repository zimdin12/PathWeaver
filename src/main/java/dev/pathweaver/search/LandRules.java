package dev.pathweaver.search;

import dev.pathweaver.PathWeaver;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry.PathTypeProvider;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry.StaticPathTypeProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * Mods can tell Fabric API how mobs should treat a block ("avoid this one"). Fabric keeps those rules in a
 * plain map and asks the mod's code, and neither is made for worker threads. So workers get a copy:
 * a fixed rule is asked once for every block state here, and a rule that looks at the world sends the
 * search back to the server thread.
 */
public final class LandRules {
    private record WorkerRule(PathTypeProvider source, StaticPathTypeProvider answers) { }

    private static final StaticPathTypeProvider ASKS_THE_WORLD = (state, neighbour) -> {
        throw NeedsServerThread.INSTANCE;
    };

    /** Replaced as a whole, never changed, so workers read it without a lock. */
    private static volatile Map<Block, WorkerRule> rules = Map.of();
    private static volatile boolean workerLookupSeen;

    private LandRules() { }

    /** Server thread, at world start. False when this Fabric API is not one we know how to read. */
    public static boolean load() {
        for (Block block : BuiltInRegistries.BLOCK) learn(block, LandPathTypeRegistry.getPathTypeProvider(block));
        return workersUseTheCopy();
    }

    /** Stands in for Fabric's {@code map.get(block)}. Other threads still get the live answer. */
    public static Object lookUp(Map<?, ?> live, Object block) {
        if (SearchWorker.isSearching()) {
            if (!workerLookupSeen) workerLookupSeen = true; // read by every worker, so written only once
            WorkerRule rule = rules.get(block);
            return rule == null ? null : rule.answers;
        }
        Object provider = live.get(block);
        if (provider != null) learn((Block) block, provider); // also catches a rule added after the world started
        return provider;
    }

    private static void learn(Block block, Object provider) {
        if (!(provider instanceof PathTypeProvider source)) return;
        WorkerRule known = rules.get(block);
        if (known != null && known.source == source) return;
        Map<Block, WorkerRule> next = new HashMap<>(rules);
        next.put(block, new WorkerRule(source, answersOf(block, source)));
        rules = next;
    }

    private static StaticPathTypeProvider answersOf(Block block, PathTypeProvider source) {
        if (!(source instanceof StaticPathTypeProvider fixed)) return ASKS_THE_WORLD;
        Map<BlockState, PathType> at = new IdentityHashMap<>();
        Map<BlockState, PathType> beside = new IdentityHashMap<>();
        try {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                at.put(state, fixed.getPathType(state, false));
                beside.put(state, fixed.getPathType(state, true));
            }
        } catch (RuntimeException notFixedAfterAll) {
            return ASKS_THE_WORLD;
        }
        return (state, neighbour) -> (neighbour ? beside : at).get(state);
    }

    /** Makes one lookup on a worker thread and checks that it came through {@link #lookUp}. */
    private static boolean workersUseTheCopy() {
        workerLookupSeen = false;
        SearchWorker probe = new SearchWorker(() -> {
            SearchWorker self = (SearchWorker) Thread.currentThread();
            self.begin(null);
            try {
                LandPathTypeRegistry.getPathTypeProvider(Blocks.STONE);
            } finally {
                self.end();
            }
        }, "PathWeaver-Startup-Check");
        probe.setUncaughtExceptionHandler((thread, failure) ->
            PathWeaver.LOG.warn("PathWeaver's startup check threw.", failure));
        probe.start();
        try {
            probe.join(5000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return workerLookupSeen;
    }
}
