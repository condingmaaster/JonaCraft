/*
 * Compile-only signature stub. NOT packaged into any JonaCraft JAR; the real class comes from Mod Menu at runtime.
 *
 * Upstream project: Mod Menu, https://github.com/TerraformersMC/ModMenu
 * Stubbed version:  11.0.5
 * Licence:          MIT License, "Copyright (c) 2018-2020 Prospector" (text in the Mod Menu 11.0.5 JAR, file LICENSE)
 *
 * See docs/design/SETTINGS.md for how to update it and the checkModMenuStub build task that compares it with the
 * real JAR.
 */
package com.terraformersmc.modmenu.api;

import net.minecraft.client.gui.screens.Screen;

@FunctionalInterface
public interface ConfigScreenFactory<S extends Screen> {
    S create(Screen parent);
}
