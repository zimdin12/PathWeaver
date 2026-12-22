package dev.pathweaver.search;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** A fixed set of worker threads and a limit on how many searches may be waiting or running. */
public final class WorkerPool {
    private static final long STOP_WAIT_MILLIS = 2000L;

    private final int threads;
    private final int limit;
    private final AtomicInteger busy = new AtomicInteger();
    private final ThreadPoolExecutor executor;

    public WorkerPool(int threads, int limit) {
        this.threads = threads;
        this.limit = limit;
        executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            task -> new SearchWorker(task, "PathWeaver-Worker"));
        executor.allowCoreThreadTimeOut(true);
    }

    /** Server thread, before the search is set up: only that thread submits, so the answer still holds after. */
    public boolean hasRoom() {
        return busy.get() < limit;
    }

    public void submit(Runnable search) {
        busy.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    search.run();
                } finally {
                    busy.decrementAndGet();
                }
            });
        } catch (Throwable refused) {
            busy.decrementAndGet();
            throw refused;
        }
    }

    public int threads() {
        return threads;
    }

    public int limit() {
        return limit;
    }

    public int busy() {
        return busy.get();
    }

    public void stop() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(STOP_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
