package io.github.codingjona.jonacraft.core.client;

import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.core.settings.SettingDescriptor;
import io.github.codingjona.jonacraft.core.settings.SettingType;
import io.github.codingjona.jonacraft.core.settings.SettingsLayout;
import io.github.codingjona.jonacraft.core.settings.SettingsRegistry;
import io.github.codingjona.jonacraft.core.settings.SettingsSession;
import io.github.codingjona.jonacraft.core.settings.SettingsShare;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Plain list of every setting the installed JonaCraft modules published (see {@link SettingsShare}), grouped by
 * module. No design effort: labels on the left, one control on the right, a restart notice, Done and Reset. Values
 * are collected in a {@link SettingsSession}; live settings apply at once, file settings are written when it closes.
 */
public final class SettingsScreen extends Screen {
    private static final int ROW_WIDTH = 310;
    private static final int CONTROL_WIDTH = 150;

    private final Screen parent;
    private final SettingsSession session;
    private List<String> saveErrors = List.of();
    private boolean warned;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("jonacraft_core.settings.title"));
        this.parent = parent;
        SettingsRegistry registry = SettingsRegistry.fromShared(
                FabricLoader.getInstance().getObjectShare().get(SettingsShare.KEY));
        for (String warning : registry.warnings()) JonaCraftCore.LOGGER.warn("JonaCraft settings: {}", warning);
        this.session = new SettingsSession(registry, FabricLoader.getInstance().getConfigDir());
        for (String error : session.errors()) JonaCraftCore.LOGGER.warn("JonaCraft settings: {}", error);
    }

    @Override
    protected void init() {
        SettingsLayout layout = SettingsLayout.of(this.height);
        SettingsList list = new SettingsList(this.minecraft, this.width, layout.listHeight(), layout.listTop());
        for (Map.Entry<String, List<SettingDescriptor>> group : session.registry().byModule().entrySet()) {
            list.addEntryPublic(new HeaderEntry(Component.translatableWithFallback(group.getKey() + ".settings.group",
                    group.getKey())));
            for (SettingDescriptor d : group.getValue()) list.addEntryPublic(new SettingEntry(d));
        }
        if (session.registry().all().isEmpty()) {
            list.addEntryPublic(new HeaderEntry(Component.translatable("jonacraft_core.settings.none")));
        }
        addRenderableWidget(list);
        int left = this.width / 2 - ROW_WIDTH / 2;
        addRenderableWidget(Button.builder(Component.translatable("jonacraft_core.settings.reset"), button -> {
            session.resetAll();
            rebuildWidgets();
        }).bounds(left, layout.buttonY(), CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(left + ROW_WIDTH - CONTROL_WIDTH, layout.buttonY(), CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
        SettingsLayout layout = SettingsLayout.of(this.height);
        if (!saveErrors.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("jonacraft_core.settings.save_failed",
                    saveErrors.get(0)), this.width / 2, layout.noticeY(), 0xFF5555);
        } else if (session.restartNeeded()) {
            graphics.drawCenteredString(this.font, Component.translatable("jonacraft_core.settings.restart_needed"),
                    this.width / 2, layout.noticeY(), 0xFFFF55);
        }
    }

    /** Writes the changes; if that fails the screen stays once and shows why, the second attempt closes anyway. */
    @Override
    public void onClose() {
        saveErrors = session.commit();
        for (String error : saveErrors) JonaCraftCore.LOGGER.warn("JonaCraft settings not saved: {}", error);
        if (!saveErrors.isEmpty() && !warned) {
            warned = true;
            return;
        }
        this.minecraft.setScreen(parent);
    }

    private final class SettingsList extends ContainerObjectSelectionList<Row> {
        SettingsList(Minecraft minecraft, int width, int height, int top) {
            super(minecraft, width, height, top, SettingsLayout.ROW_HEIGHT);
        }

        void addEntryPublic(Row row) { addEntry(row); }

        @Override
        public int getRowWidth() { return ROW_WIDTH; }
    }

    private abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
    }

    private final class HeaderEntry extends Row {
        private final Component text;

        HeaderEntry(Component text) { this.text = text; }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                           int mouseY, boolean hovering, float partialTick) {
            graphics.drawCenteredString(SettingsScreen.this.font, text, left + width / 2, top + 8, 0xFFFFA0);
        }

        @Override public List<? extends GuiEventListener> children() { return List.of(); }
        @Override public List<? extends NarratableEntry> narratables() { return List.of(); }
    }

    private final class SettingEntry extends Row {
        private final SettingDescriptor descriptor;
        private final Component label;
        private final AbstractWidget control;

        SettingEntry(SettingDescriptor d) {
            this.descriptor = d;
            Component name = Component.translatableWithFallback(d.labelKey(), d.id());
            this.label = d.needsRestart() ? name.copy().append(Component.translatable("jonacraft_core.settings.restart_mark")) : name;
            this.control = createControl(d);
        }

        private AbstractWidget createControl(SettingDescriptor d) {
            String value = session.value(d);
            switch (d.type()) {
                case BOOLEAN:
                    return CycleButton.onOffBuilder(Boolean.parseBoolean(value))
                            .create(0, 0, CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT, Component.empty(),
                                    (button, on) -> session.set(d, Boolean.toString(on)));
                case CHOICE:
                    return CycleButton.<String>builder(c -> Component.translatableWithFallback(d.labelKey() + ".value." + c, c))
                            .withValues(d.choices()).withInitialValue(value)
                            .create(0, 0, CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT, Component.empty(),
                                    (button, c) -> session.set(d, c));
                default:
                    return new ValueSlider(d, value);
            }
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                           int mouseY, boolean hovering, float partialTick) {
            int textY = top + (SettingsLayout.WIDGET_HEIGHT - 8) / 2 + 2;
            graphics.drawString(SettingsScreen.this.font, label, left, textY, session.changed(descriptor) ? 0xFFFF55 : 0xFFFFFF);
            control.setX(left + width - CONTROL_WIDTH);
            control.setY(top + 2);
            control.render(graphics, mouseX, mouseY, partialTick);
        }

        @Override public List<? extends GuiEventListener> children() { return List.of(control); }
        @Override public List<? extends NarratableEntry> narratables() { return List.of(control); }
    }

    /** Slider over a whole-number or decimal range; an "auto" setting has an extra first position for auto. */
    private final class ValueSlider extends AbstractSliderButton {
        private final SettingDescriptor d;
        private final List<String> steps = new ArrayList<>();

        ValueSlider(SettingDescriptor d, String current) {
            super(0, 0, CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT, Component.empty(), 0.0);
            this.d = d;
            if (d.type() == SettingType.INT) {
                if (d.allowAuto()) steps.add(SettingDescriptor.AUTO);
                long min = (long) Math.ceil(d.min()), max = Math.min((long) Math.floor(d.max()), min + 10_000);
                for (long v = min; v <= max; v++) steps.add(Long.toString(v));
            } else {
                for (int i = 0; i <= 20; i++) steps.add(d.normalize(Double.toString(d.min() + (d.max() - d.min()) * i / 20.0)));
            }
            int index = Math.max(0, steps.indexOf(current));
            if (!steps.contains(current)) {                                 // decimal between two steps
                double target = parse(current, d.min());
                double best = Double.MAX_VALUE;
                for (int i = 0; i < steps.size(); i++) {
                    double diff = Math.abs(parse(steps.get(i), d.min()) - target);
                    if (diff < best) { best = diff; index = i; }
                }
            }
            this.value = steps.size() <= 1 ? 0.0 : index / (double) (steps.size() - 1);
            updateMessage();
        }

        private static double parse(String s, double fallback) {
            try { return Double.parseDouble(s); } catch (NumberFormatException e) { return fallback; }
        }

        private String selected() {
            int index = (int) Math.round(this.value * (steps.size() - 1));
            return steps.get(Math.max(0, Math.min(steps.size() - 1, index)));
        }

        @Override
        protected void updateMessage() {
            String s = selected();
            setMessage(SettingDescriptor.AUTO.equals(s) ? Component.translatable("jonacraft_core.settings.auto") : Component.literal(s));
        }

        @Override
        protected void applyValue() {
            session.set(d, selected());
        }
    }
}
