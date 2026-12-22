package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pathweaver.PathWeaverRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @WrapMethod(method = "tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V")
    private void pathweaver$rememberWhoTicks(Entity entity, Operation<Void> vanilla) {
        PathWeaverRuntime.get().tick(entity, () -> vanilla.call(entity));
    }

    /** Same place and same test as vanilla's own "does this change anyone's route". */
    @Inject(method = "sendBlockUpdated(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;I)V",
        at = @At("HEAD"))
    private void pathweaver$rememberChange(BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo ci) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (before.getCollisionShape(level, pos) == after.getCollisionShape(level, pos)) return;
        PathWeaverRuntime.get().blockChanges().add(level, pos);
    }
}
