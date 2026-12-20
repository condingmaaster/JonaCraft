package io.github.codingjona.jonacraft.survival.client;

import io.github.codingjona.jonacraft.survival.net.SurvivalPayloads;
import java.util.List;

/** Last state received from the server. Inactive (nothing shown, nothing intercepted) until the first payload. */
public final class ClientSurvivalState {
    private ClientSurvivalState() {}

    public static volatile boolean active;
    public static volatile int flags;
    public static volatile int thirst = 20;
    public static volatile int bodyTenths;
    public static volatile int zone;
    public static volatile int tiredness;
    public static volatile List<String> meals = List.of();

    public static void accept(SurvivalPayloads.State s) {
        flags = s.flags();
        thirst = s.thirst();
        bodyTenths = s.bodyTenths();
        zone = s.zone();
        tiredness = s.tiredness();
        meals = List.copyOf(s.meals());
        active = true;
    }

    public static void reset() {
        active = false;
        flags = 0;
        thirst = 20;
        bodyTenths = 0;
        zone = 0;
        tiredness = 0;
        meals = List.of();
    }

    public static boolean has(int flag) {
        return active && (flags & flag) != 0;
    }

    public static boolean noSprint() {
        return has(SurvivalPayloads.NO_SPRINT);
    }
}
