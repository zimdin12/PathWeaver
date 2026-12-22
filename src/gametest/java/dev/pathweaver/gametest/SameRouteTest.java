package dev.pathweaver.gametest;

import static dev.pathweaver.gametest.Mobs.check;

import dev.pathweaver.PathWeaver;
import dev.pathweaver.mixin.MobAccessor;
import dev.pathweaver.search.Eligibility;
import dev.pathweaver.search.PreparedSearch;
import dev.pathweaver.search.Question;
import dev.pathweaver.search.SearchableNavigation;
import dev.pathweaver.search.SearchWorker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/** A worker finds the same route as the server thread, block for block, for every mob in the game. */
public final class SameRouteTest {
    private static final int VISITED_NODES = 1024;
    private static final BlockPos MOVED_ON = new BlockPos(3, 5, 2);

    @GameTest
    public void onLand(GameTestHelper helper) {
        Mobs.floor(helper);
        // A course with the block kinds vanilla treats specially, and GOLD_BLOCK, which a mod's rule forbids.
        Block[] row = {Blocks.MAGMA_BLOCK, Blocks.SOUL_SAND, Blocks.HONEY_BLOCK, Blocks.GOLD_BLOCK, Blocks.WATER,
            Blocks.OAK_LEAVES, Blocks.STONE_SLAB, Blocks.POWDER_SNOW};
        for (int x = 0; x < 8; x++) helper.setBlock(x, 1, 3, row[x]);
        Mobs.fill(helper, 0, 2, 5, 6, 2, 5, Blocks.OAK_FENCE);
        helper.setBlock(3, 2, 5, Blocks.OAK_FENCE_GATE);
        helper.setBlock(2, 2, 1, Blocks.CACTUS);
        helper.setBlock(5, 2, 1, Blocks.SWEET_BERRY_BUSH);
        helper.setBlock(1, 2, 6, Blocks.CAULDRON);
        helper.setBlock(6, 2, 2, Blocks.SHULKER_BOX);
        compareEveryMob(helper, new BlockPos(1, 2, 0), 100);
    }

    @GameTest
    public void inWater(GameTestHelper helper) {
        Mobs.fill(helper, 0, 1, 0, 7, 4, 7, Blocks.STONE);
        Mobs.fill(helper, 1, 2, 1, 6, 4, 6, Blocks.WATER);
        Mobs.fill(helper, 1, 2, 3, 5, 3, 3, Blocks.STONE);
        helper.setBlock(3, 2, 5, Blocks.KELP);
        compareEveryMob(helper, new BlockPos(1, 2, 1), 100);
    }

