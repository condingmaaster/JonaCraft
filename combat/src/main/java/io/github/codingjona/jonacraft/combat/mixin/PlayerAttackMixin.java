package io.github.codingjona.jonacraft.combat.mixin;

import io.github.codingjona.jonacraft.combat.CombatServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Removes the light-combo damage modifier as soon as the vanilla melee attack has resolved. */
@Mixin(Player.class)
abstract class PlayerAttackMixin {
    @Inject(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"))
    private void jonacraftCombat$afterAttack(Entity target, CallbackInfo ci) {
        CombatServer.afterAttack((Player) (Object) this);
    }
}
