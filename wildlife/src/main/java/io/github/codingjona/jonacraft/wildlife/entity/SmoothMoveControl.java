package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import io.github.codingjona.jonacraft.wildlife.Locomotion.Tier;
import java.util.Locale;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Vanilla ground move control with the shared movement foundation layered on top. While {@code smooth} is off
 * it is exactly {@link MoveControl}. While on, vanilla still decides jumping and the wanted position, and this
 * class replaces only the two outputs "facing" and "speed": the turn is rate-limited toward a look-ahead point
 * on the path, the speed ramps up and down and eases off before the path's end and in tight turns.
 */
public final class SmoothMoveControl extends MoveControl {
    private static final int TIER_INTERVAL = 20;

    private boolean smooth;
    private boolean ownMove;
    private boolean ownMoveOnly;
    private Locomotion.Smoothing mode = Locomotion.Smoothing.OFF;
    private double sway;
    private double speedScale = 1.0;
    private double ramp;
    private Tier tier = Tier.FAR;
    private float steerYaw;
    private boolean steerValid;
    private double arrival = 1.0;

    public SmoothMoveControl(Mob mob) {
        super(mob);
    }

    /** Installs the control on a mob that still has the plain vanilla one; returns null for any other control. */
    public static SmoothMoveControl install(Mob mob) {
        if (mob.moveControl instanceof SmoothMoveControl existing) return existing;
        if (mob.moveControl.getClass() != MoveControl.class) return null;
        SmoothMoveControl control = new SmoothMoveControl(mob);
        mob.moveControl = control;
        return control;
    }

    public void setSmooth(boolean smooth) { this.smooth = smooth; }
    public boolean smooth() { return smooth; }
    /** Set while one of our own goals (not a vanilla goal) is steering the mob. */
    public void setOwnMove(boolean ownMove) { this.ownMove = ownMove; }
    /** Smooth only our own moves; every vanilla-driven move is the unmodified vanilla control (farm animals). */
    public void setOwnMoveOnly(boolean ownMoveOnly) { this.ownMoveOnly = ownMoveOnly; }
    /** Lateral sway amplitude in blocks applied to the steering target (0 = none). */
    public void setSway(double amplitude) { this.sway = Math.max(0.0, Math.min(0.6, amplitude)); }
    /** Extra factor on whatever speed the running goal asked for, e.g. a slower aimless wander. */
    public void setSpeedScale(double scale) { this.speedScale = Math.max(0.2, Math.min(1.5, scale)); }
    public Tier tier() { return tier; }
    /** Current ramped speed as a multiple of the movement-speed attribute. */
    public double currentSpeed() { return ramp; }

    @Override
    public void tick() {
        long now = mob.level().getGameTime();
        if ((now + mob.getId()) % TIER_INTERVAL == 0) {
            Player player = mob.level().getNearestPlayer(mob, Locomotion.NEAR_RANGE + 2 * Locomotion.TIER_HYSTERESIS);
            tier = Locomotion.tier(tier, player == null ? Double.NaN : mob.distanceTo(player));
        }
        boolean exempt = mob.isPassenger() || mob.isVehicle() || mob.isLeashed() || mob.isBaby() || mob.isNoAi();
        mode = Locomotion.smoothing(smooth, mob.getTarget() != null, ownMove, exempt, ownMoveOnly);
        if (mode == Locomotion.Smoothing.OFF) {
            ramp = 0.0;
            steerValid = false;
            super.tick();
            return;
        }
        if (operation != Operation.MOVE_TO) {
            ramp = Locomotion.approach(ramp, 0.0, Locomotion.ACCELERATION, Locomotion.BRAKING);
            steerValid = false;
            super.tick();
            return;
        }
        double wx = wantedX, wz = wantedZ, modifier = speedModifier;
        float before = mob.getYRot();
        if (!steerValid || (now + mob.getId()) % tier.steeringInterval() == 0) steer(now, wx, wz);
        super.tick();
        if (operation == Operation.JUMPING) {
            // Vanilla is lining up a jump onto a block: keep its facing and speed untouched for this step.
            return;
        }
        double dx = wx - mob.getX(), dz = wz - mob.getZ();
        // Right on top of a node a limited turn would orbit it; there the vanilla snap is the smooth choice.
        if (mode == Locomotion.Smoothing.COMBAT) {
            // Our own move while fighting: never slower than asked, turns only lightly rounded.
            mob.setYRot(Locomotion.turnToward(before, steerYaw, Locomotion.COMBAT_TURN_DEGREES));
            ramp = modifier;
            return;
        }
        float maxTurn = dx * dx + dz * dz < 0.36 ? 90f : Locomotion.MAX_TURN_DEGREES;
        float yaw = Locomotion.turnToward(before, steerYaw, maxTurn);
        mob.setYRot(yaw);
        double target = modifier * speedScale * arrival
                * Locomotion.turnSlowdown(Locomotion.angleDifference(yaw, steerYaw));
        ramp = Locomotion.approach(ramp, target, Locomotion.ACCELERATION, Locomotion.BRAKING);
        mob.setSpeed((float) (ramp * mob.getAttributeValue(Attributes.MOVEMENT_SPEED)));
    }

    // Look-ahead target from the next two path nodes (plain arithmetic on the existing path, no new path work).
    private void steer(long now, double wx, double wz) {
        double tx = wx, tz = wz;
        arrival = 1.0;
        Path path = mob.getNavigation().getPath();
        if (path != null && !path.isDone()) {
            int next = path.getNextNodeIndex(), count = path.getNodeCount();
            Node node = path.getNode(next);
            if (next + 1 < count) {
                Node after = path.getNode(next + 1);
                double[] ahead = Locomotion.lookAhead(mob.getX(), mob.getZ(),
                        new double[] {node.x + 0.5, after.x + 0.5}, new double[] {node.z + 0.5, after.z + 0.5},
                        0, 2, 1.5, node.y == after.y);
                // Only shift the target when vanilla is really heading for that node (not a jump helper point).
                if (ahead != null && Math.abs(node.x + 0.5 - wx) < 0.51 && Math.abs(node.z + 0.5 - wz) < 0.51) {
                    tx = ahead[0];
                    tz = ahead[1];
                }
            }
            Node end = path.getEndNode();
            if (end != null) {
                double ex = end.x + 0.5 - mob.getX(), ez = end.z + 0.5 - mob.getZ();
                arrival = Locomotion.arrivalSpeed(Math.sqrt(ex * ex + ez * ez), Locomotion.ARRIVAL_RADIUS, 1.0,
                        Locomotion.MIN_ARRIVAL_FACTOR);
            }
        }
        double dx = tx - mob.getX(), dz = tz - mob.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (sway > 0.0 && length > 1.0) {
            double offset = Locomotion.sway(AdapterMath.seed(mob.getUUID()), now, sway);
            tx += -dz / length * offset;
            tz += dx / length * offset;
            dx = tx - mob.getX();
            dz = tz - mob.getZ();
        }
        if (dx * dx + dz * dz > 1.0e-6) {
            steerYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
            steerValid = true;
        } else {
            steerYaw = mob.getYRot();
        }
    }

    /** One debug line for the inspect command. */
    public String describe() {
        return String.format(Locale.ROOT, "movement: smooth=%s mode=%s tier=%s speed=%.3f (asked %.2f x scale %.2f x arrival %.2f)"
                        + " sway=%.2f moving=%s", smooth, mode, tier, ramp, speedModifier, speedScale, arrival, sway,
                !mob.getNavigation().isDone());
    }
}
