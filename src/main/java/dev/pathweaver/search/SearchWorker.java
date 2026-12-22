package dev.pathweaver.search;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A thread that runs path searches. The mixins ask it what the search they are inside may see. */
public final class SearchWorker extends Thread {
    private static final ThreadLocal<Boolean> PREPARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private boolean searching;
    private PreparedSearch search;
    private RandomSource random;

    public SearchWorker(Runnable task, String name) {
        super(task, name);
        setDaemon(true);
        setPriority(Thread.NORM_PRIORITY - 1);
    }

    /** The worker running the current search, or null on any other thread. */
    private static SearchWorker current() {
        return Thread.currentThread() instanceof SearchWorker worker && worker.searching ? worker : null;
    }

    private static PreparedSearch currentSearch() {
        SearchWorker worker = current();
        return worker == null ? null : worker.search;
    }

    public static boolean isSearching() {
        return current() != null;
    }

    /** True on a worker, and on the server thread while it sets up a search for one. */
    public static boolean isForWorker() {
        return isSearching() || PREPARING.get();
    }

    static void preparing(boolean value) {
        PREPARING.set(value);
    }

    /** Null only for the startup check, which looks something up without searching. */
    void begin(PreparedSearch search) {
        this.search = search;
        searching = true;
    }

    void end() {
        searching = false;
        search = null;
    }

    public static Node start(NodeEvaluator evaluator) {
        PreparedSearch search = currentSearch();
        return search == null ? evaluator.getStart() : search.start;
    }

    public static Vec3 position(Mob mob) {
        PreparedSearch search = currentSearch();
        return search == null ? mob.position() : search.position;
    }

    public static BlockPos blockPosition(Mob mob) {
        PreparedSearch search = currentSearch();
        return search == null ? mob.blockPosition() : search.blockPosition;
    }

    public static AABB box(Mob mob) {
        PreparedSearch search = currentSearch();
        return search == null ? mob.getBoundingBox() : search.box;
    }

    public static float stepHeight(Mob mob) {
        PreparedSearch search = currentSearch();
        return search == null ? mob.maxUpStep() : search.stepHeight;
    }

    public static int maxFallDistance(Mob mob) {
        PreparedSearch search = currentSearch();
        return search == null ? mob.getMaxFallDistance() : search.maxFallDistance;
    }

    public static Object pathCost(Map<?, ?> live, Object pathType) {
        PreparedSearch search = currentSearch();
        return search == null ? live.get(pathType) : search.cost(pathType);
    }

    public static RandomSource random(Mob mob) {
        SearchWorker worker = current();
        if (worker == null) return mob.getRandom();
        if (worker.random == null) worker.random = RandomSource.create();
        return worker.random;
    }
}
