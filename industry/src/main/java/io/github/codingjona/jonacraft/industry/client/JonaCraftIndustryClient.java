package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screens.MenuScreens;

/** Client entrypoint of the Industry module; the only place that references client-only classes. */
public final class JonaCraftIndustryClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        MenuScreens.register(JonaCraftIndustry.HAND_MILL_MENU, HandMillScreen::new);
    }
}
