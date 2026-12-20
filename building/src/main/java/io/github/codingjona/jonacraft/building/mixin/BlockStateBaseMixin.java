package io.github.codingjona.jonacraft.building.mixin;

import io.github.codingjona.jonacraft.building.LowSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Seating. {@code getOffset} is what {@code ModelBlockRenderer.tesselateBlock} translates the baked model by (x, y and
 * z), so a Y offset moves lantern, torch, candle and flower pot models down onto the real surface. {@code getShape}
 * (outline, ray trace, and through {@code BlockBehaviour.getCollisionShape} the collision shape of these blocks) is
 * moved by the same amount so the box matches the model. Both return the vanilla value for every block outside the
 * {@code jonacraft_building:low_support_objects} tag, for blocks that already have an offset function (plants), and
 * whenever the surface below is at the block boundary.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateBaseMixin {
    @Inject(
            method = "getOffset(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"),
            cancellable = true)
    private void jonacraftBuilding$seatModel(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Vec3> callback) {
        BlockState self = (BlockState) (Object) this;
        if (!LowSupport.mayBeSeated(self.getBlock()) || self.hasOffsetFunction()) {
            return;
        }
        double dy = LowSupport.seatOffset(self, level, pos);
        if (dy != 0) {
            callback.setReturnValue(new Vec3(0, dy, 0));
        }
    }

    @Inject(
            method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"),
            cancellable = true)
    private void jonacraftBuilding$seatShape(BlockGetter level, BlockPos pos, CollisionContext context,
            CallbackInfoReturnable<VoxelShape> callback) {
        BlockState self = (BlockState) (Object) this;
        if (!LowSupport.mayBeSeated(self.getBlock()) || self.hasOffsetFunction()) {
            return;
        }
        double dy = LowSupport.seatOffset(self, level, pos);
        if (dy != 0) {
            callback.setReturnValue(callback.getReturnValue().move(0, dy, 0));
        }
    }
}
