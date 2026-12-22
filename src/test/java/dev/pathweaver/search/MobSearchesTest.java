package dev.pathweaver.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.pathweaver.search.AsyncSearch.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** The rules of who gets which answer when, with the worker's timing under the test's control. */
class MobSearchesTest {
    private static final BlockPos A = new BlockPos(5, 0, 0);
    private static final BlockPos B = new BlockPos(0, 0, 5);

    private final List<Outcome> outcomes = new ArrayList<>();
    private final FakeNavigation navigation = new FakeNavigation();
    private final MobSearches searches = navigation.searches;

    private static Path pathTo(BlockPos target) {
        return new Path(List.of(new Node(0, 0, 0), new Node(target.getX(), target.getY(), target.getZ())), target, true);
    }

    private static Question questionFor(BlockPos target) {
        return new Question(Set.of(target), 8, false, 1, 32F);
    }

    /** What vanilla's moveTo does: search through createPath, follow the result, report whether it moves. */
    private boolean moveTo(BlockPos target, Kind kind) {
        Path found = searches.during(kind, 1.5, navigation.route, () -> navigation.createPath(target));
        boolean moving = false;
        if (kind == Kind.MOVE_TO_POSITION || found != null) {
            navigation.pathweaver$follow(found, 1.5);
            moving = found != null;
        }
        return searches.wasAnsweredLater() || moving;
    }

    private boolean moveTo(BlockPos target) {
        return moveTo(target, Kind.MOVE_TO_POSITION);
    }

    private AsyncSearch last() {
        return navigation.started.getLast();
    }

    private void workerFinds(Path route) {
        navigation.workerRoute = route;
        last().run();
    }

    private void endTick() {
        for (AsyncSearch search : List.copyOf(navigation.finished)) {
            search.deliver();
            search.release();
        }
        navigation.finished.clear();
        navigation.now++;
    }

    @Test
    void routeFromTheWorkerIsUsed() {
        assertTrue(moveTo(A), "vanilla callers must hear that the mob is moving");
        assertNull(navigation.route);
        Path route = pathTo(A);
        workerFinds(route);
        endTick();
        assertSame(route, navigation.route);
        assertEquals(1.5, navigation.speed);
        assertEquals(A, navigation.adopted);
        assertEquals(List.of(Outcome.USED), outcomes);
        assertEquals(0, navigation.serverSearches);
    }

    @Test
    void askingTooEarlySearchesOnTheServerThread() {
        moveTo(A);
        assertTrue(searches.owesAnswer(false));
        searches.answerNow();
        assertEquals(A, navigation.route.getTarget());
        assertEquals(1, navigation.serverSearches);
        assertEquals(1, navigation.released, "a search no worker started is released at once");
        last().run();
        endTick();
        assertEquals(List.of(Outcome.ASKED_EARLY), outcomes, "one search, one outcome");
    }

    @Test
    void askingWhenTheWorkerIsDoneUsesItsRoute() {
        moveTo(A);
        Path route = pathTo(A);
        workerFinds(route);
        searches.answerNow();
        assertSame(route, navigation.route);
        endTick();
        assertEquals(List.of(Outcome.USED), outcomes);
        assertEquals(0, navigation.serverSearches);
        assertEquals(1, navigation.released);
    }

    @Test
    void lateWorkerCannotOverwriteTheAnswer() {
        moveTo(A);
        AsyncSearch running = last();
        navigation.duringSearch = searches::answerNow; // the AI asks while the worker is in the middle of it
        running.run();
        Path answered = navigation.route;
        endTick();
        assertSame(answered, navigation.route);
        assertEquals(List.of(Outcome.ASKED_EARLY), outcomes);
        assertEquals(1, navigation.released, "released only after the worker is done with it");
    }

    @Test
    void routeInPlaceIsNotMistakenForTheNewOne() {
        navigation.route = pathTo(A);
        moveTo(B);
        assertFalse(searches.owesAnswer(false), "the mob is still walking, so it is not done");
        assertTrue(searches.owesAnswer(true), "but the route it asked for is another one");
        navigation.now++;
        assertFalse(searches.owesAnswer(true), "a tick later nobody expects a new route in the same breath");
    }

    @Test
    void steeringDoesNotForceAnAnswer() {
        moveTo(A);
        navigation.pathweaver$steering(true);
        assertFalse(searches.owesAnswer(true));
    }

    @Test
    void sameRequestAgainKeepsTheSearch() {
        moveTo(A);
        assertTrue(moveTo(A));
        assertEquals(1, navigation.started.size());
        assertEquals(List.of(), outcomes);
    }

    @Test
    void targetThatKeepsMovingGetsARouteAnyway() {
        moveTo(A);
        moveTo(B);
        assertEquals(2, navigation.started.size());
        assertTrue(moveTo(A));
        assertEquals(2, navigation.started.size(), "the third in a row is searched on the spot");
        assertEquals(A, navigation.route.getTarget());
        assertEquals(List.of(Outcome.REPLACED, Outcome.REPLACED), outcomes);
    }

