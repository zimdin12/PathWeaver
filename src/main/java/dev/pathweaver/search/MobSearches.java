package dev.pathweaver.search;

import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.search.AsyncSearch.Kind;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Path;

/**
 * The one search a navigation may have on a worker, and what becomes of it. Server thread only.
 *
 * <p>The rule everything here serves: a mob that was told "yes, going there" gets its route, from the
 * worker or from vanilla's own search. It never waits past the moment its AI looks for the answer.
 */
public final class MobSearches {
    /** Vanilla also lets a route go this long before recomputing it. */
    static final int MAX_AGE_TICKS = 20;
    /** A mob whose target keeps changing before the answer arrives gets one searched on the spot. */
    static final int MAX_REPLACED_IN_A_ROW = 2;
    /** Ticks a brain may wait for its route before vanilla searches for it. */
    static final int MAX_BRAIN_WAITS = 2;

    private record Request(Kind kind, double speed, Path route) { }

    private final SearchableNavigation navigation;
    private final Consumer<Outcome> count;

    private Request request;
    private AsyncSearch pending;
    private boolean answeredLater;
    private int replacedInARow;

    private BlockPos brainAsked;
    private AsyncSearch forBrain;
    private int brainWaits;
    private Path brainRoute;

    public MobSearches(SearchableNavigation navigation) {
        this(navigation, PathWeaverRuntime.get()::count);
    }

    MobSearches(SearchableNavigation navigation, Consumer<Outcome> count) {
        this.navigation = navigation;
        this.count = count;
    }

    /** Whether a vanilla call is running whose search may go to a worker. */
    public boolean isOpen() {
        return request != null;
    }

    /** Runs a vanilla call whose search may go to a worker. */
    public Path during(Kind kind, double speed, Path route, Supplier<Path> vanillaCall) {
        Request outer = request;
        request = new Request(kind, speed, route);
        answeredLater = false;
        try {
            return vanillaCall.get();
        } finally {
            request = outer;
        }
    }

    /**
     * Called where vanilla is about to search. True means a worker has it: the caller returns
     * {@link #routeMeanwhile()} instead of searching.
     */
    public boolean takeOver(Question question) {
        // Before touching the search that is out: vanilla may refuse this request, a mob in the air for one, and
        // then the earlier one still counts. If vanilla uses a route instead, routeInstalled() hears of it.
        if (navigation.pathweaver$needsNoSearch(question)) return false;
        if (pending != null) {
            boolean same = pending.kind == request.kind && pending.question.equals(question);
            if (same && !isOld(pending)) {
                pending.speed = request.speed;
                answeredLater = true;
                return true;
            }
            drop(Outcome.REPLACED);
            replacedInARow++;
        }
        if (replacedInARow >= MAX_REPLACED_IN_A_ROW) {
            replacedInARow = 0;
            return false;
        }
        pending = navigation.pathweaver$begin(request.kind, question, request.speed, request.route);
        answeredLater = pending != null;
        return answeredLater;
    }

    /** The route the mob keeps following until the answer lands. */
    public Path routeMeanwhile() {
        return request.route;
    }

    /** Whether the vanilla call that just finished was handed to a worker. Asking clears it. */
    public boolean wasAnsweredLater() {
        boolean later = answeredLater;
        answeredLater = false;
        return later;
    }

    /**
     * Whether the AI is looking at an answer that is still on a worker.
     *
     * @param wantsRoute it asked for the route itself, not only whether the mob is done
     */
    public boolean owesAnswer(boolean wantsRoute) {
        if (pending == null || pending.kind == Kind.BRAIN || answeredLater
                || navigation.pathweaver$isSteering()) {
            return false;
        }
        Path route = navigation.pathweaver$route();
        if (route == null || route.isDone()) return true;
        return wantsRoute && pending.kind != Kind.RECOMPUTE && pending.tick == navigation.pathweaver$now();
    }

    /** Gives the AI its answer now: the worker's if it is done, vanilla's own search if not. */
    public void answerNow() {
        AsyncSearch search = pending;
        if (search.isDone()) {
            deliver(search);
            return;
        }
        pending = null;
        search.cancel();
        settle(Outcome.ASKED_EARLY);
        answerWithVanilla(search);
    }

    /** A worker finished this search. Ignored when the mob no longer waits for it. */
    public void deliver(AsyncSearch search) {
        if (pending != search) return;
        pending = null;
        answeredLater = false;
        if (!navigation.pathweaver$mobIsHere()) {
            settle(Outcome.MOB_GONE);
        } else if (search.kind == Kind.BRAIN) {
            keepForBrain(search);
        } else if (navigation.pathweaver$route() != search.route) {
            settle(Outcome.REPLACED);
        } else {
            Outcome unusable = unusable(search);
            if (unusable == null) {
                use(search);
            } else {
                settle(unusable);
                answerWithVanilla(search);
            }
        }
    }

