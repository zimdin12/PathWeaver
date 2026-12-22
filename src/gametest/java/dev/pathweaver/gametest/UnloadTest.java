package dev.pathweaver.gametest;

import static dev.pathweaver.gametest.Mobs.check;

import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.search.SearchWorker;
import java.util.concurrent.CountDownLatch;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** The chunk under a mob unloads while a worker still searches for it. */
public final class UnloadTest {
    private static final CountDownLatch HELD = new CountDownLatch(1);

    public static final class HangsOnWorkers extends WalkNodeEvaluator {
        @Override
        public int getNeighbors(Node[] neighbors, Node node) {
            try {
                if (SearchWorker.isSearching()) HELD.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            return super.getNeighbors(neighbors, node);
        }
    }

    /**
     * Run with -Plithium for this to mean anything: Lithium asks the mob for its route during the unload. When
     * PathWeaver answered, the server crashed, so there is nothing to check but that the world goes on.
     */
    @GameTest(maxTicks = 600)
    public void chunkUnloadsUnderASearchingMob(GameTestHelper helper) throws ReflectiveOperationException {
        ServerLevel level = helper.getLevel();
        BlockPos place = helper.absolutePos(BlockPos.ZERO).offset(3000, 20, 3000);
        int chunkX = SectionPos.blockToSectionCoord(place.getX());
        int chunkZ = SectionPos.blockToSectionCoord(place.getZ());
        level.setChunkForced(chunkX, chunkZ, true);
        level.getChunk(chunkX, chunkZ);
        for (BlockPos floor : BlockPos.betweenClosed(place.offset(0, -1, 0), place.offset(5, -1, 0))) {
            level.setBlock(floor, Blocks.STONE.defaultBlockState(), 2);
        }
        Mob zombie = (Mob) Mobs.type("zombie").create(level, EntitySpawnReason.COMMAND);
        zombie.setPos(place.getX() + 0.5, place.getY(), place.getZ() + 0.5);
        zombie.setPersistenceRequired();
        FailureTest.useEvaluator(zombie, new HangsOnWorkers());
        check(helper, level.addFreshEntity(zombie), "the zombie was not added");
        helper.runAfterDelay(20, () -> {
            check(helper, !zombie.isRemoved(), "the zombie is gone too early");
            zombie.setNoAi(true); // its own AI would ask for the answer before the chunk is gone
            zombie.setOnGround(true);
            long started = PathWeaverRuntime.get().started();
            Mobs.asAi(zombie, () ->
                zombie.getNavigation().moveTo(place.getX() + 4.5, place.getY(), place.getZ() + 0.5, 1.0));
            check(helper, PathWeaverRuntime.get().started() == started + 1, "the search did not go to a worker");
            level.setChunkForced(chunkX, chunkZ, false);
        });
        helper.succeedWhen(() -> {
            check(helper, zombie.isRemoved(), "the chunk is still loaded");
            check(helper, Mobs.route(zombie) == null, "a mob that is gone got a route");
            HELD.countDown();
        });
    }
}