    @Test
    void noRouteEndsAMoveToAPlaceButNotAChase() {
        Path old = pathTo(B);
        navigation.route = old;
        moveTo(A, Kind.MOVE_TO_ENTITY);
        workerFinds(null);
        endTick();
        assertSame(old, navigation.route, "vanilla keeps the old route when it finds none to an entity");
        moveTo(A, Kind.MOVE_TO_POSITION);
        workerFinds(null);
        endTick();
        assertNull(navigation.route, "and stops when it finds none to a position");
        assertEquals(List.of(Outcome.NO_ROUTE, Outcome.NO_ROUTE), outcomes);
    }

    @Test
    void failedOldOrMisplacedResultsAreSearchedAgain() {
        moveTo(A);
        navigation.workerFailure = new IllegalStateException("broken");
        last().run();
        endTick();
        assertEquals(A, navigation.route.getTarget());

        navigation.workerFailure = null;
        moveTo(B);
        navigation.now += MobSearches.MAX_AGE_TICKS + 1;
        workerFinds(pathTo(B));
        endTick();
        assertEquals(B, navigation.route.getTarget());

        moveTo(A);
        navigation.movedFar = true;
        workerFinds(pathTo(A));
        endTick();
        assertEquals(A, navigation.route.getTarget());

        assertEquals(List.of(Outcome.FAILED, Outcome.TOO_LATE, Outcome.TOO_LATE), outcomes);
        assertEquals(3, navigation.serverSearches);
    }

    @Test
    void stopMeansStop() {
        moveTo(A);
        searches.stopped();
        workerFinds(pathTo(A));
        endTick();
        assertNull(navigation.route);
        assertEquals(List.of(Outcome.STOPPED), outcomes);
    }

    @Test
    void stuckCheckOnTheOldRouteKeepsTheNewRequest() {
        navigation.route = pathTo(B);
        moveTo(A);
        navigation.pathweaver$steering(true);
        searches.stopped();
        navigation.route = null;
        navigation.pathweaver$steering(false);
        Path route = pathTo(A);
        workerFinds(route);
        endTick();
        assertSame(route, navigation.route);
    }

    @Test
    void routeGivenDirectlyWins() {
        moveTo(A);
        Path direct = pathTo(B);
        navigation.pathweaver$follow(direct, 1.0);
        assertFalse(searches.owesAnswer(true), "nobody asks for the replaced request any more");
        workerFinds(pathTo(A));
        endTick();
        assertSame(direct, navigation.route);
        assertEquals(List.of(Outcome.REPLACED), outcomes);
    }

    @Test
    void goneMobGetsNothing() {
        moveTo(A);
        navigation.here = false;
        workerFinds(pathTo(A));
        endTick();
        assertNull(navigation.route);
        assertEquals(List.of(Outcome.MOB_GONE), outcomes);
    }

    @Test
    void recomputeWaitsForASearchThatIsOut() {
        assertTrue(searches.mayRecompute());
        moveTo(A);
        assertFalse(searches.mayRecompute());
        navigation.now += MobSearches.MAX_AGE_TICKS + 1;
        assertTrue(searches.mayRecompute(), "but not for ever");
        assertEquals(A, navigation.route.getTarget());
    }

    @Test
    void changedTerrainAsksForARecompute() {
        moveTo(A);
        navigation.terrainChanged = true;
        workerFinds(pathTo(A));
        endTick();
        assertTrue(navigation.recomputeSoon);
        assertEquals(A, navigation.route.getTarget(), "the route is still used until then");
    }

    /** Vanilla refuses a mob in the air. The request it accepted before that still counts. */
    @Test
    void refusedRequestLeavesTheEarlierOneAlone() {
        assertTrue(moveTo(A, Kind.MOVE_TO_ENTITY));
        navigation.inTheAir = true;
        assertFalse(moveTo(B, Kind.MOVE_TO_ENTITY));
        Path route = pathTo(A);
        workerFinds(route);
        endTick();
        assertSame(route, navigation.route);
        assertEquals(List.of(Outcome.USED), outcomes);
    }

    @Test
    void speedSetWhileWaitingCounts() {
        moveTo(A);
        searches.speedChanged(2.5);
        workerFinds(pathTo(A));
        endTick();
        assertEquals(2.5, navigation.speed);
    }

    /** A rabbit's move control sets the speed to 0 on every tick between two hops. */
    @Test
    void speedSetByTheControlsDoesNot() {
        moveTo(A);
        navigation.pathweaver$steering(true);
        searches.speedChanged(0.0);
        navigation.pathweaver$steering(false);
        workerFinds(pathTo(A));
        endTick();
        assertEquals(1.5, navigation.speed);
    }

    @Test
    void refusedSearchStaysVanilla() {
        navigation.refuse = true;
        assertTrue(moveTo(A));
        assertEquals(A, navigation.route.getTarget());
        assertEquals(List.of(), outcomes);
    }

    // ---- Villager-style brains ----

