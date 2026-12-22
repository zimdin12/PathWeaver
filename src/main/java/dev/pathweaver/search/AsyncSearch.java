package dev.pathweaver.search;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** One search on its way through a worker: who asked, for what, and how far it got. */
public final class AsyncSearch implements Runnable {
    /** The vanilla call it stands in for. Each uses the found route differently. */
    public enum Kind { MOVE_TO_POSITION, MOVE_TO_ENTITY, RECOMPUTE, BRAIN }

    /** The search itself. Made ready on the server thread, run on a worker, released on the server thread. */
    public interface Job {
        Path search();

        void release();

        Class<?> evaluator();
    }

    private enum State { QUEUED, RUNNING, DONE, CANCELLED }

    private final MobSearches owner;
    final Kind kind;
    final Question question;
    final float visitMultiplier;
    public final long tick;
    public final long changesBefore;
    public final Vec3 from;

    /** Changed by the server thread only, and never read by the worker. */
    double speed;
    Path route;

    private Job job;
    private final Consumer<AsyncSearch> whenDone;
    private final AtomicReference<State> state = new AtomicReference<>(State.QUEUED);
    private Path result;
    private Throwable failure;

    public AsyncSearch(MobSearches owner, Kind kind, Question question, double speed, float visitMultiplier, Path route,
                       long tick, long changesBefore, Vec3 from, Job job, Consumer<AsyncSearch> whenDone) {
        this.owner = owner;
        this.kind = kind;
        this.question = question;
        this.speed = speed;
        this.visitMultiplier = visitMultiplier;
        this.route = route;
        this.tick = tick;
        this.changesBefore = changesBefore;
        this.from = from;
        this.job = job;
        this.whenDone = whenDone;
    }

    @Override
    public void run() {
        if (!state.compareAndSet(State.QUEUED, State.RUNNING)) return;
        try {
            result = job.search();
        } catch (Throwable thrown) {
            failure = thrown;
        }
        state.set(State.DONE);
        whenDone.accept(this);
    }

    boolean isDone() {
        return state.get() == State.DONE;
    }

    /** Nobody wants the answer. Skips the search if no worker has started it. */
    void cancel() {
        if (state.compareAndSet(State.QUEUED, State.CANCELLED)) release();
    }

    /** Server thread, once: here for a cancelled search, by the runtime for a finished one. */
    public void release() {
        job.release();
        job = null; // it holds chunks, and a brain may keep this object until it next wants to walk
    }

    public void deliver() {
        owner.deliver(this);
    }

    public Class<?> evaluator() {
        return job.evaluator();
    }

    public Path result() {
        return result;
    }

    public Throwable failure() {
        return failure;
    }
}
