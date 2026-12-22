package io.github.codingjona.jonacraft.core;

import java.util.ArrayList;
import java.util.List;

/** Translation keys of the pages of the in-game guide book (pure, so the pages can be checked without Minecraft). */
public final class GuidePages {
    public static final int COUNT = 7;
    /** One written-book page shows about 14 lines of 19 characters; longer text is cut off. */
    public static final int MAX_PAGE_CHARS = 256;
    public static final String TITLE_KEY = "jonacraft_core.guide.title";
    public static final String AUTHOR_KEY = "jonacraft_core.guide.author";

    private GuidePages() {}

    public static String pageKey(int index) {
        return "jonacraft_core.guide.page." + (index + 1);
    }

    public static List<String> pageKeys() {
        List<String> keys = new ArrayList<>(COUNT);
        for (int i = 0; i < COUNT; i++) keys.add(pageKey(i));
        return keys;
    }
}
