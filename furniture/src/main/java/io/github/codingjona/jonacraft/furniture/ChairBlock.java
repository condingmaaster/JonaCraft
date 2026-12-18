package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.MapCodec;
import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/** Chair: right-click with an empty hand to sit. One sitter at a time. */
public class ChairBlock extends FurnitureBlock {
    public ChairBlock(Properties properties) {
        super(properties, Boxes.CHAIR, false);
    }

    @Override
    protected MapCodec<ChairBlock> codec() {
        return simpleCodec(ChairBlock::new);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (player.isSecondaryUseActive() || player.isPassenger()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!seatsAt(level, pos).isEmpty()) {
            return InteractionResult.CONSUME;
        }
        SeatEntity seat = new SeatEntity(JonaCraftFurniture.SEAT, level);
        seat.moveTo(pos.getX() + 0.5, pos.getY() + SeatEntity.Y_OFFSET, pos.getZ() + 0.5,
                state.getValue(FACING).toYRot(), 0);
        if (level.addFreshEntity(seat) && !player.startRiding(seat)) {
            seat.discard();
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!level.isClientSide && !newState.is(this)) {
            seatsAt(level, pos).forEach(SeatEntity::discard);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    private static List<SeatEntity> seatsAt(Level level, BlockPos pos) {
        return level.getEntitiesOfClass(SeatEntity.class, new AABB(pos), seat -> !seat.isRemoved());
    }
}
