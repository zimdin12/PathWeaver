package dev.pathweaver.gametest;

import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.search.SearchableNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;

final class Mobs {
    private Mobs() { }

    @SuppressWarnings("unchecked")
    static <T extends Mob> EntityType<T> type(String name) {
        return (EntityType<T>) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(name));
    }

    /** A mob whose AI does nothing, standing on the floor. */
    static <T extends Mob> T still(GameTestHelper helper, String name, int x, int y, int z) {
        T mob = helper.spawnWithNoFreeWill(Mobs.<T>type(name), x, y, z);
        mob.setOnGround(true);
        return mob;
    }

    static void floor(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 7, 1, 7, Blocks.STONE);
    }

    static void fill(GameTestHelper helper, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (BlockPos pos : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) helper.setBlock(pos, block);
    }

    /** Runs code as part of the mob's tick, where its AI would run. */
    static void asAi(Mob mob, Runnable code) {
        PathWeaverRuntime.get().tick(mob, code);
    }

    /** The route as it is, without telling the navigation that anyone asked. */
    static Path route(Mob mob) {
        return ((SearchableNavigation) mob.getNavigation()).pathweaver$route();
    }

    static String describe(Path path) {
        if (path == null) return "no route";
        StringBuilder text = new StringBuilder(path.canReach() ? "reaches" : "falls short");
        for (int i = 0; i < path.getNodeCount(); i++) text.append(' ').append(path.getNodePos(i).toShortString());
        return text.toString();
    }

    static void check(GameTestHelper helper, boolean holds, String message) {
        if (!holds) throw helper.assertionException(message);
    }
}
