package dev.pathweaver.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.pathweaver.search.FailureBreaker.Report;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.SwimNodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class SmallPartsTest {
    // ---- Copying evaluators ----

    static class WithSetting extends WalkNodeEvaluator {
        int jump = 1;
    }

    static class WithCache extends WalkNodeEvaluator {
        final Map<Object, Object> cache = new HashMap<>();
    }

    static class WithFixedSetting extends WalkNodeEvaluator {
        final double reach = Math.random();
    }

    static class NeedsTwo extends WalkNodeEvaluator {
        NeedsTwo(int a, int b) { }
    }

    @Test
    void settingsComeAlong() throws ReflectiveOperationException {
        WithSetting original = new WithSetting();
        original.jump = 7;
        original.setCanOpenDoors(true);
        original.setCanPassDoors(false);
        original.setCanFloat(true);
        original.setCanWalkOverFences(true);
        WithSetting copy = (WithSetting) EvaluatorCloner.copyOf(original);
        assertEquals(7, copy.jump);
        assertTrue(copy.canOpenDoors() && copy.canFloat() && copy.canWalkOverFences() && !copy.canPassDoors());
    }

    @Test
    void whatCannotBeCopiedExactlyIsRefused() {
        assertFalse(EvaluatorCloner.canCopy(WithCache.class));
        assertFalse(EvaluatorCloner.canCopy(WithFixedSetting.class));
        assertFalse(EvaluatorCloner.canCopy(NeedsTwo.class));
        assertTrue(EvaluatorCloner.canCopy(WalkNodeEvaluator.class));
        assertTrue(EvaluatorCloner.canCopy(SwimNodeEvaluator.class));
    }

    // ---- Navigations from mods ----

    static class NotInstalled { }

    abstract static class MentionsAnotherMod extends PathNavigation {
        MentionsAnotherMod() {
            super(null, null);
        }

        abstract void use(NotInstalled other);
    }

    /** Asking such a class for its methods fails, which must not reach the mob's tick. */
    @Test
    void navigationThatMentionsAMissingModStaysVanilla() throws Exception {
        String name = MentionsAnotherMod.class.getName();
        ClassLoader here = getClass().getClassLoader();
        byte[] code;
        try (var in = here.getResourceAsStream(name.replace('.', '/') + ".class")) {
            code = in.readAllBytes();
        }
        Class<?> type = new ClassLoader(here) {
            @Override
            protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (wanted.equals(NotInstalled.class.getName())) throw new ClassNotFoundException(wanted);
                if (!wanted.equals(name)) return super.loadClass(wanted, resolve);
                Class<?> loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, code, 0, code.length);
            }
        }.loadClass(name);
        assertTrue(Eligibility.changesRoutes(type));
        assertFalse(Eligibility.changesRoutes(MentionsAnotherMod.class));
    }

    // ---- Failure counting ----

    @Test
    void burstOfErrorsSwitchesOffOnlyThatKind() {
        FailureBreaker breaker = new FailureBreaker();
        assertEquals(Report.FIRST, breaker.record(WithSetting.class, 0, 3));
        assertEquals(Report.NOTHING, breaker.record(WithSetting.class, 1, 3));
        assertEquals(Report.SWITCHED_OFF, breaker.record(WithSetting.class, 2, 3));
        assertTrue(breaker.isOff(WithSetting.class));
        assertFalse(breaker.isOff(WalkNodeEvaluator.class));
        assertEquals(List.of("WithSetting"), List.copyOf(breaker.off()));
    }

    @Test
    void rareErrorsDoNotAddUp() {
        FailureBreaker breaker = new FailureBreaker();
        for (int i = 0; i < 10; i++) breaker.record(WithSetting.class, i * (FailureBreaker.WINDOW_TICKS + 1L), 3);
        assertFalse(breaker.isOff(WithSetting.class));
        for (int i = 0; i < 10; i++) breaker.record(WithCache.class, i, 0);
        assertFalse(breaker.isOff(WithCache.class), "0 never switches off");
    }

    @Test
    void modsAreNamedFromTheStackTrace() {
        RuntimeException failure = new RuntimeException("outer", new IllegalStateException("inner"));
        failure.setStackTrace(new StackTraceElement[] {
            new StackTraceElement("net.minecraft.world.Thing", "handler$zza000$somemod$hook", "Thing.java", 1)});
        failure.getCause().setStackTrace(new StackTraceElement[] {
            new StackTraceElement("com.example.othermod.Rules", "check", "Rules.java", 1)});
        assertEquals(List.of("somemod", "othermod"),
            FailureBreaker.suspects(failure, Set.of("minecraft", "pathweaver", "somemod", "othermod", "absent")));
    }

    // ---- Blocks that changed meanwhile ----

    @Test
    void onlyLaterChangesNearTheRouteCount() {
        BlockChanges changes = new BlockChanges();
        List<Node> nodes = new ArrayList<>();
        for (int x = 0; x <= 10; x++) nodes.add(new Node(x, 64, 0));
        Path route = new Path(nodes, new BlockPos(10, 64, 0), true);
        Vec3 mob = new Vec3(0, 64, 0);
        BlockPos onTheWay = new BlockPos(5, 64, 0);
        changes.add(null, onTheWay);
        long start = changes.now();
        assertFalse(changes.affect(null, route, mob, start), "a change before the search is already in it");
        changes.add(null, new BlockPos(5, 64, 13));
        assertFalse(changes.affect(null, route, mob, start), "too far off");
        changes.add(null, onTheWay);
        assertTrue(changes.affect(null, route, mob, start));
        long quiet = changes.now();
        for (int i = 0; i <= BlockChanges.REMEMBERED; i++) changes.add(null, new BlockPos(900, 0, 0));
        assertTrue(changes.affect(null, route, mob, quiet), "too many to remember counts as changed");
    }

    // ---- Keeping a route ----

    @Test
    void routeIsKeptOnlyWithinTheSetting() {
        Path route = new Path(List.of(new Node(0, 0, 0), new Node(5, 0, 0)), new BlockPos(5, 0, 0), true);
        Question moved = new Question(Set.of(new BlockPos(6, 0, 0)), 8, false, 1, 32F);
        assertNull(RouteReuse.stillFits(moved, route, 1, 0), "off unless asked for");
        assertEquals(new BlockPos(6, 0, 0), RouteReuse.stillFits(moved, route, 1, 1));
        assertNull(RouteReuse.stillFits(new Question(Set.of(new BlockPos(7, 0, 0)), 8, false, 1, 32F), route, 1, 1));
        assertNull(RouteReuse.stillFits(moved, route, 0, 1), "found for another reach");
        assertNull(RouteReuse.stillFits(moved, new Path(List.of(new Node(5, 0, 0)), new BlockPos(5, 0, 0), false), 1, 1),
            "a route that falls short is not worth keeping");
    }

    // ---- Workers ----

    @Test
    void poolIsFullAtItsLimitAndFreesUp() throws InterruptedException {
        WorkerPool pool = new WorkerPool(1, 2);
        CountDownLatch hold = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(3);
        Runnable task = () -> {
            try {
                hold.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            done.countDown();
        };
        pool.submit(task);
        assertTrue(pool.hasRoom());
        pool.submit(task);
        assertFalse(pool.hasRoom());
        hold.countDown();
        while (pool.busy() > 0) Thread.onSpinWait();
        assertTrue(pool.hasRoom());
        pool.stop();
        assertEquals(1, done.getCount());
    }
}
