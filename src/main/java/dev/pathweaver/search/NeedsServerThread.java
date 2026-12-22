package dev.pathweaver.search;

/** Thrown inside a search that met something only the server thread may ask. Expected, so no stack trace. */
public final class NeedsServerThread extends RuntimeException {
    public static final NeedsServerThread INSTANCE = new NeedsServerThread();

    private NeedsServerThread() {
        super("this search has to run on the server thread", null, false, false);
    }
}
