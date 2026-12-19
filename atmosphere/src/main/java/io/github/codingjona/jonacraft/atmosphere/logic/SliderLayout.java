package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Vertical layout of the sound settings screen: a full-width master row, the other sliders in two columns, a
 * small gap and the button row. Rows are 24 px and shrink (down to 21 px) on very low screens so the buttons stay
 * on screen; at a scaled height of 240 everything fits with full rows. Pure Java, checked by the self-test.
 *
 * @param top    y of the master row
 * @param row    row pitch in pixels
 * @param bottom y of the button row
 */
public record SliderLayout(int top, int row, int bottom) {
    public static final int ROW_HEIGHT = 24;
    public static final int WIDGET_HEIGHT = 20;
    /** Space above the first row for the title (drawn at y 15). */
    public static final int TITLE_SPACE = 28;
    public static final int BOTTOM_MARGIN = 8;
    public static final int BUTTON_GAP = 6;

    /** Rows of sliders for {@code sliders} sliders including the master slider. */
    public static int rows(int sliders) {
        int others = Math.max(0, sliders - 1);
        return 1 + (others + 1) / 2;
    }

    public static SliderLayout of(int screenHeight, int sliders) {
        int rows = rows(sliders);
        int available = screenHeight - TITLE_SPACE - BOTTOM_MARGIN;
        int row = Math.max(WIDGET_HEIGHT + 1, Math.min(ROW_HEIGHT, (available - BUTTON_GAP - WIDGET_HEIGHT) / rows));
        int total = rows * row + BUTTON_GAP + WIDGET_HEIGHT;
        int top = Math.max(TITLE_SPACE, Math.min(screenHeight / 6, screenHeight - BOTTOM_MARGIN - total));
        return new SliderLayout(top, row, top + rows * row + BUTTON_GAP);
    }

    /** y of the slider row {@code index} (0 = master row). */
    public int rowY(int index) {
        return top + row * index;
    }
}
