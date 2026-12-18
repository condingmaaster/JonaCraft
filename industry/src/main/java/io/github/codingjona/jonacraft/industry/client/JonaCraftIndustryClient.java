package io.github.codingjona.jonacraft.industry.client;

import io.github.codingjona.jonacraft.industry.JonaCraftIndustry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

/** Client entrypoint of the Industry module; the only place that references client-only classes. */
public final class JonaCraftIndustryClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        MenuScreens.register(JonaCraftIndustry.HAND_MILL_MENU, HandMillScreen::new);
        // The rotor is not part of any blockstate, so it has to be requested as an extra model.
        ModelLoadingPlugin.register(context -> context.addModels(HandMillRenderer.ROTOR_MODEL));
        BlockEntityRenderers.register(JonaCraftIndustry.HAND_MILL_ENTITY, HandMillRenderer::new);
    }
}
