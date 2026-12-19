package io.github.codingjona.jonacraft.visuals.logic;

/**
 * All arithmetic of JonaCraft Visuals. Pure Java: no Minecraft classes, covered by the self-test.
 * The mixins only read the results and apply them to the PoseStack / shader colour.
 */
public final class VisualsMath {
    /** Share of the configured reduction (scale and offset) that still applies while blocking. */
    public static final float BLOCKING_SHARE = 0.5f;
    /** Extra factor on fire overlay height and opacity while the player has Fire Resistance. */
    public static final float FIRE_RESISTANCE_FACTOR = 0.5f;

    /** Vertical field of view of the first-person hand/overlay pass (GameRenderer.getFov with useFovSetting=false). */
    public static final double HAND_FOV_DEGREES = 70.0;
    /** Depth of the vanilla fire quads in view space (z = -0.5). */
    public static final double FIRE_QUAD_DEPTH = 0.5;
    /** Top edge of the vanilla fire quads in view space: quad y is -0.5..0.5, translated by -0.3. */
    public static final double FIRE_VANILLA_TOP = 0.5 - 0.3;
    /** Half of the visible height at the depth of the fire quads. */
    public static final double FIRE_HALF_VIEW = FIRE_QUAD_DEPTH * Math.tan(Math.toRadians(HAND_FOV_DEGREES / 2.0));

    private VisualsMath() {}

    /** Scale and vertical shift applied to a first-person item just before it is drawn. */
    public record HeldTransform(float scale, float offsetY) {
        public static final HeldTransform IDENTITY = new HeldTransform(1.0f, 0.0f);

        public boolean isIdentity() {
            return scale == 1.0f && offsetY == 0.0f;
        }
    }

    /** What to do with the on-fire overlay this frame. */
    public record FireTransform(boolean render, float offsetY, float opacity) {
        public static final FireTransform VANILLA = new FireTransform(true, 0.0f, 1.0f);
        public static final FireTransform HIDDEN = new FireTransform(false, 0.0f, 0.0f);

        public boolean isVanilla() {
            return render && offsetY == 0.0f && opacity == 1.0f;
        }
    }

    /**
     * Transform for a first-person item.
     *
     * @param listed   the item id is in {@code held_items.ids}
     * @param blocking this hand is actively using the item with the BLOCK use animation
     */
    public static HeldTransform held(VisualsConfig config, boolean listed, boolean blocking) {
        if (config == null || !listed || !config.heldItemsActive()) return HeldTransform.IDENTITY;
        float share = blocking ? BLOCKING_SHARE : 1.0f;
        float scale = 1.0f - (1.0f - config.heldItemsScale()) * share;
        float offsetY = config.heldItemsOffsetY() * share;
        return new HeldTransform(scale, offsetY);
    }

    /** Share of the screen height (from the bottom) that the vanilla fire quads reach: about 0.79. */
    public static double vanillaFireCoverage() {
        return (FIRE_VANILLA_TOP + FIRE_HALF_VIEW) / (2.0 * FIRE_HALF_VIEW);
    }

    /**
     * Downward shift (view-space units, never positive) that puts the top edge of the fire quads at
     * {@code height} of the screen height. Heights at or above the vanilla coverage give 0.
     */
    public static float fireOffsetY(float height) {
        if (!Float.isFinite(height)) return 0.0f;
        double h = Math.max(0.0, Math.min(1.0, height));
        double targetTop = 2.0 * FIRE_HALF_VIEW * h - FIRE_HALF_VIEW;
        return (float) Math.min(0.0, targetTop - FIRE_VANILLA_TOP);
    }

    /** Overlay decision for this frame. */
    public static FireTransform fire(VisualsConfig config, boolean fireResistant) {
        if (config == null || !config.fireOverlayActive()) return FireTransform.VANILLA;
        if (fireResistant && config.fireOverlayHideWithFireResistance()) return FireTransform.HIDDEN;
        float factor = fireResistant ? FIRE_RESISTANCE_FACTOR : 1.0f;
        float height = config.fireOverlayHeight() * factor;
        float opacity = config.fireOverlayOpacity() * factor;
        if (height <= 0.0f || opacity <= 0.0f) return FireTransform.HIDDEN;
        return new FireTransform(true, fireOffsetY(height), Math.min(1.0f, opacity));
    }
}
