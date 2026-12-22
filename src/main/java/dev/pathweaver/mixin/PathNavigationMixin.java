package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.config.PathWeaverConfig;
import dev.pathweaver.search.AsyncSearch;
import dev.pathweaver.search.AsyncSearch.Kind;
import dev.pathweaver.search.MobSearches;
import dev.pathweaver.search.PreparedSearch;
import dev.pathweaver.search.Question;
import dev.pathweaver.search.RouteReuse;
import dev.pathweaver.search.SearchableNavigation;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Connects vanilla's navigation to {@link MobSearches}, which decides everything.
 *
 * <p>Only the moveTo calls, recomputePath and villager-style brains go to a worker. A direct
 * {@code createPath} call wants the path itself, so it stays vanilla.
 */
@Mixin(PathNavigation.class)
abstract class PathNavigationMixin implements SearchableNavigation {
    @Shadow @Final protected Mob mob;
    @Shadow @Final protected Level level;
    @Shadow protected Path path;
    @Shadow protected boolean hasDelayedRecomputation;
    @Shadow private BlockPos targetPos;
    @Shadow private int reachRange;
    @Shadow private float maxVisitedNodesMultiplier;
    @Shadow @Final private PathFinder pathFinder;

    @Shadow protected abstract boolean canUpdatePath();
    @Shadow public abstract boolean moveTo(Path route, double speed);
    // resetStuckTimeout until 26.3, resetTimeout from 26.4.
    @Shadow(aliases = "resetTimeout") private void resetStuckTimeout() { throw new AssertionError(); }

    @Unique private MobSearches pathweaver$searches;

    // ---- What starts a search ----

