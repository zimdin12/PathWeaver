package dev.pathweaver.search;

import java.util.Set;
import net.minecraft.core.BlockPos;

/** What vanilla's innermost {@code createPath} was asked for. Two equal questions have the same answer. */
public record Question(Set<BlockPos> targets, int radiusOffset, boolean above, int reachRange, float maxPathLength) {
    public Question {
        targets = Set.copyOf(targets);
    }
}
