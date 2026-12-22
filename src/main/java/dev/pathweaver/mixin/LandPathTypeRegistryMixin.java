package dev.pathweaver.mixin;

import dev.pathweaver.search.LandRules;
import java.util.Map;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Fabric API before 26.4 (and before 0.169.4 on 26.3) keeps the block rules here. */
@Mixin(value = LandPathTypeRegistry.class, remap = false)
abstract class LandPathTypeRegistryMixin {
    @Redirect(method = "getPathTypeProvider(Lnet/minecraft/world/level/block/Block;)Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$PathTypeProvider;",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), require = 0)
    private static Object pathweaver$copyForWorkers(Map<?, ?> live, Object block) {
        return LandRules.lookUp(live, block);
    }
}
