package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.GearStage;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Holds what one shaft (or gearbox) currently carries. The server tick is O(1): it reads the leases and tells clients
 * only when the carried power changed. Nothing here needs saving; the power is written to the tag only
 * because the same tag is the client update, and a loaded value is clamped and corrected on the next tick.
 */
public final class ShaftBlockEntity extends BlockEntity implements RotationReceiver {
    private static final String POWER_KEY = "Power";
    private static final String STAGE_KEY = "Stage";

    private final RotationIntake intake = new RotationIntake();
    /** Client-side prediction of the turn; advanced by the renderer only. */
    private final SpinMotion motion = new SpinMotion();
    private int power;
    /** Gear stage of this part (see {@link GearStage}): shafts behind a gear turn at the changed speed. */
    private int stage;

    public ShaftBlockEntity(BlockPos pos, BlockState state) {
        this(JonaCraftIndustry.SHAFT_ENTITY, pos, state);
    }

    /** For other parts that only carry rotation and show it (the gearbox). */
    public ShaftBlockEntity(BlockEntityType<? extends ShaftBlockEntity> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ShaftBlockEntity shaft) {
        int now = shaft.intake.rate(level.getGameTime());
        int stageNow = now > 0 ? shaft.intake.lastStage() : 0;
        if (now == shaft.power && stageNow == shaft.stage) return;
        shaft.power = now;
        shaft.stage = stageNow;
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    @Override public RotationIntake rotationIntake() { return intake; }

    public int power() { return power; }

    /** Gear stage of this part: 0 without gears, 1 behind a reduction, -1 behind a gear the other way, and so on. */
    public int stage() { return stage; }

    public SpinMotion motion() { return motion; }

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(POWER_KEY, power);
        tag.putInt(STAGE_KEY, stage);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        power = Math.max(0, Math.min(RotationNetwork.MAX_POWER, tag.getInt(POWER_KEY)));
        stage = GearStage.clamp(tag.getInt(STAGE_KEY));
        motion.setPower(power, stage);
    }
}
