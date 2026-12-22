package dev.pathweaver.gametest;

import static dev.pathweaver.gametest.Mobs.check;

import dev.pathweaver.PathWeaverRuntime;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.level.block.Blocks;

/** A right route is not enough: every kind of mob has its own legs. They ask once, and have to get there. */
public final class ArrivalTest {
    private static final List<String> KINDS = List.of("rabbit", "zombie", "spider", "cow", "chicken", "fox", "wolf", "cat",
        "turtle", "horse", "llama", "panda", "polar_bear", "iron_golem");
    private static final int TICKS_EACH = 300;

    /** Goes to one place, once. */
    private static final class GoOnce extends Goal {
        final Mob mob;
        final BlockPos target;
        boolean asked;
        long sentToWorkers;

        GoOnce(Mob mob, BlockPos target) {
            this.mob = mob;
            this.target = target;
            setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return !asked && mob.onGround() && mob.tickCount > 10;
        }

        @Override
        public boolean canContinueToUse() {
            return !mob.getNavigation().isDone();
        }

        @Override
        public void start() {
            asked = true;
            long before = PathWeaverRuntime.get().started();
            mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            sentToWorkers = PathWeaverRuntime.get().started() - before;
        }
    }

    @GameTest(maxTicks = 15 * TICKS_EACH)
    public void everyKindArrives(GameTestHelper helper) throws ReflectiveOperationException {
        Mobs.floor(helper);
        for (int i = 0; i < 8; i++) {
            Mobs.fill(helper, i, 2, 0, i, 4, 0, Blocks.GLASS);
            Mobs.fill(helper, i, 2, 7, i, 4, 7, Blocks.GLASS);
            Mobs.fill(helper, 0, 2, i, 0, 4, i, Blocks.GLASS);
            Mobs.fill(helper, 7, 2, i, 7, 4, i, Blocks.GLASS);
        }
        BlockPos target = helper.absolutePos(new BlockPos(5, 2, 5));
        Field goals = Mob.class.getDeclaredField("goalSelector");
        goals.setAccessible(true);
        List<String> problems = new ArrayList<>();
        int[] kind = {-1};
        int[] ticks = {0};
        GoOnce[] walking = {null};
        helper.onEachTick(() -> {
            GoOnce now = walking[0];
            if (now != null) {
                double left = Math.sqrt(now.mob.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5));
                boolean arrived = now.asked && left < 2.0;
                if (!arrived && ++ticks[0] < TICKS_EACH) return;
                String name = KINDS.get(kind[0]);
                if (!arrived) problems.add(name + " is still " + String.format("%.1f", left) + " blocks away");
                if (now.sentToWorkers != 1) problems.add(name + " was not searched for on a worker");
                now.mob.discard();
            }
            if (++kind[0] == KINDS.size()) {
                check(helper, problems.isEmpty(), String.join(", ", problems));
                helper.succeed();
                walking[0] = null;
                return;
            }
            if (kind[0] > KINDS.size()) return;
            Mob mob = helper.spawn(Mobs.<Mob>type(KINDS.get(kind[0])), new BlockPos(2, 2, 2));
            mob.setPersistenceRequired();
            try {
                GoalSelector own = (GoalSelector) goals.get(mob);
                own.removeAllGoals(goal -> true);
                walking[0] = new GoOnce(mob, target);
                own.addGoal(0, walking[0]);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException(failure);
            }
            ticks[0] = 0;
        });
    }
}
