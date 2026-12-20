package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.GuardLogic;
import io.github.codingjona.jonacraft.wildlife.TacticsLogic;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.Vec3;

/**
 * Spider wall approach (exactly {@code minecraft:spider}; cave spiders are left vanilla on purpose: in narrow
 * caves a poisonous ceiling ambush would be hard to read). When it has a target and a tall wall stands close
 * to the target, the spider walks TO_WALL, CLIMBs (it simply keeps pressing into the wall, which is how
 * vanilla spiders climb) until it is above the target's eye line, LURKs there briefly while the target is not
 * looking at it, then POUNCEs with the vanilla leap impulse and hands over to the vanilla attack goal. No wall,
 * no path, too long on the wall: vanilla. Targeting, daylight neutrality, damage and the leap strength stay
 * vanilla. The move control is not replaced.
 */
final class SpiderGoal extends MonsterGoal {
    static final int PRIORITY = 3;
    private static final double SEARCH_MIN = 3.0;
    private static final double SEARCH_MAX = 16.0;
    private static final int COOLDOWN_TICKS = 100;
    private static final int REPATH_TICKS = 20;

    private enum Mode { VANILLA, TO_WALL, CLIMB, LURK }

    private final Spider spider;
    private Mode mode = Mode.VANILLA;
    private BlockPos wallCell;
    private BlockPos wallBlock;
    private long wallStart;
    private long lurkStart = Long.MIN_VALUE;
    private long cooldownUntil;
    private long nextPath;
    private String last = "-";
    private long pounces;
    private long walls;

    SpiderGoal(Spider spider) {
        super(spider, null);
        this.spider = spider;
    }

    @Override protected boolean engaged() { return mode != Mode.VANILLA; }
    @Override protected String mode() { return mode.name(); }

    @Override
    protected void think(long now) {
        LivingEntity target = spider.getTarget();
        if (target == null || !target.isAlive() || !WildlifeRuntime.spiderTactics() || starved()) {
            mode = Mode.VANILLA;
            return;
        }
        double dx = target.getX() - spider.getX(), dz = target.getZ() - spider.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        switch (mode) {
            case VANILLA -> {
                if (now < cooldownUntil || !spider.onGround() || horizontal < SEARCH_MIN || horizontal > SEARCH_MAX) return;
                cooldownUntil = now + COOLDOWN_TICKS / 2;
                if (findWall(target)) {
                    mode = Mode.TO_WALL;
                    wallStart = now;
                    nextPath = now;
                    walls++;
                    last = "wall " + wallCell.toShortString();
                } else {
                    last = "no wall";
                }
            }
            case TO_WALL -> {
                double wx = wallCell.getX() + 0.5 - spider.getX(), wz = wallCell.getZ() + 0.5 - spider.getZ();
                if (now - wallStart > TacticsLogic.WALL_MAX_TICKS) {
                    giveUp(now, "to-wall timeout");
                } else if (wx * wx + wz * wz < 2.25 || (spider.isClimbing() && wx * wx + wz * wz < 4.0)) {
                    mode = Mode.CLIMB;
                    lurkStart = Long.MIN_VALUE;
                }
            }
            case CLIMB, LURK -> {
                double above = spider.getY() - target.getEyeY();
                boolean looking = TacticsLogic.looking(TacticsLogic.relativeBearing(target.getX(), target.getZ(),
                        target.getYHeadRot(), spider.getX(), spider.getZ())) && target.hasLineOfSight(spider);
                int lurk = lurkStart == Long.MIN_VALUE ? 0 : (int) (now - lurkStart);
                switch (TacticsLogic.spider(above, horizontal, looking, lurk, (int) (now - wallStart))) {
                    case CLIMB -> mode = Mode.CLIMB;
                    case LURK -> {
                        if (lurkStart == Long.MIN_VALUE) lurkStart = now;
                        mode = Mode.LURK;
                    }
                    case POUNCE -> pounce(target, now, looking);
                    case GIVE_UP -> giveUp(now, "climb gave up");
                }
            }
        }
    }

    /**
     * A stumble, stun or knockdown ends the wall approach: the climb timers are stale after the pause, and a lurk
     * that had run its 20 ticks would pounce on the very tick the spider gets up. It starts over after a cooldown.
     */
    @Override
    protected void resumed(long now) {
        if (!GuardLogic.dropOnResume(WildlifeRuntime.spiderTactics(), mode != Mode.VANILLA)) return;
        mode = Mode.VANILLA;
        lurkStart = Long.MIN_VALUE;
        cooldownUntil = now + COOLDOWN_TICKS;
        last = "paused: approach dropped";
    }

