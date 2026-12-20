package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.GuardLogic;
import io.github.codingjona.jonacraft.wildlife.RaiderLogic;
import io.github.codingjona.jonacraft.wildlife.RaiderLogic.PillagerMove;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * Pillager positioning. The vanilla crossbow goal must never be interrupted: its {@code stop()} clears the attack
 * target and empties a charged crossbow (javap of {@code RangedCrossbowAttackGoal.stop}). So this goal holds no
 * flags at all and never touches navigation; it only adds the vanilla strafe input (the mechanism the vanilla bow
 * goal uses, which also refuses to strafe off ledges) while the crossbow goal is standing and shooting: BACK_OFF
 * when the target is inside 5 blocks (until 6.5), SPREAD sideways away from another raider closer than 2.5 blocks
 * (until 3.5). Walking towards the target, charging, aiming, shooting, raids, patrols and the patrol hold-ground
 * goal stay vanilla.
 */
final class PillagerGoal extends MonsterGoal {
    static final int PRIORITY = 3;
    private static final double ALLY_RANGE = 4.0;
    /** The vanilla crossbow goal's attack radius for pillagers (javap: {@code new RangedCrossbowAttackGoal(this, 1.0, 8.0f)}). */
    private static final double CROSSBOW_RANGE = 8.0;

    private final Pillager pillager;
    private final long seed;
    private PillagerMove move = PillagerMove.HOLD;
    private int side = 1;
    private double distance = Double.NaN;
    private double allyDistance = Double.NaN;
    private boolean inRange;
    private WrappedGoal crossbowGoal;
    private long backOffs, spreads, strafeTicks;
    private boolean hurt;
    private final GuardLogic.Budget budget = new GuardLogic.Budget();

    PillagerGoal(Pillager pillager) {
        super(pillager, null);
        this.pillager = pillager;
        this.seed = AdapterMath.seed(pillager.getUUID());
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override protected boolean engaged() { return move != PillagerMove.HOLD; }
    @Override protected String mode() { return move == PillagerMove.HOLD ? "VANILLA" : move.name(); }

    /**
     * Whether the vanilla crossbow goal is running and standing: found once in the goal selector (it never sets the
     * aggressive flag in 1.21.1, so that flag is no signal), plus crossbow in hand, sight, range and no path (it stops
     * its path exactly when it sees the target in range).
     */
    private boolean standing(LivingEntity target) {
        if (crossbowGoal == null) {
            for (WrappedGoal wrapped : pillager.goalSelector.getAvailableGoals()) {
                if (wrapped.getGoal() instanceof RangedCrossbowAttackGoal<?>) crossbowGoal = wrapped;
            }
            if (crossbowGoal == null) return false;
        }
        // The crossbow goal itself must be running (not, e.g., the patrol hold-ground goal that outranks it).
        return crossbowGoal.isRunning() && target.isAlive() && pillager.isHolding(Items.CROSSBOW)
                && pillager.getNavigation().isDone()
                && pillager.getSensing().hasLineOfSight(target) && pillager.distanceTo(target) <= CROSSBOW_RANGE;
    }

    @Override
    protected void think(long now) {
        LivingEntity target = pillager.getTarget();
        if (target == null || !target.isAlive() || target instanceof Raider) {
            move = PillagerMove.HOLD;
            inRange = false;
            distance = Double.NaN;
            return;
        }
        distance = pillager.distanceTo(target);
        inRange = standing(target);
        Raider ally = nearestAlly();
        allyDistance = ally == null ? Double.NaN : pillager.distanceTo(ally);
        // Never in an active raid (it fights on there). The wider back-off of a badly hurt pillager counts as
        // avoiding like every other one: after about 5 s of it the budget says commit, and it backs off only as far
        // as a healthy pillager (5 blocks) for the commit window, so the player can close in.
        hurt = !pillager.hasActiveRaid()
                && GuardLogic.lowHealth(GuardLogic.Role.PILLAGER, pillager.getHealth(), pillager.getMaxHealth(), hurt);
        boolean wide = hurt && budget.mayAvoid(now);
        PillagerMove next = RaiderLogic.pillagerMove(move, distance, allyDistance, inRange, wide);
        budget.tick(now, wide && next == PillagerMove.BACK_OFF && distance >= RaiderLogic.KEEP_NEAR);
        if (next != move) {
            if (next == PillagerMove.BACK_OFF) backOffs++;
            if (next == PillagerMove.SPREAD) spreads++;
            // The side is chosen when a move starts and kept, so the pillager does not wobble.
            side = ally != null ? RaiderLogic.sideAwayFrom(pillager.getX(), pillager.getZ(), target.getX(), target.getZ(),
                    ally.getX(), ally.getZ(), seed) : RaiderLogic.backSide(seed, now);
        }
        move = next;
    }

    // Fixed small box; any raider with a target counts (pillagers and vindicators alike).
    private Raider nearestAlly() {
        List<Raider> near = pillager.level().getEntitiesOfClass(Raider.class,
                AABB.ofSize(pillager.position(), ALLY_RANGE * 2, 4.0, ALLY_RANGE * 2),
                r -> r != pillager && r.isAlive() && r.getTarget() != null);
        Raider best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Raider r : near) {
            double d = r.distanceToSqr(pillager);
            if (d < bestDistance) {
                bestDistance = d;
                best = r;
            }
        }
        return best;
    }

    @Override
    protected void act(long now) {
        LivingEntity target = pillager.getTarget();
        // Re-checked every tick: the moment the crossbow goal wants to walk (lost sight, out of range), it has the
        // move control to itself again.
        if (target == null || !standing(target)) return;
        pillager.getMoveControl().strafe(RaiderLogic.strafeForward(move), RaiderLogic.strafeSide(move, side));
        strafeTicks++;
    }

    @Override
    public void stop() {
        // No navigation stop (the crossbow goal owns the path); only clear the sideways input the strafe left.
        pillager.setXxa(0f);
        move = PillagerMove.HOLD;
    }

    @Override
    protected String tacticSummary() {
        return String.format(Locale.ROOT, "move=%s side=%d inRange=%s hurt=%s avoided=%d commits=%d ally=%s backOffs=%d spreads=%d strafeTicks=%d",
                move, side, inRange, hurt, budget.avoided(), budget.commits(), allyDistance != allyDistance ? "-" : String.format(Locale.ROOT, "%.1f", allyDistance),
                backOffs, spreads, strafeTicks);
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + String.format(Locale.ROOT, " distance=%s crossbow=%s charged=%s patrolling=%s"
                        + " raid=%s flags=none", distance != distance ? "-" : String.format(Locale.ROOT, "%.1f", distance),
                pillager.isHolding(Items.CROSSBOW),
                net.minecraft.world.item.CrossbowItem.isCharged(pillager.getMainHandItem()), pillager.isPatrolling(),
                pillager.getCurrentRaid() != null);
    }
}