    private boolean brainWaits(BlockPos asked) {
        return searches.brainShouldWait(asked, () -> navigation.createPath(asked));
    }

    @Test
    void brainWaitsOneTickAndGetsTheRoute() {
        assertTrue(brainWaits(A));
        Path route = pathTo(A);
        workerFinds(route);
        endTick();
        assertNull(navigation.route, "the brain decides when to start walking");
        assertFalse(brainWaits(A));
        assertSame(route, searches.takeBrainRoute());
        assertNull(searches.takeBrainRoute(), "handed over once");
        assertEquals(List.of(Outcome.HANDED_TO_BRAIN), outcomes);
    }

    @Test
    void brainNeverWaitsLongerThanTwoTicks() {
        assertTrue(brainWaits(A));
        endTick();
        assertTrue(brainWaits(A));
        endTick();
        assertFalse(brainWaits(A));
        assertNull(searches.takeBrainRoute(), "null sends the brain to vanilla's search");
        assertEquals(List.of(Outcome.ASKED_EARLY), outcomes);
    }

    @Test
    void brainDoesNotGetARouteToSomewhereElse() {
        brainWaits(A);
        workerFinds(pathTo(A));
        endTick();
        assertTrue(brainWaits(B), "a new question, so a new search");
        assertEquals(2, navigation.started.size());
    }

    @Test
    void brainGoesToVanillaAfterAFailedSearch() {
        brainWaits(A);
        navigation.workerFailure = new IllegalStateException("broken");
        last().run();
        endTick();
        assertFalse(brainWaits(A));
        assertNull(searches.takeBrainRoute());
        assertEquals(List.of(Outcome.FAILED), outcomes);
    }

    @Test
    void brainUsesARouteFoundOnTheSpot() {
        navigation.refuse = true;
        assertFalse(brainWaits(A));
        assertEquals(A, searches.takeBrainRoute().getTarget(), "the search already ran, so it is not run again");
    }

    /** A navigation without a world. createPath and moveTo(Path) do what the mixin and vanilla do together. */
    private final class FakeNavigation implements SearchableNavigation {
        final List<AsyncSearch> started = new ArrayList<>();
        final List<AsyncSearch> finished = new ArrayList<>();
        final MobSearches searches = new MobSearches(this, outcomes::add);
        Path route;
        double speed;
        BlockPos adopted;
        long now;
        int serverSearches;
        int released;
        boolean here = true;
        boolean refuse;
        boolean movedFar;
        boolean terrainChanged;
        boolean recomputeSoon;
        boolean inTick;
        boolean inTheAir;
        Path workerRoute;
        Throwable workerFailure;
        Runnable duringSearch = () -> { };

        Path createPath(BlockPos target) {
            Question question = questionFor(target);
            if (searches.isOpen() && searches.takeOver(question)) return searches.routeMeanwhile();
            return inTheAir ? null : pathTo(target);
        }

        @Override public AsyncSearch pathweaver$begin(Kind kind, Question question, double speed, Path route) {
            if (refuse) return null;
            AsyncSearch search = new AsyncSearch(searches, kind, question, speed, 1F, route, now, 0L, Vec3.ZERO,
                new AsyncSearch.Job() {
                    @Override public Path search() {
                        duringSearch.run();
                        if (workerFailure instanceof RuntimeException failure) throw failure;
                        return workerRoute;
                    }

                    @Override public void release() {
                        released++;
                    }

                    @Override public Class<?> evaluator() {
                        return Object.class;
                    }
                }, finished::add);
            started.add(search);
            return search;
        }

        @Override public Path pathweaver$searchNow(Question question, float visitMultiplier) {
            serverSearches++;
            return pathTo(question.targets().iterator().next());
        }

        @Override public void pathweaver$follow(Path followed, double followSpeed) {
            searches.routeInstalled();
            route = followed;
            if (followed != null) speed = followSpeed;
        }

        @Override public void pathweaver$adopt(Path found, int reachRange) {
            if (found != null) adopted = found.getTarget();
        }

        @Override public MobSearches pathweaver$searches() { return searches; }
        @Override public Path pathweaver$route() { return route; }
        @Override public void pathweaver$setRoute(Path newRoute) { route = newRoute; }
        @Override public boolean pathweaver$needsNoSearch(Question question) { return inTheAir; }
        @Override public boolean pathweaver$mobIsHere() { return here; }
        @Override public boolean pathweaver$movedFar(AsyncSearch search) { return movedFar; }
        @Override public boolean pathweaver$terrainChanged(AsyncSearch search) { return terrainChanged; }
        @Override public void pathweaver$recomputeSoon() { recomputeSoon = true; }
        @Override public long pathweaver$now() { return now; }
        @Override public void pathweaver$steering(boolean value) { inTick = value; }
        @Override public boolean pathweaver$isSteering() { return inTick; }
        @Override public NodeEvaluator pathweaver$evaluator() { return null; }
        @Override public PathFinder pathweaver$finder() { return null; }
    }
}
