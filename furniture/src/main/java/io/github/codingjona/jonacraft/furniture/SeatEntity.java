package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.Boxes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Invisible, non-colliding helper a sitter rides. It is never written to disk (the type is registered with
 * {@code noSave}), and it removes itself as soon as nobody sits on it or its chair is gone, so no seat can be
 * left behind by a restart, a dismount or a broken chair.
 */
public class SeatEntity extends Entity {
    /** Entity height above the block floor; the passenger attaches at the top of the 2 pixel high entity. */
    public static final double Y_OFFSET = (Boxes.CHAIR_SEAT_HEIGHT - 2) / 16.0;

    public SeatEntity(EntityType<? extends SeatEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        boolean chairGone = !(level().getBlockState(blockPosition()).getBlock() instanceof ChairBlock);
        if (chairGone || (tickCount > 1 && !isVehicle())) {
            discard();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
