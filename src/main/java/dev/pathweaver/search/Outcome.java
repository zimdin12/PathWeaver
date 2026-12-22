package dev.pathweaver.search;

/** How a search that reached a worker ended. Every accepted search ends in exactly one of these. */
public enum Outcome {
    USED(Group.USED, "route used"),
    NO_ROUTE(Group.USED, "no route exists"),
    HANDED_TO_BRAIN(Group.USED, "route handed to a villager-style brain"),
    ASKED_EARLY(Group.REDONE, "the mob needed the answer sooner"),
    TOO_LATE(Group.REDONE, "the mob had moved on, or the answer was old"),
    NEEDS_SERVER_THREAD(Group.REDONE, "a mod's block rule only works on the server thread"),
    FAILED(Group.REDONE, "the search threw an error"),
    REPLACED(Group.DROPPED, "the mob asked for something else"),
    STOPPED(Group.DROPPED, "the mob stopped"),
    MOB_GONE(Group.DROPPED, "the mob died or unloaded");

    /** REDONE searches ran again on the server thread, so the mob still got its route. */
    public enum Group { USED, REDONE, DROPPED }

    public final Group group;
    public final String description;

    Outcome(Group group, String description) {
        this.group = group;
        this.description = description;
    }
}
