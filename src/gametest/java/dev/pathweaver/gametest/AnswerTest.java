package dev.pathweaver.gametest;

import static dev.pathweaver.gametest.Mobs.check;

import dev.pathweaver.PathWeaver;
import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.search.Outcome;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;

/** Mobs in a running world get the route they asked for, when their AI looks for it. */
public final class AnswerTest {
    private static boolean moveTo(GameTestHelper helper, Mob mob, BlockPos target) {
        BlockPos to = helper.absolutePos(target);
        boolean[] moves = new boolean[1];
        Mobs.asAi(mob, () -> moves[0] = mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.25));
        return moves[0];
    }

    private static Path askForRoute(Mob mob) {
        Path[] route = new Path[1];
        Mobs.asAi(mob, () -> route[0] = mob.getNavigation().getPath());
        return route[0];
    }

    private static boolean reaches(Path route, GameTestHelper helper, BlockPos target) {
        return route != null && route.canReach()
            && route.getEndNode().asBlockPos().distManhattan(helper.absolutePos(target)) <= 1;
    }

    /** The search reaches a worker, and the route is there a tick later without anyone asking. */
    @GameTest
    public void routeArrivesFromAWorker(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 1);
        BlockPos target = new BlockPos(6, 2, 6);
        long before = PathWeaverRuntime.get().started();
        check(helper, moveTo(helper, zombie, target), "the move was refused");
        check(helper, PathWeaverRuntime.get().started() == before + 1, "the search did not go to a worker");
        helper.succeedWhen(() -> check(helper, reaches(Mobs.route(zombie), helper, target), "no route yet"));
    }

    /** AI that asks for a route and looks at it in the next line, as a bee flying home does. */
    @GameTest
    public void routeIsThereWhenAskedAtOnce(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 1);
        PathNavigation navigation = zombie.getNavigation();
        BlockPos first = new BlockPos(6, 2, 6);
        BlockPos second = new BlockPos(6, 2, 1);
        moveTo(helper, zombie, first);
        check(helper, reaches(askForRoute(zombie), helper, first), "getPath() did not answer");
        // Now with a route already in place, which must not be mistaken for the new one.
        moveTo(helper, zombie, second);
        check(helper, reaches(askForRoute(zombie), helper, second), "getPath() gave the old route");
        navigation.stop();
        moveTo(helper, zombie, first);
        Mobs.asAi(zombie, () -> check(helper, !navigation.isDone(), "isDone() did not answer"));
        navigation.stop();
        moveTo(helper, zombie, second);
        navigation.stop();
        check(helper, navigation.isDone() && navigation.getPath() == null, "stop() did not stop");
        helper.runAfterDelay(5, () -> {
            check(helper, Mobs.route(zombie) == null, "a cancelled search still moved the mob");
            helper.succeed();
        });
    }

    /**
     * Code outside the mob's tick must not set off a search. Lithium asks every mob for its route while its chunk
     * unloads, and answering there loaded chunks inside the unloading and crashed the server.
     */
    @GameTest
    public void askingFromOutsideChangesNothing(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 1);
        Mob other = Mobs.still(helper, "zombie", 1, 2, 3);
        BlockPos target = new BlockPos(6, 2, 6);
        PathWeaverRuntime runtime = PathWeaverRuntime.get();
        moveTo(helper, zombie, target);
        long early = runtime.ended(Outcome.ASKED_EARLY);
        check(helper, zombie.getNavigation().getPath() == null && zombie.getNavigation().isDone(), "an answer appeared");
        Mobs.asAi(other, () -> check(helper, zombie.getNavigation().getPath() == null, "another mob's tick got an answer"));
        check(helper, runtime.ended(Outcome.ASKED_EARLY) == early, "a search ran for someone else");
        // And a request from outside is vanilla's from start to end.
        long started = runtime.started();
        BlockPos to = helper.absolutePos(target);
        check(helper, other.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0), "the move was refused");
        check(helper, runtime.started() == started, "a request from outside went to a worker");
        check(helper, reaches(other.getNavigation().getPath(), helper, target), "a request from outside got no route");
        helper.succeedWhen(() -> check(helper, reaches(Mobs.route(zombie), helper, target), "no route yet"));
    }

    @GameTest
    public void spiderChases(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob spider = Mobs.still(helper, "spider", 1, 2, 1);
        Mob prey = Mobs.still(helper, "pig", 6, 2, 6);
        long before = PathWeaverRuntime.get().started();
        Mobs.asAi(spider, () -> check(helper, spider.getNavigation().moveTo(prey, 1.0), "the chase was refused"));
        check(helper, PathWeaverRuntime.get().started() == before + 1, "the search did not go to a worker");
        helper.succeedWhen(() -> check(helper, reaches(Mobs.route(spider), helper, new BlockPos(6, 2, 6)), "no route yet"));
    }

    /** A wall goes up right after the search starts. Vanilla's route would already have been recomputed. */
    @GameTest
    public void newWallIsNoticed(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 3);
        moveTo(helper, zombie, new BlockPos(6, 2, 3));
        Mobs.fill(helper, 3, 2, 0, 3, 4, 6, Blocks.STONE);
        helper.succeedWhen(() -> {
            Path route = Mobs.route(zombie);
            check(helper, route != null && route.canReach(), "no route yet");
            for (int i = 0; i < route.getNodeCount(); i++) {
                check(helper, zombie.level().getBlockState(route.getNodePos(i)).isAir(), "the route runs into the wall");
            }
        });
    }

    /** While a recompute is out, the mob keeps the route it has. */
    @GameTest(maxTicks = 120)
    public void recomputeKeepsTheOldRouteMeanwhile(GameTestHelper helper) {
        Mobs.floor(helper);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 1);
        moveTo(helper, zombie, new BlockPos(6, 2, 6));
        boolean[] asked = new boolean[1];
        helper.onEachTick(() -> {
            // Vanilla recomputes at most every 20 ticks, and tests next door change blocks close enough to cause one.
            long since = helper.getLevel().getGameTime() - lastRecompute(zombie);
            if (asked[0] || helper.getTick() < 60 || since <= 20) return;
            asked[0] = true;
            PathWeaver.LOG.info("AnswerTest recomputes at tick {}, {} after the last time", helper.getTick(), since);
            Path before = Mobs.route(zombie);
            check(helper, before != null, "the first route is gone");
            zombie.setOnGround(true);
            long started = PathWeaverRuntime.get().started();
            Mobs.asAi(zombie, () -> zombie.getNavigation().recomputePath());
            check(helper, PathWeaverRuntime.get().started() == started + 1, "the recompute did not go to a worker");
            check(helper, Mobs.route(zombie) == before, "the mob lost its route");
            helper.succeedWhen(() -> check(helper, Mobs.route(zombie) != null && Mobs.route(zombie) != before,
                "the route was not recomputed"));
        });
    }

    private static long lastRecompute(Mob mob) {
        try {
            Field time = PathNavigation.class.getDeclaredField("timeLastRecompute");
            time.setAccessible(true);
            return time.getLong(mob.getNavigation());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** The reported bug: a bee going home forgot its hive when the route was not there at once. */
    @GameTest(maxTicks = 400)
    public void beeKeepsItsHive(GameTestHelper helper) {
        BlockPos hive = new BlockPos(6, 3, 3);
        helper.setBlock(hive, Blocks.BEEHIVE);
        Bee bee = helper.spawn(Mobs.<Bee>type("bee"), new BlockPos(1, 3, 3));
        bee.setHivePos(helper.absolutePos(hive));
        bee.setStayOutOfHiveCountdown(0);
        try {
            var nectar = Bee.class.getDeclaredMethod("setHasNectar", boolean.class);
            nectar.setAccessible(true);
            nectar.invoke(bee, true);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
        helper.onEachTick(() -> check(helper, bee.isRemoved() || !bee.getBlacklistedHives().contains(helper.absolutePos(hive)),
            "the bee gave up on its hive"));
        helper.succeedWhen(() -> check(helper, bee.isRemoved(), "the bee is not home yet"));
    }

    /** Villagers walk to the place their brain picked, on a route from a worker. */
    @GameTest(maxTicks = 300)
    public void villagerWalks(GameTestHelper helper) {
        Mobs.floor(helper);
        Mobs.fill(helper, 3, 2, 1, 3, 3, 7, Blocks.STONE);
        Villager villager = helper.spawn(Mobs.<Villager>type("villager"), new BlockPos(1, 2, 6));
        BlockPos target = helper.absolutePos(new BlockPos(6, 2, 6));
        BlockPos detour = helper.absolutePos(new BlockPos(1, 2, 1));
        long before = PathWeaverRuntime.get().ended(Outcome.HANDED_TO_BRAIN);
        // The place changes while it walks, and the brain has to turn the villager around.
        helper.onEachTick(() -> villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
            new WalkTarget(helper.getTick() < 15 ? detour : target, 0.6F, 1)));
        helper.succeedWhen(() -> {
            check(helper, villager.blockPosition().distManhattan(target) <= 1, "the villager is not there yet");
            check(helper, PathWeaverRuntime.get().ended(Outcome.HANDED_TO_BRAIN) >= before + 2,
                "the routes did not come from workers");
        });
    }
}
