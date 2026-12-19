package io.github.codingjona.jonacraft.core;

import net.minecraft.world.entity.player.Player;

/**
 * Optional capability: a module that changes how fast a player's combat stamina regenerates and how high it can go
 * (JonaCraft Survival: thirst, cold, tiredness). Registered under {@link #KEY} during mod initialisation; read by
 * JonaCraft Combat if present. Factors are multipliers, 1 = no change; the reader clamps them.
 */
public interface PlayerStaminaModifier {
    CapabilityRegistry.Key<PlayerStaminaModifier> KEY =
            new CapabilityRegistry.Key<>("jonacraft:player_stamina_modifier", 1, PlayerStaminaModifier.class);

    float regenFactor(Player player);

    float maxFactor(Player player);
}
