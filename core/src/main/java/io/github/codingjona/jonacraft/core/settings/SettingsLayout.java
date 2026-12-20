package io.github.codingjona.jonacraft.core.settings;

/**
 * Vertical layout of the settings screen: title, a scrolling list, two lines of notice text and the button row. Pure
 * Java, checked by the self-test. From the bottom: the buttons end {@value #BOTTOM_MARGIN} px above the screen edge,
 * the notice sits above them, the list fills what is left below the title. On a very small screen the regions shrink
 * (the list first, then the title space) but never overlap and never get a negative size: always
 * {@code listTop <= listBottom <= noticeY <= buttonY}. At a scaled height of 240 the list shows six rows.
 *
 * @param listTop    y of the top of the list
 * @param listBottom y of the bottom of the list
 * @param noticeY    y of the first notice line (the second is {@value #LINE_HEIGHT} px lower)
 * @param buttonY    y of the button row
 */
public record SettingsLayout(int listTop, int listBottom, int noticeY, int buttonY) {
    public static final int TITLE_SPACE = 30;
    public static final int WIDGET_HEIGHT = 20;
    public static final int BOTTOM_MARGIN = 8;
    public static final int LINE_HEIGHT = 10;
    public static final int NOTICE_HEIGHT = 2 * LINE_HEIGHT;
    public static final int ROW_HEIGHT = 24;

    public static SettingsLayout of(int screenHeight) {
        int h = Math.max(0, screenHeight);
        int buttonY = Math.max(0, h - BOTTOM_MARGIN - WIDGET_HEIGHT);
        int noticeY = Math.max(0, buttonY - NOTICE_HEIGHT - 2);
        int listBottom = Math.max(0, noticeY - 2);
        int listTop = Math.min(TITLE_SPACE, listBottom);
        return new SettingsLayout(listTop, listBottom, noticeY, buttonY);
    }

    public int listHeight() { return listBottom - listTop; }
}