    /** Mobs avoid rails unless they stand on one, and look closer at the way out when they start inside a door. */
    @GameTest
    public void fromADoorwayAcrossRails(GameTestHelper helper) {
        Mobs.floor(helper);
        BlockPos start = new BlockPos(1, 2, 1);
        helper.setBlock(start.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        helper.setBlock(start, Blocks.IRON_DOOR.defaultBlockState());
        for (int x = 0; x < 6; x++) helper.setBlock(x, 2, 3, Blocks.RAIL);
        // Where onWorker() moves the mob: on a rail, so a search that looks at the mob now would cross the others.
        helper.setBlock(start.offset(MOVED_ON).below(), Blocks.STONE);
        helper.setBlock(start.offset(MOVED_ON), Blocks.RAIL);
        compareEveryMob(helper, start, 100);
    }

    /** Mods and commands can let mobs step higher than a block, which the search asks the mob's attributes. */
    @GameTest
    public void withHigherSteps(GameTestHelper helper) {
        Mobs.floor(helper);
        Mobs.fill(helper, 3, 2, 0, 3, 3, 7, Blocks.STONE);
        Mob zombie = Mobs.still(helper, "zombie", 1, 2, 3);
        zombie.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(2.0);
        SearchableNavigation navigation = (SearchableNavigation) zombie.getNavigation();
        Question question = new Question(Set.of(helper.absolutePos(new BlockPos(6, 2, 3))), 8, false, 1, 24.0F);
        Path worker = onWorker(zombie, navigation, question);
        check(helper, worker != null && worker.canReach(), "the worker found no way over the wall");
        check(helper, Mobs.describe(navigation.pathweaver$searchNow(question, 1.0F)).equals(Mobs.describe(worker)),
            "vanilla goes another way");
        helper.succeed();
    }

    private static void compareEveryMob(GameTestHelper helper, BlockPos start, int leastRoutes) {
        List<String> differences = new ArrayList<>();
        int routes = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (!(type.create(helper.getLevel(), EntitySpawnReason.COMMAND) instanceof Mob mob)) continue;
            SearchableNavigation navigation = (SearchableNavigation) mob.getNavigation();
            if (Eligibility.reasonToStay(mob.getNavigation(), navigation.pathweaver$evaluator(), navigation.pathweaver$finder()) != null) continue;
            BlockPos from = helper.absolutePos(start);
            mob.setPos(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
            mob.setOnGround(true);
            navigation.pathweaver$finder().setMaxVisitedNodes(VISITED_NODES);
            for (BlockPos to : List.of(new BlockPos(6, 2, 6), new BlockPos(1, 2, 4), new BlockPos(6, 3, 1))) {
                Question question = new Question(Set.of(helper.absolutePos(to)), 8, false, 1, 24.0F);
                // Small flyers that start inside a block pick a random free spot next to it.
                mob.getRandom().setSeed(7);
                Path vanilla = navigation.pathweaver$searchNow(question, 1.0F);
                Map<PathType, Float> costsBefore = new HashMap<>(((MobAccessor) mob).pathweaver$pathCosts());
                mob.getRandom().setSeed(7);
                Path worker = onWorker(mob, navigation, question);
                if (vanilla != null && vanilla.getNodeCount() > 1) routes++;
                if (!Mobs.describe(vanilla).equals(Mobs.describe(worker))) {
                    differences.add(EntityType.getKey(type) + " to " + to.toShortString() + "\n  vanilla: "
                        + Mobs.describe(vanilla) + "\n  worker:  " + Mobs.describe(worker));
                }
                if (!costsBefore.equals(((MobAccessor) mob).pathweaver$pathCosts())) {
                    differences.add(EntityType.getKey(type) + " was left with other path costs");
                }
            }
        }
        PathWeaver.LOG.info("SameRouteTest compared {} real routes", routes);
        check(helper, routes >= leastRoutes, "only " + routes + " mobs had a route to compare");
        check(helper, differences.isEmpty(), differences.size() + " differences: " + String.join("\n", differences));
        helper.succeed();
    }

    static Path onWorker(Mob mob, SearchableNavigation navigation, Question question) {
        try {
            PreparedSearch search = new PreparedSearch(mob, navigation.pathweaver$evaluator(), VISITED_NODES, 1.0F, question);
            Object[] answer = new Object[1];
            // The mob moves on before the worker starts. The route has to be the one from where it stood.
            Vec3 stood = mob.position();
            mob.setPos(stood.x + MOVED_ON.getX(), stood.y + MOVED_ON.getY(), stood.z + MOVED_ON.getZ());
            mob.setOnGround(false);
            SearchWorker worker = new SearchWorker(() -> {
                try {
                    answer[0] = search.search();
                } catch (Throwable failure) {
                    answer[0] = failure;
                }
            }, "test worker");
            worker.start();
            worker.join();
            search.release();
            mob.setPos(stood);
            mob.setOnGround(true);
            if (answer[0] instanceof RuntimeException failure) throw failure;
            if (answer[0] instanceof Throwable failure) throw new IllegalStateException(failure);
            return (Path) answer[0];
        } catch (ReflectiveOperationException | InterruptedException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
