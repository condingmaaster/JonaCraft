package io.github.codingjona.jonacraft.core.client;

import com.mojang.brigadier.Command;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Client entrypoint: {@code /jonacraft settings} opens the plain settings screen without Mod Menu. It never
 * mentions Mod Menu; the optional Mod Menu hook is a separate class that only Mod Menu itself loads.
 */
public final class JonaCraftCoreClient implements ClientModInitializer {
    private static volatile boolean openRequested;

    @Override
    public void onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("jonacraft")
                        .then(ClientCommandManager.literal("settings").executes(context -> {
                            openRequested = true;                    // opened on the next tick, after the chat screen closed
                            return Command.SINGLE_SUCCESS;
                        }))));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openRequested && client.screen == null) {
                openRequested = false;
                client.setScreen(new SettingsScreen(null));
            }
        });
    }
}
