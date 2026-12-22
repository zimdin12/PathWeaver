package dev.pathweaver.search;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends one kind of movement back to the server thread when its searches keep throwing. Counted per
 * evaluator class, so a broken modded one does not switch off the vanilla ones. Server thread only.
 */
public final class FailureBreaker {
    /** A real incompatibility fails in a burst. Failures further apart than a minute do not add up. */
    static final int WINDOW_TICKS = 1200;

    private static final class Failures {
        long windowStart;
        int inWindow;
        int total;
        boolean off;
    }

    private final Map<Class<?>, Failures> byEvaluator = new HashMap<>();

    public boolean isOff(Class<?> evaluator) {
        Failures failures = byEvaluator.get(evaluator);
        return failures != null && failures.off;
    }

    /** Returns what to tell the log: nothing, the first failure of this kind, or that it is now off. */
    public Report record(Class<?> evaluator, long tick, int limit) {
        Failures failures = byEvaluator.computeIfAbsent(evaluator, key -> new Failures());
        if (failures.off) return Report.NOTHING;
        if (failures.inWindow == 0 || tick - failures.windowStart > WINDOW_TICKS) {
            failures.windowStart = tick;
            failures.inWindow = 0;
        }
        failures.inWindow++;
        failures.total++;
        if (limit > 0 && failures.inWindow >= limit) {
            failures.off = true;
            return Report.SWITCHED_OFF;
        }
        return failures.total == 1 ? Report.FIRST : Report.NOTHING;
    }

    public enum Report { NOTHING, FIRST, SWITCHED_OFF }

    public Collection<String> off() {
        return byEvaluator.entrySet().stream().filter(e -> e.getValue().off)
            .map(e -> e.getKey().getSimpleName()).sorted().toList();
    }

    public void clear() {
        byEvaluator.clear();
    }

    /** Mods named by the stack trace, best guess first. Empty when no mod class is on it. */
    static List<String> suspects(Throwable failure, Collection<String> modIds) {
        return java.util.stream.Stream.iterate(failure, t -> t != null, Throwable::getCause).limit(10)
            .flatMap(t -> java.util.Arrays.stream(t.getStackTrace()))
            .flatMap(frame -> java.util.stream.Stream.concat(
                // Mixin names merged handlers handler$abc123$modid$method.
                java.util.Arrays.stream(frame.getMethodName().split("\\$")),
                java.util.Arrays.stream(frame.getClassName().split("[.]"))))
            .filter(part -> modIds.contains(part) && !part.equals("minecraft") && !part.equals("java")
                && !part.equals("pathweaver"))
            .distinct().toList();
    }

    public static List<String> suspects(Throwable failure) {
        return suspects(failure, net.fabricmc.loader.api.FabricLoader.getInstance().getAllMods().stream()
            .map(mod -> mod.getMetadata().getId()).collect(java.util.stream.Collectors.toSet()));
    }
}
