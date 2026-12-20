package io.github.codingjona.jonacraft.core.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Optional Mod Menu hook, named only by the {@code modmenu} entrypoint of fabric.mod.json. Without Mod Menu this
 * class is never loaded (nothing else references it). Compiled against a signature stub that is not packaged, see
 * docs/design/SETTINGS.md.
 */
public final class ModMenuEntry implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SettingsScreen::new;
    }
}
