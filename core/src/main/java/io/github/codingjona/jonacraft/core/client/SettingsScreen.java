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
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Plain list of every setting the installed JonaCraft modules published (see {@link SettingsShare}), grouped by
 * module. No design effort: labels on the left, one control on the right, a notice area, Reset, Cancel and Done.
 *
 * <p>Values are collected in a {@link SettingsSession}. Live settings apply at once. <b>Done</b> saves; if saving
 * fails the screen stays open and says which files were saved and which failed, every time, until Done succeeds or
 * Cancel is chosen. <b>Cancel</b> and Escape discard the changes and put live settings back to what they were.
 */
public final class SettingsScreen extends Screen {
    private static final int ROW_WIDTH = 310;
    private static final int CONTROL_WIDTH = 150;
    private static final int BUTTON_WIDTH = 100;
    /** More steps than this and an integer setting gets a text box instead of a slider. */
    private static final int MAX_SLIDER_STEPS = 1000;

    private final Screen parent;
    private final SettingsSession session;
    private List<String> savedFiles = List.of();
    private List<String> failedFiles = List.of();
    private String lastError;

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
        int gap = (ROW_WIDTH - 3 * BUTTON_WIDTH) / 2;
        addRenderableWidget(Button.builder(Component.translatable("jonacraft_core.settings.reset"), button -> {
            List<String> problems = session.resetAll();
            lastError = problems.isEmpty() ? null : problems.get(0);
            rebuildWidgets();
        }).bounds(left, layout.buttonY(), BUTTON_WIDTH, SettingsLayout.WIDGET_HEIGHT).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + BUTTON_WIDTH + gap, layout.buttonY(), BUTTON_WIDTH, SettingsLayout.WIDGET_HEIGHT).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> done())
                .bounds(left + ROW_WIDTH - BUTTON_WIDTH, layout.buttonY(), BUTTON_WIDTH, SettingsLayout.WIDGET_HEIGHT).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, Math.min(12, this.height / 8), 0xFFFFFF);
        SettingsLayout layout = SettingsLayout.of(this.height);
        int y = layout.noticeY();
        if (!failedFiles.isEmpty()) {
            if (!savedFiles.isEmpty()) {
                line(graphics, Component.translatable("jonacraft_core.settings.saved", String.join(", ", savedFiles)).getString(), y, 0x55FF55);
            }
            line(graphics, Component.translatable("jonacraft_core.settings.failed", String.join("; ", failedFiles)).getString(),
                    y + SettingsLayout.LINE_HEIGHT, 0xFF5555);
        } else if (lastError != null) {
            line(graphics, lastError, y, 0xFF5555);
        } else if (session.restartNeeded()) {
            line(graphics, Component.translatable("jonacraft_core.settings.restart_needed").getString(), y, 0xFFFF55);
        }
    }

    private void line(GuiGraphics graphics, String text, int y, int color) {
        graphics.drawCenteredString(this.font, this.font.plainSubstrByWidth(text, this.width - 16), this.width / 2, y, color);
    }

    /** Done: save. On a failure stay open and list what was saved and what failed; the next Done retries the rest. */
    private void done() {
        SettingsSession.CommitResult result = session.commit();
        savedFiles = result.saved();
        failedFiles = result.failed();
        for (String failed : failedFiles) JonaCraftCore.LOGGER.warn("JonaCraft settings not saved: {}", failed);
        if (result.ok()) this.minecraft.setScreen(parent);
    }

    /** Cancel and Escape: discard; live settings go back to what they were when the screen opened. */
    @Override
    public void onClose() {
        for (String problem : session.cancel()) JonaCraftCore.LOGGER.warn("JonaCraft settings: could not restore {}", problem);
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
                                    (button, on) -> report(session.set(d, Boolean.toString(on))));
                case CHOICE:
                    return CycleButton.<String>builder(c -> Component.translatableWithFallback(d.labelKey() + ".value." + c, c))
                            .withValues(d.choices()).withInitialValue(value)
                            .create(0, 0, CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT, Component.empty(),
                                    (button, c) -> report(session.set(d, c)));
                case INT:
                    if (wide(d)) return numberBox(d, value);
                    return new ValueSlider(d, value);
                default:
                    return new ValueSlider(d, value);
            }
        }

        private boolean wide(SettingDescriptor d) {
            double steps = Math.floor(d.max()) - Math.ceil(d.min()) + 1 + (d.allowAuto() ? 1 : 0);
            return steps > MAX_SLIDER_STEPS;
        }

        private EditBox numberBox(SettingDescriptor d, String value) {
            EditBox box = new EditBox(SettingsScreen.this.font, 0, 0, CONTROL_WIDTH, SettingsLayout.WIDGET_HEIGHT, Component.empty());
            box.setMaxLength(12);
            box.setFilter(s -> s.matches("-?[0-9]*") || (d.allowAuto() && "auto".startsWith(s.toLowerCase(Locale.ROOT))));
            box.setValue(value);
            box.setResponder(s -> {
                if (!s.isEmpty() && !s.equals("-")) report(session.set(d, s));
            });
            return box;
        }

        private void report(String error) {
            lastError = error;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                           int mouseY, boolean hovering, float partialTick) {
            boolean inactive = session.inactive(descriptor);
            Component note = null;
            if (inactive) {
                SettingDescriptor master = session.registry().get(descriptor.dependsOn());
                note = Component.translatable("jonacraft_core.settings.inactive",
                        Component.translatableWithFallback(master.labelKey(), master.id()));
            } else if (session.unreadable(descriptor)) {
                note = Component.translatable("jonacraft_core.settings.unreadable");
            }
            int color = inactive ? 0x808080 : session.changed(descriptor) ? 0xFFFF55 : 0xFFFFFF;
            int textY = note == null ? top + (SettingsLayout.WIDGET_HEIGHT - 8) / 2 + 2 : top + 3;
            int labelWidth = width - CONTROL_WIDTH - 6;
            graphics.drawString(SettingsScreen.this.font, SettingsScreen.this.font.plainSubstrByWidth(label.getString(), labelWidth),
                    left, textY, color);
            if (note != null) {
                graphics.drawString(SettingsScreen.this.font,
                        SettingsScreen.this.font.plainSubstrByWidth(note.getString(), labelWidth), left, top + 13,
                        inactive ? 0x808080 : 0xFFAA55);
            }
            control.setX(left + width - CONTROL_WIDTH);
            control.setY(top + 2);
            control.active = !inactive;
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
                long min = (long) Math.ceil(d.min()), max = (long) Math.floor(d.max());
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
            lastError = session.set(d, selected());
        }
    }
}
