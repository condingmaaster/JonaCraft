package io.github.codingjona.jonacraft.core.settings;

/**
 * Vertical layout of the settings screen: title, a scrolling list, one notice line and the button row. Pure Java,
 * checked by the self-test; at a scaled height of 240 the buttons end 8 px above the bottom edge and the list is
 * still tall enough for several rows.
 *
 * @param listTop    y of the top of the list
 * @param listBottom y of the bottom of the list
 * @param noticeY    y of the restart notice text
 * @param buttonY    y of the button row
 */
public record SettingsLayout(int listTop, int listBottom, int noticeY, int buttonY) {
    public static final int TITLE_SPACE = 30;
    public static final int WIDGET_HEIGHT = 20;
    public static final int BOTTOM_MARGIN = 8;
    public static final int NOTICE_HEIGHT = 12;
    public static final int ROW_HEIGHT = 24;

    public static SettingsLayout of(int screenHeight) {
        int buttonY = screenHeight - BOTTOM_MARGIN - WIDGET_HEIGHT;
        int noticeY = buttonY - NOTICE_HEIGHT - 2;
        int listBottom = noticeY - 2;
        return new SettingsLayout(TITLE_SPACE, Math.max(TITLE_SPACE + ROW_HEIGHT, listBottom), noticeY, buttonY);
    }

    public int listHeight() { return listBottom - listTop; }
}
