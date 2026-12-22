package dev.pathweaver;

import dev.pathweaver.config.PathWeaverConfig;
import dev.pathweaver.search.AsyncSearch;
import dev.pathweaver.search.BlockChanges;
import dev.pathweaver.search.Eligibility;
import dev.pathweaver.search.FailureBreaker;
import dev.pathweaver.search.LandRules;
import dev.pathweaver.search.NeedsServerThread;
import dev.pathweaver.search.Outcome;
import dev.pathweaver.search.WorkerPool;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathFinder;

/** The running server's workers, the results waiting for its server thread, and the counts for /pathweaver. */
public final class PathWeaverRuntime {
    private static final PathWeaverRuntime INSTANCE = new PathWeaverRuntime();

    private final Queue<AsyncSearch> finished = new ConcurrentLinkedQueue<>();
    private final BlockChanges blockChanges = new BlockChanges();
    private final FailureBreaker breaker = new FailureBreaker();
    private final long[] outcomes = new long[Outcome.values().length];
    private MinecraftServer server;
    private WorkerPool pool;
    private boolean unknownFabric;
    private long started;
    private long full;
    private long setupFailures;
    private boolean deliveryFailureLogged;

    private PathWeaverRuntime() { }

    public static PathWeaverRuntime get() {
        return INSTANCE;
    }

    // ---- Server lifecycle ----

    public void onServerStarting(MinecraftServer starting) {
        PathWeaverConfig config = PathWeaverConfig.get();
        reset();
        unknownFabric = !LandRules.load();
        if (unknownFabric) {
            PathWeaver.LOG.error("PathWeaver does not know this version of Fabric API, so it stays off and mobs "
                + "use normal Minecraft pathfinding. Look for a PathWeaver update.");
            return;
        }
        server = starting;
        pool = new WorkerPool(config.workerThreads(), config.maxInFlight);
        if (config.enabled) {
            PathWeaver.LOG.info("PathWeaver is on, with {} worker thread(s).", pool.threads());
        } else {
            PathWeaver.LOG.warn("PathWeaver is off in config/pathweaver.json. Mobs use normal Minecraft pathfinding.");
        }
        if (config.enabled && Runtime.getRuntime().availableProcessors() <= 2) {
            PathWeaver.LOG.warn("This machine has 2 or fewer CPU threads, so there is no spare one for PathWeaver to "
                + "use. It will not help here; \"enabled\": false is the better setting.");
        }
    }

    public void onServerStopping() {
        if (pool == null) return;
        pool.stop();
        PathWeaver.LOG.info("PathWeaver moved {} path searches to worker threads. {}", started,
            Arrays.stream(Outcome.values()).filter(o -> ended(o) > 0)
                .map(o -> ended(o) + " " + o.description).toList());
        server = null;
        pool = null;
        finished.clear();
        blockChanges.clear(); // holds on to the worlds
    }

    private void reset() {
        if (pool != null) pool.stop();
        server = null;
        pool = null;
        finished.clear();
        blockChanges.clear();
        breaker.clear();
        Arrays.fill(outcomes, 0L);
        started = 0L;
        full = 0L;
        setupFailures = 0L;
        deliveryFailureLogged = false;
    }

    // ---- Searches. Everything but finished() is server thread only. ----

    /** Whether a new search from this kind of navigation may go to a worker right now. */
    public boolean accepts(MinecraftServer asking, NodeEvaluator evaluator, PathFinder finder) {
        if (pool == null || asking != server || !server.isSameThread() || !PathWeaverConfig.get().enabled) return false;
        if (Eligibility.reasonToStay(evaluator, finder) != null || breaker.isOff(evaluator.getClass())) return false;
        if (pool.hasRoom()) return true;
        full++;
        return false;
    }

    public void submit(AsyncSearch search) {
        try {
            pool.submit(search);
        } catch (Throwable refused) {
            search.release();
            throw refused;
        }
        started++;
    }

    public void setupFailed(String mob, Throwable failure) {
        if (setupFailures++ > 0) return;
        PathWeaver.LOG.warn("PathWeaver could not set up a search for {}, so it searches on the server thread. "
            + "Logged once per world.", mob, failure);
    }

    /** Worker threads. */
    public void finished(AsyncSearch search) {
        finished.add(search);
    }

    /** At both ends of a tick: the start catches what finished while the server slept. */
    public void deliverFinished() {
        AsyncSearch search;
        while ((search = finished.poll()) != null) {
            try {
                if (search.failure() != null) noteFailure(search);
                search.deliver();
            } catch (Throwable failure) {
                if (!deliveryFailureLogged) {
                    deliveryFailureLogged = true;
                    PathWeaver.LOG.error("PathWeaver could not hand a route to its mob. Logged once per world.", failure);
                }
            } finally {
                search.release();
            }
        }
    }

    private void noteFailure(AsyncSearch search) {
        Throwable failure = search.failure();
        if (failure instanceof NeedsServerThread || failure instanceof VirtualMachineError) return;
        Class<?> evaluator = search.evaluator();
        FailureBreaker.Report report =
            breaker.record(evaluator, server.getTickCount(), PathWeaverConfig.get().workerFailureLimit);
        if (report == FailureBreaker.Report.NOTHING) return;
        List<String> mods = FailureBreaker.suspects(failure);
        String blame = mods.isEmpty() ? "The error names no mod." : "Mods named in the error: " + String.join(", ", mods) + ".";
        if (report == FailureBreaker.Report.FIRST) {
            PathWeaver.LOG.warn("A path search ({}) threw an error on a worker thread. The mob got its route from the "
                + "server thread instead. {}", evaluator.getSimpleName(), blame, failure);
        } else {
            PathWeaver.LOG.warn("Path searches of kind {} keep throwing errors on worker threads, so PathWeaver leaves "
                + "them on the server thread until the world is restarted. {}", evaluator.getSimpleName(), blame, failure);
        }
    }

    public boolean isOff(Class<?> evaluator) {
        return breaker.isOff(evaluator);
    }

    public BlockChanges blockChanges() {
        return blockChanges;
    }

    public void count(Outcome outcome) {
        outcomes[outcome.ordinal()]++;
    }

    // ---- For /pathweaver ----

    public boolean isRunning() {
        return pool != null;
    }

    public boolean isUnknownFabric() {
        return unknownFabric;
    }

    public WorkerPool pool() {
        return pool;
    }

    public long started() {
        return started;
    }

    public long refusedBecauseFull() {
        return full;
    }

    public long setupFailures() {
        return setupFailures;
    }

    public long ended(Outcome outcome) {
        return outcomes[outcome.ordinal()];
    }

    public Collection<String> switchedOff() {
        return breaker.off();
    }
}
