package dev.pathweaver.search;

import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;

/** What {@link MobSearches} needs from a vanilla navigation. The mixin on PathNavigation implements it. */
public interface SearchableNavigation {
    MobSearches pathweaver$searches();

    Path pathweaver$route();

    void pathweaver$setRoute(Path route);

    /** Vanilla's {@code moveTo(Path, double)}. */
    void pathweaver$follow(Path route, double speed);

    /** The bookkeeping vanilla's createPath does after a search: target, reach and stuck timer. */
    void pathweaver$adopt(Path route, int reachRange);

    /**
     * Vanilla's own search, on this thread, now. Without the checks createPath does first: the mob passed them
     * when it asked, and may since have stepped off a block, which would fail them.
     */
    Path pathweaver$searchNow(Question question, float visitMultiplier);

    /** Whether vanilla would answer this without searching: nothing to look for, or the current route fits. */
    boolean pathweaver$needsNoSearch(Question question);

    /** Hands a search to a worker, or returns null when this one has to stay on the server thread. */
    AsyncSearch pathweaver$begin(AsyncSearch.Kind kind, Question question, double speed, Path route);

    boolean pathweaver$mobIsHere();

    boolean pathweaver$movedFar(AsyncSearch search);

    boolean pathweaver$terrainChanged(AsyncSearch search);

    void pathweaver$recomputeSoon();

    long pathweaver$now();

    /** Set around the navigation's own tick, where asking "done?" does not mean the AI needs an answer. */
    void pathweaver$navigating(boolean inTick);

    boolean pathweaver$isNavigating();

    NodeEvaluator pathweaver$evaluator();

    PathFinder pathweaver$finder();
}