    private Outcome unusable(AsyncSearch search) {
        if (search.failure() != null) {
            return search.failure() instanceof NeedsServerThread ? Outcome.NEEDS_SERVER_THREAD : Outcome.FAILED;
        }
        return isOld(search) || navigation.pathweaver$movedFar(search) ? Outcome.TOO_LATE : null;
    }

    private void use(AsyncSearch search) {
        replacedInARow = 0;
        settle(search.result() == null ? Outcome.NO_ROUTE : Outcome.USED);
        navigation.pathweaver$adopt(search.result(), search.question.reachRange());
        answer(search, search.result());
        // The worker may have read a block just before it changed. Vanilla would have recomputed.
        if (navigation.pathweaver$terrainChanged(search)) navigation.pathweaver$recomputeSoon();
    }

    private void answerWithVanilla(AsyncSearch search) {
        Path route = navigation.pathweaver$searchNow(search.question, search.visitMultiplier);
        navigation.pathweaver$adopt(route, search.question.reachRange());
        answer(search, route);
    }

    /** What each vanilla caller does with the search result. */
    private void answer(AsyncSearch search, Path route) {
        switch (search.kind) {
            case MOVE_TO_POSITION -> navigation.pathweaver$follow(route, search.speed);
            case MOVE_TO_ENTITY -> {
                if (route != null) navigation.pathweaver$follow(route, search.speed);
            }
            case RECOMPUTE -> navigation.pathweaver$setRoute(route);
            case BRAIN -> throw new IllegalStateException("a brain collects its own route");
        }
    }

    /** Vanilla wants to recompute the route. False: a search is already out, so ask again next tick. */
    public boolean mayRecompute() {
        if (pending == null) return true;
        if (!isOld(pending)) return false;
        if (pending.kind == Kind.BRAIN) drop(Outcome.TOO_LATE);
        else answerNow();
        return true;
    }

    public void stopped() {
        if (pending == null) return;
        if (navigation.pathweaver$isSteering() && pending.kind != Kind.RECOMPUTE) {
            // The stuck check gave up on the old route. Vanilla would already be on the new one.
            pending.route = null;
        } else {
            drop(Outcome.STOPPED);
        }
    }

    public void speedChanged(double speed) {
        // The mob's own controls set the speed of the step it takes now: a rabbit's is 0 between two hops.
        if (pending != null && !navigation.pathweaver$isSteering()) pending.speed = speed;
    }

    /** Someone gave the navigation a route directly, so nobody waits for the search any more. */
    public void routeInstalled() {
        if (pending != null && !answeredLater) drop(Outcome.REPLACED);
    }

    private void drop(Outcome outcome) {
        AsyncSearch search = pending;
        pending = null;
        search.cancel();
        settle(outcome);
    }

    private void settle(Outcome outcome) {
        count.accept(outcome);
    }

    private boolean isOld(AsyncSearch search) {
        return navigation.pathweaver$now() - search.tick > MAX_AGE_TICKS;
    }

    // ---- Villager-style brains. They want the route itself, and may ask again next tick. ----

    /**
     * Whether a brain asking for a route should ask again next tick. On false the brain goes on, and
     * {@link #takeBrainRoute} has the answer or runs vanilla's search.
     */
    public boolean brainShouldWait(BlockPos asked, Supplier<Path> vanillaCall) {
        brainRoute = null;
        AsyncSearch ready = forBrain;
        forBrain = null;
        if (ready != null && asked.equals(brainAsked) && !isOld(ready)
                && !navigation.pathweaver$movedFar(ready) && !navigation.pathweaver$terrainChanged(ready)) {
            brainWaits = 0;
            brainRoute = ready.result();
            navigation.pathweaver$adopt(brainRoute, ready.question.reachRange());
            return false;
        }
        if (brainWaits >= MAX_BRAIN_WAITS) {
            brainWaits = 0;
            if (pending != null && pending.kind == Kind.BRAIN) drop(Outcome.ASKED_EARLY);
            return false;
        }
        if (pending == null || pending.kind != Kind.BRAIN || !asked.equals(brainAsked)) {
            brainAsked = asked.immutable();
            brainRoute = during(Kind.BRAIN, 0.0, navigation.pathweaver$route(), vanillaCall);
            if (!wasAnsweredLater()) {
                brainWaits = 0;
                return false;
            }
            brainRoute = null;
        }
        brainWaits++;
        return true;
    }

    /** The route found for the brain, once. Null means vanilla has to search. */
    public Path takeBrainRoute() {
        Path route = brainRoute;
        brainRoute = null;
        return route;
    }

    private void keepForBrain(AsyncSearch search) {
        Outcome unusable = unusable(search);
        if (unusable == null && search.result() != null) {
            settle(Outcome.HANDED_TO_BRAIN);
            forBrain = search;
        } else {
            settle(unusable == null ? Outcome.NO_ROUTE : unusable);
            brainWaits = MAX_BRAIN_WAITS;
        }
    }
}
