package io.github.codingjona.jonacraft.survival.client;

import io.github.codingjona.jonacraft.survival.logic.TemperatureModel;
import io.github.codingjona.jonacraft.survival.logic.Tiredness;
import io.github.codingjona.jonacraft.survival.net.SurvivalPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * STAND-IN HUD. The owner plans the mod's own complete interface as one of the last steps; until then this is the
 * simplest readable display: one short text line in the top-left corner of the screen. That corner is the one place
 * vanilla's survival HUD never uses (the air bubbles, armour, mount health and the item name all sit above the
 * hotbar, and the status effects are top-right), so no number of rows can overlap it; it is hidden while the F3
 * debug screen occupies the corner. All drawing is in this one class, so the later interface module can replace it by swapping
 * {@link #render}. No textures, no screens.
 */
public final class SurvivalHud {
    private SurvivalHud() {}

    /** Distance from the top-left corner of the screen. */
    private static final int MARGIN = 4;

    static boolean showThirst = true;
    static boolean showTemperature = true;
    static boolean showStatus = true;

    public static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientSurvivalState.active || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || mc.player == null || mc.gameMode == null
                || !mc.gameMode.canHurtPlayer()) {
            return;
        }
        MutableComponent line = Component.empty();
        boolean any = false;
        if (showThirst && ClientSurvivalState.has(SurvivalPayloads.THIRST_ON)) {
            int t = ClientSurvivalState.thirst;
            int color = t <= 2 ? 0xFF5555 : t <= 6 ? 0xFFAA33 : 0x66BBFF;
            line.append(Component.translatable("hud.jonacraft_survival.thirst", t).withColor(color));
            any = true;
        }
        if (showTemperature && ClientSurvivalState.has(SurvivalPayloads.TEMPERATURE_ON)) {
            TemperatureModel.Zone z = TemperatureModel.Zone.byLevel(ClientSurvivalState.zone);
            int color = switch (z) {
                case COMFORTABLE -> 0xBBBBBB;
                case COLD -> 0x99CCFF;
                case VERY_COLD -> 0x5599FF;
                case FREEZING -> 0x3366FF;
                case HOT -> 0xFFCC66;
                case VERY_HOT -> 0xFF8833;
                case OVERHEATING -> 0xFF4422;
            };
            if (any) {
                line.append("  ");
            }
            line.append(Component.translatable("hud.jonacraft_survival.zone." + z.id()).withColor(color));
            any = true;
        }
        if (showStatus) {
            if (ClientSurvivalState.has(SurvivalPayloads.REST_ON) && ClientSurvivalState.tiredness >= Tiredness.TIRED) {
                boolean exhausted = ClientSurvivalState.tiredness >= Tiredness.EXHAUSTED;
                line.append(any ? "  " : "").append(Component.translatable(exhausted
                        ? "hud.jonacraft_survival.exhausted" : "hud.jonacraft_survival.tired").withColor(0xCCAAFF));
                any = true;
            }
            if (ClientSurvivalState.has(SurvivalPayloads.WELL_FED)) {
                line.append(any ? "  " : "").append(Component.translatable("hud.jonacraft_survival.well_fed")
                        .withColor(0x99DD66));
                any = true;
            }
        }
        if (!any) {
            return;
        }
        g.drawString(mc.font, line, MARGIN, MARGIN, 0xFFFFFFFF, true);
    }
}
