package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Turns the rotation it is given into energy: about once a second (staggered by position) it reads its rotation
 * power, publishes it as its output and lets {@link ElectricGrid} balance the network. Nothing is saved; a loaded
 * generator produces again within a second.
 */
public final class GeneratorBlockEntity extends BlockEntity implements RotationReceiver {
    private final RotationIntake intake = new RotationIntake();
    private int produced;
    private int supply;
    private int motors;
    private int cables;
    private int batteries;
    private int charge;

    public GeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.GENERATOR_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneratorBlockEntity generator) {
        if (Math.floorMod(level.getGameTime() + pos.asLong() * 31L, (long) RotationGrid.INTERVAL) != 0) return;
        generator.produced = Math.max(0, generator.intake.rate(level.getGameTime()));
        ElectricGrid.balance(level, pos);
    }

    @Override public RotationIntake rotationIntake() { return intake; }

    /** Energy units per second this generator makes (its rotation power). */
    public int produced() { return produced; }

    void networkSummary(int supply, int motors, int cables, int batteries, int charge) {
        this.batteries = batteries;
        this.charge = charge;
        this.supply = supply;
        this.motors = motors;
        this.cables = cables;
    }

    /** Total supply of the network at the last balance, or -1 when the network was too large to evaluate. */
    public int supply() { return supply; }
    public int motors() { return motors; }
    public int cables() { return cables; }
    public int batteries() { return batteries; }
    public int charge() { return charge; }
}
