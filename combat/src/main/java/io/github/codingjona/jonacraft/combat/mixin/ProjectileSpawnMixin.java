package io.github.codingjona.jonacraft.combat.mixin;

import io.github.codingjona.jonacraft.combat.CombatServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A mob that is stunned or knocked down must not shoot: brain-based mobs (piglin with a crossbow, breeze, ...) ignore
 * the goal control flags the reaction switches off, but every projectile they fire is added to the level through
 * {@code ServerLevel.addFreshEntity}. This refuses the spawn of a projectile or evoker fang whose owner is a
 * staggered mob ({@link CombatServer#refuseSpawn}); everything else passes untouched. {@code require = 0}: if
 * another mod makes the injection fail the game still starts and only this protection is lost.
 */
@Mixin(ServerLevel.class)
abstract class ProjectileSpawnMixin {
    @Inject(method = "addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void jonacraftCombat$refuseStaggeredShot(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (CombatServer.refuseSpawn(entity)) {
            cir.setReturnValue(false);
        }
    }
}