    private void giveUp(long now, String why) {
        mode = Mode.VANILLA;
        cooldownUntil = now + COOLDOWN_TICKS;
        last = why;
    }

    // The vanilla LeapAtTargetGoal impulse (0.4 towards the target, 0.4 up), from the wall instead of the floor.
    private void pounce(LivingEntity target, long now, boolean looking) {
        Vec3 motion = spider.getDeltaMovement();
        double[] h = TacticsLogic.leap(target.getX() - spider.getX(), target.getZ() - spider.getZ(), motion.x, motion.z);
        spider.setDeltaMovement(h[0], 0.4, h[1]);
        pounces++;
        last = looking ? "pounce (seen)" : "pounce (unseen)";
        mode = Mode.VANILLA;
        cooldownUntil = now + COOLDOWN_TICKS;
    }

    // Bounded: WALL_SAMPLES cells round the target, four sides each, three blocks of wall height.
    private boolean findWall(LivingEntity target) {
        long seed = AdapterMath.seed(spider.getUUID());
        double best = Double.MAX_VALUE;
        wallCell = null;
        BlockPos base = target.blockPosition();
        for (int i = 0; i < TacticsLogic.WALL_SAMPLES; i++) {
            double[] o = TacticsLogic.wallOffset(i + (int) Math.floorMod(seed, 8L));
            BlockPos cell = BlockPos.containing(target.getX() + o[0], base.getY(), target.getZ() + o[1]);
            if (!spider.level().isLoaded(cell)) continue;
            if (spider.level().getBlockState(cell).blocksMotion()) {
                // The sample hit the wall itself: stand one block nearer the target, at its foot.
                double ox = target.getX() - (cell.getX() + 0.5), oz = target.getZ() - (cell.getZ() + 0.5);
                cell = Math.abs(ox) >= Math.abs(oz) ? cell.offset(ox > 0 ? 1 : -1, 0, 0) : cell.offset(0, 0, oz > 0 ? 1 : -1);
                if (!spider.level().isLoaded(cell) || spider.level().getBlockState(cell).blocksMotion()) continue;
            }
            if (!spider.level().getBlockState(cell.below()).blocksMotion()) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos wall = cell.relative(d);
                if (!spider.level().isLoaded(wall)) continue;
                boolean tall = true;
                for (int dy = 0; dy < 4 && tall; dy++) tall = spider.level().getBlockState(wall.above(dy)).blocksMotion();
                if (!tall) continue;
                double distance = spider.distanceToSqr(Vec3.atBottomCenterOf(cell));
                if (distance < best) {
                    best = distance;
                    wallCell = cell;
                    wallBlock = wall;
                }
            }
        }
        return wallCell != null;
    }

    @Override
    protected void act(long now) {
        LivingEntity target = spider.getTarget();
        if (target != null) spider.getLookControl().setLookAt(target, 30f, 30f);
        switch (mode) {
            case TO_WALL -> {
                if (now >= nextPath && walkTo(Vec3.atBottomCenterOf(wallCell), 1.0, false, now)) nextPath = now + REPATH_TICKS;
            }
            case CLIMB -> {
                // Pressing into the wall at the current height is what makes a vanilla spider climb.
                spider.getNavigation().stop();
                spider.getMoveControl().setWantedPosition(wallBlock.getX() + 0.5, spider.getY(), wallBlock.getZ() + 0.5, 1.0);
            }
            case LURK -> {
                // Hold on: press gently only when sliding below the lurk height.
                spider.getNavigation().stop();
                if (target != null && spider.getY() - target.getEyeY() < TacticsLogic.LURK_HEIGHT + 0.5) {
                    spider.getMoveControl().setWantedPosition(wallBlock.getX() + 0.5, spider.getY(), wallBlock.getZ() + 0.5, 0.5);
                } else {
                    spider.getMoveControl().setWantedPosition(spider.getX(), spider.getY(), spider.getZ(), 0.0);
                }
            }
            default -> { }
        }
    }

    @Override
    protected String tacticSummary() {
        LivingEntity target = spider.getTarget();
        return String.format(Locale.ROOT, "climbing=%s aboveEye=%s walls=%d pounces=%d last=%s", spider.isClimbing(),
                target == null ? "-" : String.format(Locale.ROOT, "%.1f", spider.getY() - target.getEyeY()), walls,
                pounces, last);
    }

    @Override
    protected String detail(long now) {
        return tacticSummary() + " wallCell=" + (wallCell == null ? "-" : wallCell.toShortString())
                + " cooldownLeft=" + Math.max(0, cooldownUntil - now);
    }
}
