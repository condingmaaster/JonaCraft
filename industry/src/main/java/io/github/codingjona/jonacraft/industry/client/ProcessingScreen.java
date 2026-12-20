package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.ProcessingMenu;
import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import io.github.codingjona.jonacraft.industry.Machine;
import io.github.codingjona.jonacraft.industry.ProcessingBlockEntity;
import io.github.codingjona.jonacraft.industry.logic.MachineStatus;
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
 * Screen of every processing machine (hand mill, saw bench, screw press); texture and texts follow the
 * machine's name. The 256x256 texture holds the 176x166 panel at (0,0) and three overlays to its
 * right: the filled progress arrow, the filled rotation gauge and the hovered crank button. The press has a
 * vessel slot in the crank button's place and no crank.
 *
 * <p>The title row also shows, right-aligned, why the machine is or is not working ({@link MachineStatus},
 * decided on the server and synced as a number), in green while it runs and in red when it waits.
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
    /** Menu slot index of the vessel slot (after input, output, by-product). */
    private static final int MENU_VESSEL = 3;
    private static final int STATUS_RUNNING = 0x3F7F2A;
    private static final int STATUS_WAITING = 0x9A2A1E;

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
        if (menu.hasVesselSlot() && isHovering(ProcessingMenu.VESSEL_X, ProcessingMenu.VESSEL_Y, 16, 16, mouseX, mouseY)
                && !menu.getSlot(MENU_VESSEL).hasItem()) {
            // The empty bottle slot says what it is for and that a bottle is used per bottle of oil.
            tooltip(graphics, mouseX, mouseY, Component.translatable(machine.key("gui", "bottle")),
                    Component.translatable(machine.key("gui", "bottle_hint")));
        } else if (hasCrank() && isHovering(CRANK_X, CRANK_Y, CRANK_SIZE, CRANK_SIZE, mouseX, mouseY)) {
            tooltip(graphics, mouseX, mouseY, Component.translatable(machine.key("gui", "crank")),
                    Component.translatable(machine.key("gui", "crank_hint")));
        } else if (isHovering(statusX(), titleLabelY - 1, statusWidth(), 10, mouseX, mouseY)
                && (menu.status() == MachineStatus.TOO_SLOW || menu.status() == MachineStatus.MORE_INPUT)) {
            // The title row only has room for the short form: the full explanation, wrapped, on hover.
            graphics.renderTooltip(font, font.split(fullReason(), 170), mouseX, mouseY);
        } else if (isHovering(GAUGE_X - 2, GAUGE_Y - 2, GAUGE_W + 4, GAUGE_H + 4, mouseX, mouseY)) {
            tooltip(graphics, mouseX, mouseY,
                    Component.translatable(machine.key("gui", "rotation"), menu.rotation(), menu.maxRotation()),
                    menu.power() > 0 && menu.speed() > 0
                            ? Component.translatable(machine.key("gui", "power"), menu.power(), menu.speed())
                            : menu.power() > 0
                            ? ProcessingBlockEntity.reason(MachineStatus.TOO_SLOW, menu.facts(), inputName(), false)
                            : Component.translatable(machine.key("gui", "rotation_hint")));
        } else if (isHovering(ARROW_X, ARROW_Y, ARROW_W, ARROW_H, mouseX, mouseY)) {
            graphics.renderTooltip(font, Component.translatable(machine.key("gui", "progress"),
                    MillSlots.scaled(menu.progress(), menu.workRequired(), 100)), mouseX, mouseY);
        }
    }

    /** Only machines without a power minimum have a crank button; the press has its vessel slot there. */
    private boolean hasCrank() { return machine.crankable() && !menu.hasVesselSlot(); }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderLabels(graphics, mouseX, mouseY);
        MachineStatus status = menu.status();
        String text = ProcessingBlockEntity.reason(status, menu.facts(), inputName(), true).getString();
        int room = statusWidth();
        if (room <= 0) return;
        if (font.width(text) > room) text = font.plainSubstrByWidth(text, room);
        graphics.drawString(font, text, imageWidth - 8 - font.width(text), titleLabelY,
                status == MachineStatus.RUNNING ? STATUS_RUNNING : STATUS_WAITING, false);
    }

    /** Left edge and width of the room the title row leaves for the status, relative to the panel. */
    private int statusX() { return titleLabelX + font.width(title) + 6; }

    private int statusWidth() { return imageWidth - 8 - statusX(); }

    private Component fullReason() {
        return ProcessingBlockEntity.reason(menu.status(), menu.facts(), inputName(), false);
    }

    /** Name of the item in the input slot (known to the client through the normal menu sync). */
    private Component inputName() {
        return menu.slots.get(MillSlots.INPUT).getItem().getHoverName();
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
        if (hasCrank() && isHovering(CRANK_X, CRANK_Y, CRANK_SIZE, CRANK_SIZE, mouseX, mouseY)) {
            graphics.blit(texture, leftPos + CRANK_X, topPos + CRANK_Y, CRANK_U, CRANK_V, CRANK_SIZE, CRANK_SIZE);
        }
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && hasCrank() && menu.getCarried().isEmpty()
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
