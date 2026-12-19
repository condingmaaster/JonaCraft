package io.github.codingjona.jonacraft.survival.rules;

import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.core.PlayerStaminaModifier;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;

/**
 * The only class that touches Core. Loaded only when {@code jonacraft_core} is installed (checked by the caller),
 * so survival runs without Core; combat then simply finds no modifier.
 */
public final class CoreStaminaHook implements PlayerStaminaModifier {
    public static void register() {
        JonaCraftCore.capabilities().register(PlayerStaminaModifier.KEY, new CoreStaminaHook());
    }

    @Override
    public float regenFactor(Player player) {
        if (!(player instanceof ServerPlayer p) || SurvivalServer.exempt(p)) {
            return 1f;
        }
        PlayerSurvival s = SurvivalData.of(p);
        return SurvivalStep.staminaRegenFactor(s, SurvivalServer.config, p.level().getDifficulty() == Difficulty.PEACEFUL);
    }

    @Override
    public float maxFactor(Player player) {
        if (!(player instanceof ServerPlayer p) || SurvivalServer.exempt(p)) {
            return 1f;
        }
        PlayerSurvival s = SurvivalData.of(p);
        return SurvivalStep.staminaMaxFactor(s, SurvivalServer.config, p.level().getDifficulty() == Difficulty.PEACEFUL);
    }
}
