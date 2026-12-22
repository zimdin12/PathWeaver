package dev.pathweaver.gametest;

import static dev.pathweaver.gametest.Mobs.check;

import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.search.NeedsServerThread;
import dev.pathweaver.search.Outcome;
import dev.pathweaver.search.Question;
import dev.pathweaver.search.SearchableNavigation;
import dev.pathweaver.search.SearchWorker;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** When a worker cannot do a search, the mob still gets its route. */
public final class FailureTest {
    /** Another mod's movement rules, which break away from the server thread. */
    public static final class BreaksOnWorkers extends WalkNodeEvaluator {
        @Override
        public int getNeighbors(Node[] neighbors, Node node) {
            if (SearchWorker.isSearching()) throw new IllegalStateException("not on this thread");
            return super.getNeighbors(neighbors, node);
        }
    }

    @GameTest
    public void errorOnAWorkerFallsBack(GameTestHelper helper) throws ReflectiveOperationException {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 1);
        PathNavigation navigation = zombie.getNavigation();
        useEvaluator(zombie, new BreaksOnWorkers());
        PathWeaverRuntime runtime = PathWeaverRuntime.get();
        long failed = runtime.ended(Outcome.FAILED);
        BlockPos target = helper.absolutePos(new BlockPos(6, 2, 6));
        int[] asked = {0};
        helper.succeedWhen(() -> {
            if (asked[0] > 0) check(helper, Mobs.route(zombie) != null, "the mob got no route");
            if (asked[0]++ < 5) {
                navigation.stop();
                zombie.setOnGround(true);
                Mobs.asAi(zombie, () -> navigation.moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0));
            }
            check(helper, asked[0] > 5, "still asking");
            check(helper, runtime.isOff(BreaksOnWorkers.class), "the broken kind was not switched off");
            check(helper, runtime.ended(Outcome.FAILED) > failed, "the failures were not counted");
            check(helper, !runtime.isOff(WalkNodeEvaluator.class), "vanilla walking was switched off with it");
        });
    }

    /** A block rule that looks at the world may only be asked on the server thread. */
    @GameTest
    public void worldDependentRuleGoesBackToTheServerThread(GameTestHelper helper) {
        Mobs.floor(helper);
        helper.setBlock(3, 2, 3, Blocks.LODESTONE);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 3);
        BlockPos target = helper.absolutePos(new BlockPos(6, 2, 3));
        boolean refused = false;
        try {
            SameRouteTest.onWorker(zombie, (SearchableNavigation) zombie.getNavigation(),
                new Question(Set.of(target), 8, false, 1, 24.0F));
        } catch (NeedsServerThread expected) {
            refused = true;
        }
        check(helper, refused, "the rule was asked on a worker");
        long back = PathWeaverRuntime.get().ended(Outcome.NEEDS_SERVER_THREAD);
        Mobs.asAi(zombie, () ->
            zombie.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0));
        helper.succeedWhen(() -> {
            Path route = Mobs.route(zombie);
            check(helper, route != null && route.canReach(), "no route yet");
            check(helper, PathWeaverRuntime.get().ended(Outcome.NEEDS_SERVER_THREAD) > back, "it did not go back");
        });
    }

    /** Another mod's navigation that edits what vanilla's createPath returns. */
    public static final class EditsRoutes extends GroundPathNavigation {
        EditsRoutes(Mob mob) {
            super(mob, mob.level());
        }

        @Override
        public Path createPath(BlockPos target, int reach) {
            Path found = super.createPath(target, reach);
            return found == null ? null : new Path(List.of(found.getNode(0)), target, false);
        }
    }

    @GameTest
    public void navigationThatEditsRoutesStaysVanilla(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 1);
        EditsRoutes navigation = new EditsRoutes(zombie);
        BlockPos target = helper.absolutePos(new BlockPos(6, 2, 6));
        long started = PathWeaverRuntime.get().started();
        Mobs.asAi(zombie, () -> navigation.moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0));
        check(helper, PathWeaverRuntime.get().started() == started, "its search went to a worker");
        check(helper, ((SearchableNavigation) (PathNavigation) navigation).pathweaver$route().getNodeCount() == 1, "its edit was lost");
        helper.succeed();
    }

    static void useEvaluator(Mob mob, WalkNodeEvaluator evaluator) throws ReflectiveOperationException {
        evaluator.setCanFloat(true);
        set(mob.getNavigation(), "nodeEvaluator", evaluator);
        set(mob.getNavigation(), "pathFinder", new PathFinder(evaluator, 256));
    }

    private static void set(PathNavigation navigation, String field, Object value) throws ReflectiveOperationException {
        Field target = PathNavigation.class.getDeclaredField(field);
        target.setAccessible(true);
        target.set(navigation, value);
    }
}
