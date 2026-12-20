package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.EndermanLogic;
import io.github.codingjona.jonacraft.wildlife.MonsterLogic;
import java.util.Locale;
import net.minecraft.world.entity.monster.EnderMan;

/**
 * Careful enderman layer at the priority of its vanilla random stroll (7): the freeze-when-looked-at goal (1), the
 * melee goal (2) and every target goal outrank it, and it does nothing while the enderman has a target. A calm
 * enderman that hears a noise (at least 0.25 loud, walls counted; fights are not heard) turns towards it, drifts
 * slowly closer (0.7) on budgeted paths, stops 6 blocks short and lingers 3 s looking at the place. Sound never makes
 * it hostile. Its own calm walking (including the vanilla stroll) goes through the smooth move control; with a target
 * the control is plain vanilla. Staring, teleporting, block carrying, water and daylight stay vanilla.
 */
final class EndermanGoal extends MonsterGoal {
    static final int PRIORITY = 7;

    private final EnderMan enderman;
    private EndermanLogic.Step step = EndermanLogic.Step.IDLE;
    private long lingerUntil = Long.MIN_VALUE;
    private double lingerX, lingerY, lingerZ;
    private long stops;

    EndermanGoal(EnderMan enderman, SmoothMoveControl control) {
        super(enderman, control);
        this.enderman = enderman;
    }

    @Override protected boolean engaged() {
        return step == EndermanLogic.Step.TURN || step == EndermanLogic.Step.DRIFT || step == EndermanLogic.Step.LINGER;
    }

    @Override protected String mode() {
        return engaged() ? step.name() : "VANILLA";
    }

    @Override
    protected boolean takesUp(float loudness) { return EndermanLogic.interested(loudness); }

    @Override
    protected void think(long now) {
        if (control != null) control.setSmooth(true);
        if (enderman.getTarget() != null) {
            hearing.stop();
            lingerUntil = Long.MIN_VALUE;
            step = EndermanLogic.Step.IDLE;
            return;
        }
        MonsterLogic.Hearing.Phase phase = listen(now);
        if (phase != MonsterLogic.Hearing.Phase.IDLE && starved()) {
            hearing.stop();
            phase = MonsterLogic.Hearing.Phase.IDLE;
        }
        double toNoise = Math.sqrt(enderman.distanceToSqr(hearing.x(), hearing.y(), hearing.z()));
        step = EndermanLogic.step(phase, toNoise, now, lingerUntil);
        if (step == EndermanLogic.Step.STOP) linger(now);
        if (step == EndermanLogic.Step.IDLE) forgive();
    }

    // Stop following: stand still and look at the heard place for a while.
    private void linger(long now) {
        lingerX = hearing.x();
        lingerY = hearing.y();
        lingerZ = hearing.z();
        hearing.stop();
        lingerUntil = now + EndermanLogic.LINGER_TICKS;
        stops++;
        enderman.getNavigation().stop();
        step = EndermanLogic.Step.LINGER;
    }

    @Override
    protected void act(long now) {
        switch (step) {
            case TURN, DRIFT -> {
                if (enderman.getTarget() != null) return;
                // Re-checked every tick (thinking may be slow in a far tier): never closer than the stand-off.
                if (step == EndermanLogic.Step.DRIFT && EndermanLogic.step(hearing.phase(),
                        Math.sqrt(enderman.distanceToSqr(hearing.x(), hearing.y(), hearing.z())), now, lingerUntil)
                        == EndermanLogic.Step.STOP) {
                    linger(now);
                    return;
                }
                actHearing(now, EndermanLogic.DRIFT_SPEED);
            }
            case LINGER -> {
                enderman.getNavigation().stop();
                enderman.getLookControl().setLookAt(lingerX, lingerY + 1.5, lingerZ, 10f, 20f);
                if (now >= lingerUntil) step = EndermanLogic.Step.IDLE;
            }
            default -> { }
        }
    }

    @Override
    protected String detail(long now) {
        return String.format(Locale.ROOT, "step=%s lingerLeft=%d stops=%d standoff=%.1f carrying=%s creepy=%s",
                step, lingerUntil == Long.MIN_VALUE ? 0 : Math.max(0, lingerUntil - now), stops, EndermanLogic.STANDOFF,
                enderman.getCarriedBlock() == null ? "-" : enderman.getCarriedBlock().getBlock().getName().getString(),
                enderman.isCreepy());
    }
}
