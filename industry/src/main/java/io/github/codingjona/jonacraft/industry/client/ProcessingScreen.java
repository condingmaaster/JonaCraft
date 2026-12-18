package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.ProcessingMenu;
import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import io.github.codingjona.jonacraft.industry.Machine;
import io.github.codingjona.jonacraft.industry.logic.MillSlots;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Optional;

/**
 * Screen of every processing machine (hand mill, saw bench); texture and texts follow the machine's name.
 * The 256x256 texture holds the 176x166 panel at (0,0) and three overlays to its
 * right: the filled progress arrow, the filled rotation gauge and the hovered crank button.
 */
public final class ProcessingScreen extends AbstractContainerScreen<ProcessingMenu> {
    private final Machine machine;
    private final ResourceLocation texture;

    private static final int ARROW_X = 76, ARROW_Y = 26, ARROW_W = 24, ARROW_H = 16;
    private static final int ARROW_U = 176, ARROW_V = 0;
    private static final int GAUGE_X = 71, GAUGE_Y = 53, GAUGE_W = 60, GAUGE_H = 6;
    private static final int GAUGE_U = 176, GAUGE_V = 16;
    private static final int CRANK_X = 43, CRANK_Y = 47, CRANK_SIZE = 18;
    private static final int CRANK_U = 176, CRANK_V = 24;

    public ProcessingScreen(ProcessingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        machine = menu.machine();
        texture = JonaCraftIndustry.id("textures/gui/container/" + machine.name() + ".png");
        imageWidth = 176;
        imageHeight = 166;
        inventoryLabelY = imageHeight - 94;
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) return;
        if (isHovering(CRANK_X, CRANK_Y, CRANK_SIZE, CRANK_SIZE, mouseX, mouseY)) {
            tooltip(graphics, mouseX, mouseY, Component.translatable(machine.key("gui", "crank")),
                    Component.translatable(machine.key("gui", "crank_hint")));
        } else if (isHovering(GAUGE_X - 2, GAUGE_Y - 2, GAUGE_W + 4, GAUGE_H + 4, mouseX, mouseY)) {
            tooltip(graphics, mouseX, mouseY,
                    Component.translatable(machine.key("gui", "rotation"), menu.rotation(), menu.maxRotation()),
                    menu.power() > 0
                            ? Component.translatable(machine.key("gui", "power"), menu.power(), menu.speed())
                            : Component.translatable(machine.key("gui", "rotation_hint")));
        } else if (isHovering(ARROW_X, ARROW_Y, ARROW_W, ARROW_H, mouseX, mouseY)) {
            graphics.renderTooltip(font, Component.translatable(machine.key("gui", "progress"),
                    MillSlots.scaled(menu.progress(), menu.workRequired(), 100)), mouseX, mouseY);
        }
    }

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY, Component headline, Component hint) {
        graphics.renderTooltip(font, List.of(headline, hint.copy().withStyle(ChatFormatting.GRAY)),
                Optional.empty(), mouseX, mouseY);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(texture, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        int ground = MillSlots.scaled(menu.progress(), menu.workRequired(), ARROW_W);
        if (ground > 0) {
            graphics.blit(texture, leftPos + ARROW_X, topPos + ARROW_Y, ARROW_U, ARROW_V, ground, ARROW_H);
        }
        int turning = MillSlots.scaled(menu.rotation(), menu.maxRotation(), GAUGE_W);
        if (turning > 0) {
            graphics.blit(texture, leftPos + GAUGE_X, topPos + GAUGE_Y, GAUGE_U, GAUGE_V, turning, GAUGE_H);
        }
        if (isHovering(CRANK_X, CRANK_Y, CRANK_SIZE, CRANK_SIZE, mouseX, mouseY)) {
            graphics.blit(texture, leftPos + CRANK_X, topPos + CRANK_Y, CRANK_U, CRANK_V, CRANK_SIZE, CRANK_SIZE);
        }
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && menu.getCarried().isEmpty()
                && isHovering(CRANK_X, CRANK_Y, CRANK_SIZE, CRANK_SIZE, mouseX, mouseY)
                && minecraft != null && minecraft.gameMode != null) {
            // The server validates the open menu and performs the crank; nothing is predicted here.
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMenu.BUTTON_CRANK);
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