    @WrapOperation(method = {"moveTo(DDDD)Z", "moveTo(DDDID)Z"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;createPath(DDDI)Lnet/minecraft/world/level/pathfinder/Path;"))
    private Path pathweaver$moveToPosition(PathNavigation self, double x, double y, double z, int reach,
                                           Operation<Path> vanilla,
                                           @Local(argsOnly = true, ordinal = 3) double speed) {
        return pathweaver$searches().during(Kind.MOVE_TO_POSITION, speed, path, () -> vanilla.call(self, x, y, z, reach));
    }

    // The second form exists from 26.3, where the first one calls it.
    @WrapOperation(method = {"moveTo(Lnet/minecraft/world/entity/Entity;D)Z", "moveTo(Lnet/minecraft/world/entity/Entity;ID)Z"},
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;createPath(Lnet/minecraft/world/entity/Entity;I)Lnet/minecraft/world/level/pathfinder/Path;"))
    private Path pathweaver$moveToEntity(PathNavigation self, Entity target, int reach, Operation<Path> vanilla,
                                         @Local(argsOnly = true) double speed) {
        return pathweaver$searches().during(Kind.MOVE_TO_ENTITY, speed, path, () -> vanilla.call(self, target, reach));
    }

    @ModifyReturnValue(method = {"moveTo(DDDD)Z", "moveTo(DDDID)Z", "moveTo(Lnet/minecraft/world/entity/Entity;D)Z",
        "moveTo(Lnet/minecraft/world/entity/Entity;ID)Z"}, at = @At("RETURN"))
    private boolean pathweaver$acceptedForLater(boolean moving) {
        return pathweaver$searches != null && pathweaver$searches.wasAnsweredLater() || moving;
    }

    /** Vanilla forgets the route before it searches for a new one. The mob keeps walking the old one meanwhile. */
    @Unique private Path pathweaver$routeBeforeRecompute;

    @Inject(method = "recomputePath()V", at = @At("HEAD"), cancellable = true)
    private void pathweaver$oneSearchAtATime(CallbackInfo ci) {
        if (pathweaver$searches != null && !pathweaver$searches.mayRecompute()) {
            hasDelayedRecomputation = true;
            ci.cancel();
        }
        pathweaver$routeBeforeRecompute = path;
    }

    @WrapOperation(method = "recomputePath()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;createPath(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/pathfinder/Path;"))
    private Path pathweaver$recompute(PathNavigation self, BlockPos target, int reach, Operation<Path> vanilla) {
        MobSearches searches = pathweaver$searches();
        Path route = searches.during(Kind.RECOMPUTE, 0.0, pathweaver$routeBeforeRecompute,
            () -> vanilla.call(self, target, reach));
        searches.wasAnsweredLater();
        return route;
    }

    @Inject(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"),
        cancellable = true)
    private void pathweaver$search(Set<BlockPos> targets, int radiusOffset, boolean above, int reach, float maxPathLength,
                                   CallbackInfoReturnable<Path> cir) {
        if (pathweaver$searches == null || !pathweaver$searches.isOpen()) return;
        if (pathweaver$searches.takeOver(new Question(targets, radiusOffset, above, reach, maxPathLength))) {
            cir.setReturnValue(pathweaver$searches.routeMeanwhile());
        }
    }

    // ---- What ends the wait for one ----

    @ModifyReturnValue(method = "isDone()Z", at = @At("RETURN"))
    private boolean pathweaver$answerIfDoneIsAsked(boolean done) {
        return pathweaver$answerNowIfOwed(false) ? path == null || path.isDone() : done;
    }

    @ModifyReturnValue(method = "getPath()Lnet/minecraft/world/level/pathfinder/Path;", at = @At("RETURN"))
    private Path pathweaver$answerIfRouteIsAsked(Path route) {
        return pathweaver$answerNowIfOwed(true) ? path : route;
    }

    @ModifyReturnValue(method = "getTargetPos()Lnet/minecraft/core/BlockPos;", at = @At("RETURN"))
    private BlockPos pathweaver$answerIfTargetIsAsked(BlockPos target) {
        return pathweaver$answerNowIfOwed(true) ? targetPos : target;
    }

    @Unique
    private boolean pathweaver$answerNowIfOwed(boolean wantsRoute) {
        if (pathweaver$searches == null || !pathweaver$searches.owesAnswer(wantsRoute)
                || !PathWeaverRuntime.get().isTicking(mob)) {
            return false;
        }
        pathweaver$searches.answerNow();
        return true;
    }

    @Inject(method = "setSpeedModifier(D)V", at = @At("HEAD"))
    private void pathweaver$speedChanged(double speed, CallbackInfo ci) {
        if (pathweaver$searches != null) pathweaver$searches.speedChanged(speed);
    }

    @Inject(method = "stop()V", at = @At("HEAD"))
    private void pathweaver$stopped(CallbackInfo ci) {
        if (pathweaver$searches != null) pathweaver$searches.stopped();
    }

    @Inject(method = "moveTo(Lnet/minecraft/world/level/pathfinder/Path;D)Z", at = @At("HEAD"))
    private void pathweaver$routeInstalled(Path route, double speed, CallbackInfoReturnable<Boolean> cir) {
        if (pathweaver$searches != null) pathweaver$searches.routeInstalled();
    }

    // ---- What MobSearches needs from this navigation ----

    @Unique private boolean pathweaver$steering;

    @Override
    public MobSearches pathweaver$searches() {
        if (pathweaver$searches == null) pathweaver$searches = new MobSearches(this);
        return pathweaver$searches;
    }

    @Override
    public Path pathweaver$route() {
        return path;
    }

    @Override
    public void pathweaver$setRoute(Path route) {
        path = route;
    }

    @Override
    public void pathweaver$follow(Path route, double speed) {
        moveTo(route, speed);
    }

    @Override
    public void pathweaver$adopt(Path route, int reach) {
        if (route == null || route.getTarget() == null) return;
        targetPos = route.getTarget();
        reachRange = reach;
        resetStuckTimeout();
    }

    @Override
    public Path pathweaver$searchNow(Question question, float visitMultiplier) {
        return pathFinder.findPath(PreparedSearch.regionAround(mob, question), mob, question.targets(),
            question.maxPathLength(), question.reachRange(), visitMultiplier);
    }

    @Override
    public boolean pathweaver$needsNoSearch(Question question) {
        if (question.targets().isEmpty() || mob.getY() < level.getMinY() || !canUpdatePath()) return true;
        PathWeaverConfig config = PathWeaverConfig.get();
        if (config.enabled && config.repathToleranceBlocks > 0 && PathWeaverRuntime.get().isRunning()) {
            BlockPos served = RouteReuse.stillFits(question, path, reachRange, config.repathToleranceBlocks);
            if (served != null) targetPos = served; // vanilla then sees a route to the wanted target, and keeps it
        }
        return path != null && !path.isDone() && question.targets().contains(targetPos);
    }

    @Override
    public AsyncSearch pathweaver$begin(Kind kind, Question question, double speed, Path route) {
        PathWeaverRuntime runtime = PathWeaverRuntime.get();
        if (!runtime.accepts(mob, (PathNavigation) (Object) this, pathweaver$evaluator(), pathFinder)) return null;
        try {
            PreparedSearch job = new PreparedSearch(mob, pathweaver$evaluator(),
                ((PathFinderAccessor) pathFinder).pathweaver$maxVisitedNodes(), maxVisitedNodesMultiplier, question);
            AsyncSearch search = new AsyncSearch(pathweaver$searches, kind, question, speed, maxVisitedNodesMultiplier,
                route, pathweaver$now(), runtime.blockChanges().now(), mob.position(), job, runtime::finished);
            runtime.submit(search);
            return search;
        } catch (Throwable failure) {
            runtime.setupFailed(mob.getType().toShortString(), failure);
            return null;
        }
    }

    @Override
    public boolean pathweaver$mobIsHere() {
        return mob.isAlive() && !mob.isRemoved() && mob.level() == level
            && level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(mob.getX()),
                SectionPos.blockToSectionCoord(mob.getZ()));
    }

    /** Vanilla only cuts across to the next step of a route from this close. Further off, the mob would walk back. */
    @Unique private static final double PATHWEAVER$MAX_DRIFT = 2.0;

    @Override
    public boolean pathweaver$movedFar(AsyncSearch search) {
        return mob.distanceToSqr(search.from) > PATHWEAVER$MAX_DRIFT * PATHWEAVER$MAX_DRIFT;
    }

    @Override
    public boolean pathweaver$terrainChanged(AsyncSearch search) {
        return search.result() != null && PathWeaverRuntime.get().blockChanges()
            .affect(level, search.result(), mob.position(), search.changesBefore);
    }

    @Override
    public void pathweaver$recomputeSoon() {
        hasDelayedRecomputation = true;
    }

    @Override
    public long pathweaver$now() {
        return ((ServerLevel) level).getServer().getTickCount();
    }

    @Override
    public void pathweaver$steering(boolean steering) {
        pathweaver$steering = steering;
    }

    @Override
    public boolean pathweaver$isSteering() {
        return pathweaver$steering;
    }

    @Override
    public NodeEvaluator pathweaver$evaluator() {
        return ((PathFinderAccessor) pathFinder).pathweaver$evaluator(); // the one vanilla searches with
    }

    @Override
    public PathFinder pathweaver$finder() {
        return pathFinder;
    }
}
