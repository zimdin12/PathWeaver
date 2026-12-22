package dev.pathweaver.mixin;

import java.util.Map;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.PathType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mob.class)
public interface MobAccessor {
    @Accessor("pathfindingMalus")
    Map<PathType, Float> pathweaver$pathCosts();

    @Invoker("shouldPassengersInheritMalus")
    boolean pathweaver$lendsPathCosts();
}
