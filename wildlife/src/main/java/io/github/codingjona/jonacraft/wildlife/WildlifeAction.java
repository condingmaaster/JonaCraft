package io.github.codingjona.jonacraft.wildlife;

public enum WildlifeAction {
    IDLE(0, false),
    FORAGE(600, true),
    DRINK(400, true),
    REST(6000, false),
    FLEE(1200, false);

    private final int timeoutTicks;
    private final boolean targeted;

    WildlifeAction(int timeoutTicks, boolean targeted) {
        this.timeoutTicks = timeoutTicks;
        this.targeted = targeted;
    }

    /** Game ticks after which the action is released; a failure for targeted actions. */
    public int timeoutTicks() { return timeoutTicks; }
    public boolean targeted() { return targeted; }
}
