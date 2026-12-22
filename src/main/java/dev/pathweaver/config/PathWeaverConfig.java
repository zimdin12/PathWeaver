package dev.pathweaver.config;

/** The settings in config/pathweaver.json. The one in use is replaced as a whole, never edited in place. */
public final class PathWeaverConfig {
    static final int VERSION = 4;

    public int configVersion = VERSION;
    public boolean enabled = true;
    public boolean villagerBrains = true;
    public int repathToleranceBlocks = 0;
    public int poolThreads = 0;
    public int maxInFlight = 256;
    public int workerFailureLimit = 3;

    private static volatile PathWeaverConfig inUse = new PathWeaverConfig();

    public static PathWeaverConfig get() {
        return inUse;
    }

    public static void use(PathWeaverConfig config) {
        inUse = config.copy();
    }

    public PathWeaverConfig copy() {
        PathWeaverConfig copy = new PathWeaverConfig();
        copy.enabled = enabled;
        copy.villagerBrains = villagerBrains;
        copy.repathToleranceBlocks = Math.clamp(repathToleranceBlocks, 0, 64);
        copy.poolThreads = Math.clamp(poolThreads, 0, 64);
        copy.maxInFlight = Math.clamp(maxInFlight, 1, 4096);
        copy.workerFailureLimit = Math.clamp(workerFailureLimit, 0, 1000);
        return copy;
    }

    public int workerThreads() {
        return poolThreads > 0 ? poolThreads : Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 2, 64);
    }
}
