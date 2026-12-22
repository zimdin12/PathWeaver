package dev.pathweaver.mixin;

import dev.pathweaver.search.LandRules;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Newer Fabric API keeps the block rules here. {@link OptionalMixins} adds this only when the class exists. */
@Mixin(targets = "net.fabricmc.fabric.impl.content.registry.LandPathTypeRegistryImpl", remap = false)
abstract class LandPathTypeRegistryImplMixin {
    @Redirect(method = "getPathTypeProvider(Lnet/minecraft/world/level/block/Block;)Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$PathTypeProvider;",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), require = 0)
    private static Object pathweaver$copyForWorkers(Map<?, ?> live, Object block) {
        return LandRules.lookUp(live, block);
    }
}
