package dev.tiningdoll;

public enum DollPlaybackMode {
    SINGLE_LOOP("single_loop"),
    LIST_LOOP("list_loop"),
    SHUFFLE("shuffle");

    private final String id;

    DollPlaybackMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "gui.doll.visualizer.playback_" + id;
    }

    public DollPlaybackMode step(int direction) {
        if (direction == 0) return this;
        int next = Math.floorMod(ordinal() + (direction > 0 ? 1 : -1), values().length);
        return values()[next];
    }

    public static DollPlaybackMode byId(String id) {
        for (DollPlaybackMode mode : values()) {
            if (mode.id.equals(id)) return mode;
        }
        return SINGLE_LOOP;
    }

    public static DollPlaybackMode byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : SINGLE_LOOP;
    }
}
