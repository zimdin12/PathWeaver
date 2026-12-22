package dev.pathweaver.gametest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.PathType;

/** Block rules as another mod would register them: one fixed, one that looks at the world. */
public final class TestRules implements ModInitializer {
    @Override
    public void onInitialize() {
        LandPathTypeRegistry.register(Blocks.GOLD_BLOCK, PathType.BLOCKED, PathType.WALKABLE);
        LandPathTypeRegistry.registerDynamic(Blocks.LODESTONE,
            (state, world, pos, neighbour) -> world.getBlockState(pos).isAir() ? null : PathType.BLOCKED);
    }
}
