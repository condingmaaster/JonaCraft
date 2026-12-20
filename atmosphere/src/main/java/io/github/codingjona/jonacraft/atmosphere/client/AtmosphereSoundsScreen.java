package io.github.codingjona.jonacraft.atmosphere.client;

import io.github.codingjona.jonacraft.atmosphere.logic.EmitterConfig;
import io.github.codingjona.jonacraft.atmosphere.logic.SliderLayout;
import io.github.codingjona.jonacraft.atmosphere.logic.VolumeGroup;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Volume sliders of the JonaCraft soundscape. Changes apply immediately and are saved when the screen closes. */
public final class AtmosphereSoundsScreen extends Screen {
    private static final int SLIDER_WIDTH = 150;
    private static final int WIDE_WIDTH = 310;
    private static final int WIDGET_HEIGHT = SliderLayout.WIDGET_HEIGHT;

    private final Screen parent;
    private final List<VolumeSlider> sliders = new ArrayList<>();

    public AtmosphereSoundsScreen(Screen parent) {
        super(Component.translatable("jonacraft_atmosphere.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        sliders.clear();
        int left = this.width / 2 - WIDE_WIDTH / 2;
        int right = this.width / 2 + WIDE_WIDTH / 2 - SLIDER_WIDTH;
        SliderLayout layout = SliderLayout.of(this.height, VolumeGroup.values().length);
        int top = layout.top();
        addSlider(VolumeGroup.MASTER, left, top, WIDE_WIDTH);
        int index = 0;
        for (VolumeGroup group : VolumeGroup.values()) {
            if (group == VolumeGroup.MASTER) continue;
            int x = index % 2 == 0 ? left : right;
            int y = layout.rowY(1 + index / 2);
            addSlider(group, x, y, SLIDER_WIDTH);
            index++;
        }
        int bottom = layout.bottom();
        addRenderableWidget(Button.builder(Component.translatable("jonacraft_atmosphere.options.reset"), button -> {
            JonaCraftAtmosphereClient.setConfig(JonaCraftAtmosphereClient.config().withDefaultVolumes());
            for (VolumeSlider slider : sliders) slider.refresh();
        }).bounds(left, bottom, SLIDER_WIDTH, WIDGET_HEIGHT).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(right, bottom, SLIDER_WIDTH, WIDGET_HEIGHT).build());
    }

    private void addSlider(VolumeGroup group, int x, int y, int width) {
        VolumeSlider slider = new VolumeSlider(group, x, y, width);
        sliders.add(slider);
        addRenderableWidget(slider);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 15, 0xFFFFFF);
    }

    @Override
    public void removed() {
        JonaCraftAtmosphereClient.saveConfig();
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    /** Vanilla-style slider bound to one volume group; writes through to the live configuration. */
    private static final class VolumeSlider extends AbstractSliderButton {
        private final VolumeGroup group;

        VolumeSlider(VolumeGroup group, int x, int y, int width) {
            super(x, y, width, WIDGET_HEIGHT, CommonComponents.EMPTY,
                    JonaCraftAtmosphereClient.config().volumePercent(group) / (double) VolumeGroup.MAX_PERCENT);
            this.group = group;
            updateMessage();
        }

        private int percent() {
            return VolumeGroup.clampPercent((int) Math.round(this.value * VolumeGroup.MAX_PERCENT));
        }

        void refresh() {
            this.value = JonaCraftAtmosphereClient.config().volumePercent(group) / (double) VolumeGroup.MAX_PERCENT;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int percent = percent();
            Component amount = percent == 0 ? CommonComponents.OPTION_OFF : Component.literal(percent + "%");
            setMessage(CommonComponents.optionNameValue(
                    Component.translatable("jonacraft_atmosphere.options.volume." + group.key()), amount));
        }

        @Override
        protected void applyValue() {
            JonaCraftAtmosphereClient.setConfig(JonaCraftAtmosphereClient.config().withVolume(group, percent()));
        }
    }
}
