package io.github.codingjona.jonacraft.combat.logic;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Default key codes (GLFW key tokens) and translation keys of the combat bindings, plus the keys the defaults must
 * never take: the vanilla 1.21.1 defaults and the defaults of Simple Voice Chat (which this project ships next to).
 * Pure so the self-test can check the table; the client registers the bindings from these constants.
 *
 * <p>{@code options.txt} stores the key of every binding once the game has run, so a changed default is invisible
 * to existing players. The kick and grab bindings therefore got new translation keys ({@link #KICK_ID},
 * {@link #GRAB_ID}); the old ids are simply never read again. Nothing here writes to {@code options.txt}.
 */
public final class KeyDefaults {
    private KeyDefaults() {}

    // GLFW key tokens (plain ints, so no LWJGL import is needed in the pure layer)
    public static final int KEY_TAB = 258;
    public static final int KEY_CAPS_LOCK = 280;
    public static final int KEY_LEFT_ALT = 342;
    public static final int KEY_LEFT_SHIFT = 340;
    public static final int KEY_LEFT_CONTROL = 341;
    public static final int KEY_SPACE = 32;
    public static final int KEY_SLASH = 47;

    public static final int DODGE = KEY_LEFT_ALT;
    /** U and I: free in vanilla and Simple Voice Chat, and the key position and its printed label are the same on QWERTY, QWERTZ and AZERTY. */
    public static final int KICK = 'U';
    public static final int HEAVY = 'R';
    public static final int GRAB = 'I';

    public static final String DODGE_ID = "key.jonacraft_combat.dodge";
    /**
     * Renamed from {@code key.jonacraft_combat.kick} (default V, taken by Simple Voice Chat's menu), then from
     * {@code kick2} (default Z, which reads as Y on a German keyboard).
     */
    public static final String KICK_ID = "key.jonacraft_combat.kick3";
    public static final String HEAVY_ID = "key.jonacraft_combat.heavy";
    /**
     * Renamed from {@code key.jonacraft_combat.grab} (default G, taken by Simple Voice Chat's group key), then from
     * {@code grab2} (default Y, which reads as Z on a German keyboard).
     */
    public static final String GRAB_ID = "key.jonacraft_combat.grab3";

    /** Simple Voice Chat defaults (from memory): G groups, M mute, N disable, H hide icons, V menu, B (blocked by project rule), Caps Lock push-to-talk. */
    public static Map<Integer, String> voiceChat() {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put((int) 'G', "voice chat: groups");
        m.put((int) 'M', "voice chat: mute");
        m.put((int) 'N', "voice chat: disable");
        m.put((int) 'H', "voice chat: hide icons");
        m.put((int) 'V', "voice chat: menu");
        m.put((int) 'B', "voice chat: blocked by project rule");
        m.put(KEY_CAPS_LOCK, "voice chat: push to talk");
        return m;
    }

    /** Vanilla 1.21.1 default bindings that use a keyboard key (mouse buttons excluded). */
    public static Map<Integer, String> vanilla() {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put((int) 'W', "forward");
        m.put((int) 'A', "left");
        m.put((int) 'S', "back");
        m.put((int) 'D', "right");
        m.put(KEY_SPACE, "jump");
        m.put(KEY_LEFT_SHIFT, "sneak");
        m.put(KEY_LEFT_CONTROL, "sprint");
        m.put((int) 'E', "inventory");
        m.put((int) 'Q', "drop");
        m.put((int) 'F', "swap hands");
        m.put((int) 'T', "chat");
        m.put(KEY_SLASH, "command");
        m.put(KEY_TAB, "player list");
        m.put((int) 'L', "advancements");
        m.put((int) 'P', "social interactions");
        m.put((int) 'C', "save hotbar");
        m.put((int) 'X', "load hotbar");
        for (int d = 1; d <= 9; d++) {
            m.put((int) '0' + d, "hotbar " + d);
        }
        m.put(290, "hide gui (F1)");
        m.put(291, "screenshot (F2)");
        m.put(292, "debug (F3)");
        m.put(294, "perspective (F5)");
        m.put(300, "fullscreen (F11)");
        return m;
    }

    /**
     * GLFW names a key by its position on a US keyboard, the Controls screen shows the label of the player's own
     * layout. Z and Y swap places on a German (QWERTZ) keyboard, so a default there would be labelled with the other
     * letter than the one in the design; the other letter keys that differ (A, Q, W, Z, M on AZERTY) are all taken by
     * vanilla anyway. Punctuation differs on every layout and is never used as a default.
     */
    public static Map<Integer, String> layoutDependent() {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put((int) 'Z', "keyboard layout: reads as Y on QWERTZ");
        m.put((int) 'Y', "keyboard layout: reads as Z on QWERTZ");
        return m;
    }

    /** Every blocked key with the reason: vanilla, voice chat, or a letter whose label depends on the keyboard layout. */
    public static Map<Integer, String> blocked() {
        Map<Integer, String> m = new LinkedHashMap<>(vanilla());
        m.putAll(voiceChat());
        m.putAll(layoutDependent());
        return m;
    }
}
