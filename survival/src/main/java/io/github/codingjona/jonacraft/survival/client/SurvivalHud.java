package io.github.codingjona.jonacraft.survival.client;

import io.github.codingjona.jonacraft.survival.logic.TemperatureModel;
import io.github.codingjona.jonacraft.survival.logic.Tiredness;
import io.github.codingjona.jonacraft.survival.net.SurvivalPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.FluidTags;

/**
 * STAND-IN HUD. The owner plans the mod's own complete interface as one of the last steps; until then this is the
 * simplest readable display: one short text line right-aligned above the hunger bar (moved up while the air bubbles
 * show). All drawing is in this one class, so the later interface module can replace it by swapping
 * {@link #render}. No textures, no screens.
 */
public final class SurvivalHud {
    private SurvivalHud() {}

    static boolean showThirst = true;
    static boolean showTemperature = true;
    static boolean showStatus = true;

    public static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientSurvivalState.active || mc.options.hideGui || mc.player == null || mc.gameMode == null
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
        int right = g.guiWidth() / 2 + 91;
        int y = g.guiHeight() - 49;
        if (mc.player.isEyeInFluid(FluidTags.WATER) || mc.player.getAirSupply() < mc.player.getMaxAirSupply()) {
            y -= 10;
        }
        int width = mc.font.width(line);
        g.drawString(mc.font, line, right - width, y, 0xFFFFFFFF, true);
    }
}
