package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.BirdLogic;
import io.github.codingjona.jonacraft.wildlife.BirdLogic.PerchKind;
import io.github.codingjona.jonacraft.wildlife.BirdLogic.State;
import io.github.codingjona.jonacraft.wildlife.Locomotion;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Small perching bird shared by all bird species. The server runs a tiny state machine ({@link BirdLogic});
 * the state is synced for the client pose only. Perches are found with a fixed number of heightmap samples
 * around a home position in loaded chunks, so a bird never scans a volume and never leaves its home region.
 */
public class BirdEntity extends PathfinderMob {
    private static final EntityDataAccessor<Byte> DATA_STATE =
            SynchedEntityData.defineId(BirdEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_CLINGING =
            SynchedEntityData.defineId(BirdEntity.class, EntityDataSerializers.BOOLEAN);
    private static final State[] STATES = State.values();
    private static final int DECISION_INTERVAL = 10;
    private static final int SAMPLES = 12;
    private static final int ENTRY_REACH = 6;
    private static final int EXIT_TICKS = 80;
    private static final int CLING_SAMPLES = 48;
    private static final int KNOWN_TRUNKS = 3;
    private static final int OWL_HEAD_TURN = 135;
    private static final float GROUND_WALK_SPEED = 0.36f;
    private static final int VERTICAL_LEASH = 20;
    private static final int CULL_INTERVAL = 600;
    private static final double FLY_SPEED = 1.0;
    private static final double FLEE_SPEED = 1.6;

    /**
     * A chosen landing place: the supporting block, where to stand, the trunk side when clinging, and for a
     * place under the canopy the open column next to it through which the bird drops in and leaves again.
     */
    private record Perch(BlockPos block, Vec3 landing, PerchKind kind, Direction side, int height, Vec3 entry,
                         boolean canopy) {}

    private static final int LEG_SAMPLES = 14;
    private static final int COLUMN_LIMIT = 14;
    private static final int STUCK_STEPS = 4;
    private static final int LOW_FAILURES = 2;
    private static final double GLANCE_DISTANCE = 8.0;
    private static final long GLANCE_WINDOW = 60;
    private static final String[] ROUTE_NAMES = {"canopy", "direct", "side+2.5", "side-2.5", "side+5", "side-5"};

    private final BirdKind kind;
    private final BirdLogic.Profile profile;
    private BlockPos home;
    private boolean wild;
    private Perch perch;
    private BlockPos lastPerchBlock;
    private Perch lastPerch;
    private Vec3 exitVia;
    private long exitUntil;
    private boolean enteredGap;
    private Vec3 flightTarget;
    private Vec3 flightAim;
    private double flightSpeed = FLY_SPEED;
    private long stateUntil;
    private long perchUntil;
    private long nextCall = Long.MIN_VALUE;
    private long nextDecision = Long.MIN_VALUE;
    private long searchRound;
    private long perchCount;
    private long callCount;
    private boolean lastAwake = true;
    // Trunks this bird has clung to before; transient, re-checked on every use.
    private final BlockPos[] knownTrunks = new BlockPos[KNOWN_TRUNKS];
    private int trunkSlot;
    private boolean fallbackPerch;
    private long groundCount;
    private long strollCount;
    private Player watched;
    private boolean foraging;
    // Client side only: the synced state as last shown and when it changed, for take-off and landing poses.
    private State shownState = State.FLYING;
    private State shownPrevious = State.FLYING;
    private int shownSince = -1000;
    // Low-flight bookkeeping; the arrays are reused so a route costs no allocation.
    private final int[] freeRise = new int[LEG_SAMPLES];
    private final boolean[] sideClear = new boolean[BirdLogic.SIDE_OFFSETS.length];
    private int lastRoute = BirdLogic.ROUTE_OVER_CANOPY;
    private double lastCruise = Double.NaN;
    private boolean routeBlocked;
    private int stuckSteps;
    private int lowFailures;

    public BirdEntity(EntityType<? extends BirdEntity> type, Level level, BirdKind kind) {
        super(type, level);
        this.kind = kind;
        this.profile = kind.profile();
        this.moveControl = new BirdMoveControl(this);
    }

    public static AttributeSupplier.Builder createAttributes(BirdKind kind) {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, kind.health())
                .add(Attributes.FLYING_SPEED, 0.45)
                .add(Attributes.MOVEMENT_SPEED, 0.2);
    }

    public BirdKind kind() { return kind; }
    public State birdState() { return STATES[Mth.clamp(entityData.get(DATA_STATE), 0, STATES.length - 1)]; }
    public boolean isClinging() { return entityData.get(DATA_CLINGING); }
    /** Client: the state shown before the current one. */
    public State previousShownState() { return shownPrevious == null ? State.FLYING : shownPrevious; }
    /** Client: ticks (with partial tick) since the synced state last changed. */
    public float ticksInShownState(float partialTick) { return tickCount - shownSince + partialTick; }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        // Called from the LivingEntity constructor too, before this class's fields exist.
        if (DATA_STATE.equals(key) && shownState != null && level().isClientSide) {
            State now = birdState();
            if (now != shownState) {
                shownPrevious = shownState;
                shownState = now;
                shownSince = tickCount;
            }
        }
    }
    /** Texture variant, stable per individual and identical on both sides. */
    public int variant() { return (int) Math.floorMod(AdapterMath.seed(getUUID()), (long) kind.variants()); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STATE, (byte) State.FLYING.ordinal());
        builder.define(DATA_CLINGING, false);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
        navigation.setCanOpenDoors(false);
        navigation.setCanFloat(true);
        navigation.setCanPassDoors(true);
        return navigation;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        MobSpawnType spawnType, SpawnGroupData groupData) {
        home = blockPosition();
        wild = spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION;
        return super.finalizeSpawn(level, difficulty, spawnType, groupData);
    }

    // Birds are few, bounded and tied to a home region: they persist like passive animals.
    @Override public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }
    @Override public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }
    @Override protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) { }
    @Override public boolean isPushable() { return !isClinging(); }

    // An owl turns its head far round instead of shuffling on its perch.
    @Override public int getMaxHeadYRot() { return profile != null && profile.nocturnal() ? OWL_HEAD_TURN : 75; }

    // Called from the Mob constructor, before this class's fields exist: the control reads them lazily.
    @Override protected BodyRotationControl createBodyControl() { return new BirdBodyControl(this); }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home != null) {
            tag.putInt("HomeX", home.getX());
            tag.putInt("HomeY", home.getY());
            tag.putInt("HomeZ", home.getZ());
        }
        tag.putBoolean("Wild", wild);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("HomeX") && tag.contains("HomeY") && tag.contains("HomeZ")) {
            home = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        }
        wild = tag.getBoolean("Wild");
        // Perch and clinging are transient: a saved NoGravity from a cling or a flight leg must not survive,
        // or the bird would hover. The move control sets it again whenever the bird really flies.
        setNoGravity(false);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        long now = level().getGameTime();
        if (home == null || home.distSqr(blockPosition()) > 96 * 96) home = blockPosition();
        if (nextDecision == Long.MIN_VALUE) {
            nextDecision = AdapterMath.firstDecisionTick(now, getId(), DECISION_INTERVAL);
            nextCall = now + BirdLogic.callDelay(profile, AdapterMath.seed(getUUID()), callCount) / 2;
        }
        State state = birdState();
        if (AdapterMath.decisionDue(now, nextDecision, DECISION_INTERVAL)) {
            nextDecision = now + DECISION_INTERVAL;
            state = decide(now, state);
        }
        if ((state == State.FLYING || state == State.FLEEING || state == State.GROUND) && flightTarget != null) {
            if (flightAim == null || (now + getId()) % 5 == 0) flightAim = route(flightTarget, state);
            getMoveControl().setWantedPosition(flightAim.x, flightAim.y, flightAim.z, flightSpeed);
        }
        if (watched != null) {
            if (watched.isAlive() && (state == State.PERCHED || state == State.SINGING || state == State.GROUND)) {
                getLookControl().setLookAt(watched, 20f, 40f);
            } else {
                watched = null;
            }
        }
        if (wild && (tickCount + getId()) % CULL_INTERVAL == 0) cullSurplus();
    }

    private State decide(long now, State state) {
        if (perch != null && state != State.FLYING && !perchStillValid()) {
            perch = null;
            release();
        }
        boolean awake = BirdLogic.awake(profile, level().getDayTime(), level().isRaining());
        lastAwake = awake;
        Player player = level().getNearestPlayer(this, profile.fleeDistance() + 1.0);
        boolean threatened = hurtTime > 0 || (player != null && !player.isSpectator() && player.isAlive()
                && BirdLogic.fleeTriggered(profile, distanceTo(player), player.isShiftKeyDown(), state));
        if (profile.nocturnal()) {
            Player near = level().getNearestPlayer(this, BirdLogic.WATCH_DISTANCE);
            watched = near != null && !near.isSpectator()
                    && BirdLogic.watches(profile, state, distanceTo(near), awake) ? near : null;
        } else if (!profile.clings()) {
            // Day birds glance at a nearby player now and then (synced head rotation, the same for every viewer).
            Player near = level().getNearestPlayer(this, GLANCE_DISTANCE);
            watched = near != null && !near.isSpectator() && awake
                    && (state == State.PERCHED || state == State.GROUND)
                    && BirdLogic.roll(AdapterMath.seed(getUUID()), now / GLANCE_WINDOW) < 0.5f ? near : null;
        }
        if (state == State.FLYING && perch != null && perch.side() == null && !profile.clings()) {
            // A low route that found no way, or a bird pressing against leaves or a trunk, gives the target up.
            stuckSteps = horizontalCollision || insideLeaves() ? stuckSteps + 1 : 0;
            if (routeBlocked || stuckSteps >= STUCK_STEPS) abandonTarget(now);
        }
        if (state == State.FLYING && now >= stateUntil) searchPerch(now, awake);
        boolean arrived = switch (state) {
            case FLYING -> perch != null && near(perch.landing(), 0.8, 1.0);
            case FLEEING -> flightTarget == null || near(flightTarget, 1.5, 1.5);
            default -> false;
        };
        boolean timer = switch (state) {
            case PERCHED -> now >= perchUntil;
            // A bird that walked into water takes off at once.
            case GROUND -> now >= perchUntil || isInWater();
            case ROOSTING -> false;
            default -> now >= stateUntil;
        };
        boolean grounded = perch != null && perch.kind() == PerchKind.GROUND;
        State next = BirdLogic.next(profile, state, new BirdLogic.Facts(awake, threatened, arrived, timer,
                perch != null, now >= nextCall && (!profile.clings() || isClinging()), grounded));
        if (state == State.GROUND && next == State.GROUND && now >= stateUntil) stroll(now);
        // A bird still pressed by a player after its escape leg picks a fresh leg instead of hovering.
        if (next != state || (next == State.FLEEING && (arrived || timer))) enter(next, state, now, player);
        return next;
    }

    private void enter(State next, State previous, long now, Player threat) {
        switch (next) {
            case FLEEING -> {
                release();
                leavePerch(now);
                Vec3 away = threat == null ? Vec3.ZERO : position().subtract(threat.position()).multiply(1, 0, 1);
                if (away.lengthSqr() < 1.0e-4) {
                    float angle = BirdLogic.roll(AdapterMath.seed(getUUID()), now) * Mth.TWO_PI;
                    away = new Vec3(Mth.cos(angle), 0, Mth.sin(angle));
                }
                Vec3 target = position().add(away.normalize().scale(8.0)).add(0, 5.0, 0);
                flyTo(leash(target), FLEE_SPEED);
                stateUntil = now + BirdLogic.FLEE_TICKS;
            }
            case FLYING -> {
                release();
                leavePerch(now);
                stateUntil = now;
            }
            case PERCHED, ROOSTING, GROUND -> {
                if (previous == State.FLYING) {
                    land();
                    lowFailures = 0;
                    long seed = AdapterMath.seed(getUUID());
                    if (JonaCraftWildlife.debugEnabled()) logLanding(next);
                    perchUntil = now + (next == State.GROUND ? (foraging ? BirdLogic.forageDuration(seed, ++groundCount)
                            : BirdLogic.groundDuration(seed, ++groundCount))
                            : fallbackPerch ? BirdLogic.fallbackPerchDuration(profile)
                            : BirdLogic.perchDuration(profile, seed, perchCount));
                    stateUntil = now + 40;
                    // A fresh perch gets a call fairly soon, but never instantly.
                    nextCall = Math.max(nextCall, now + 30);
                }
            }
            case SINGING, DRUMMING -> {
                call(next == State.DRUMMING);
                stateUntil = now + profile.callPoseTicks();
                nextCall = now + BirdLogic.nextCallDelay(profile, AdapterMath.seed(getUUID()), ++callCount);
            }
        }
        entityData.set(DATA_STATE, (byte) next.ordinal());
    }

    private void call(boolean drumming) {
        level().playSound(null, getX(), getEyeY(), getZ(), kind.voice(), SoundSource.NEUTRAL, kind.voiceVolume(),
                0.95f + 0.1f * BirdLogic.roll(AdapterMath.seed(getUUID()), callCount));
        if (drumming && perch != null && perch.side() != null && level() instanceof ServerLevel server) {
            BlockState bark = level().getBlockState(perch.block());
            Vec3 face = Vec3.atCenterOf(perch.block()).add(perch.side().getStepX() * 0.55,
                    getEyeY() - perch.block().getY() - 0.5, perch.side().getStepZ() * 0.55);
            server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, bark), face.x, face.y, face.z,
                    4, 0.05, 0.05, 0.05, 0.02);
        }
    }

    private void leavePerch(long now) {
        if (perch == null) return;
        lastPerchBlock = perch.block();
        lastPerch = perch;
        exitVia = perch.entry();
        exitUntil = now + EXIT_TICKS;
        perch = null;
    }

    private void land() {
        flightTarget = null;
        flightAim = null;
        setDeltaMovement(Vec3.ZERO);
        if (perch == null) return;
        Vec3 spot = perch.landing();
        if (perch.side() != null) {
            float yaw = perch.side().getOpposite().toYRot();
            moveTo(spot.x, spot.y, spot.z, yaw, 0f);
            setYBodyRot(yaw);
            setYHeadRot(yaw);
            setNoGravity(true);
            entityData.set(DATA_CLINGING, true);
        } else if (near(spot, 0.8, 1.0)) {
            // Settle on the middle of the block's top instead of hanging over its edge (or sliding off it).
            setPos(spot.x, spot.y, spot.z);
        }
    }

    private void release() {
        if (isClinging()) {
            entityData.set(DATA_CLINGING, false);
            setNoGravity(false);
        }
    }

    private void stroll(long now) {
        long seed = AdapterMath.seed(getUUID());
        int dx = AdapterMath.sampleOffset(seed, now, 0, 3), dz = AdapterMath.sampleOffset(seed, now, 1, 3);
        BlockPos column = blockPosition().offset(dx, 0, dz);
        if (!level().isLoaded(column)) return;
        int y = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        if (Math.abs(y - getBlockY()) > 1) return;
        flyTo(new Vec3(column.getX() + 0.5, y, column.getZ() + 0.5), 0.5);
        stateUntil = now + BirdLogic.strollDelay(seed, ++strollCount);
    }

    private void flyTo(Vec3 target, double speed) {
        flightTarget = target;
        flightSpeed = speed;
        flightAim = null;
        enteredGap = false;
        routeBlocked = false;
        stuckSteps = 0;
    }

    private void abandonTarget(long now) {
        if (perch != null) lastPerchBlock = perch.block();
        perch = null;
        flightTarget = null;
        flightAim = null;
        routeBlocked = false;
        stuckSteps = 0;
        lowFailures++;
        stateUntil = now;
    }

    private boolean insideLeaves() {
        return level().getBlockState(blockPosition()).is(BlockTags.LEAVES) || level().getBlockState(
                BlockPos.containing(getX(), getY() + getBbHeight() * 0.5, getZ())).is(BlockTags.LEAVES);
    }

    private void logLanding(State next) {
        int ground = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, getBlockX(), getBlockZ());
        int canopy = level().getHeight(Heightmap.Types.MOTION_BLOCKING, getBlockX(), getBlockZ());
        JonaCraftWildlife.logger().info(String.format(Locale.ROOT,
                "bird %s#%d landed state=%s perch=%s y=%.2f aboveGround=%.2f canopyTopAboveGround=%d route=%s cruiseAboveGround=%s inLeaves=%s",
                kind.path(), getId(), next, perch == null ? "-" : perch.kind() + (perch.canopy() ? "(canopy)" : ""),
                getY(), getY() - ground, canopy - ground, routeName(),
                Double.isNaN(lastCruise) ? "-" : String.format(Locale.ROOT, "%.2f", lastCruise - ground), insideLeaves()));
    }

    private String routeName() { return ROUTE_NAMES[lastRoute + 1]; }

    /**
     * Where to steer right now: up through open sky, across above the canopy, then down onto the target.
     * Trees are far too dense for a straight line, and a volume path search would be costly; this needs a
     * handful of heightmap reads (loaded columns only) and is recomputed four times a second.
     */
    private Vec3 route(Vec3 target, State state) {
        double dx = target.x - getX(), dz = target.z - getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        Locomotion.Gait gait = Locomotion.birdGait(horizontal, target.y - getY(), state == State.FLEEING);
        flightSpeed = state == State.GROUND ? Locomotion.Gait.HOP.speed() : gait.speed();
        if (state == State.GROUND) return target;
        if (exitVia != null) {
            // Leaving a place under the canopy: back out through the column the bird came in by.
            double ex = exitVia.x - getX(), ez = exitVia.z - getZ();
            if (ex * ex + ez * ez > 0.5 && level().getGameTime() < exitUntil) return exitVia;
            exitVia = null;
        }
        if (state == State.FLYING && perch != null && perch.entry() != null) {
            // Going to a place under the canopy: drop through its open column, then straight in below the leaves.
            if (!enteredGap && near(perch.entry(), 0.9, 1.5)) enteredGap = true;
            if (enteredGap) return target;
            target = perch.entry();
            dx = target.x - getX();
            dz = target.z - getZ();
            horizontal = Math.sqrt(dx * dx + dz * dz);
        }
        if (horizontal < 1.2) return target;
        if (state == State.FLYING && !profile.clings() && (perch == null || perch.side() == null)) {
            Vec3 low = lowRoute(target);
            if (low != null) return low;
            if (perch != null && !perch.canopy() && !openTo(BlockPos.containing(target))) {
                // Under the canopy and no low way in: never drop through the leaves; give the target up.
                routeBlocked = true;
                return position();
            }
        }
        lastRoute = BirdLogic.ROUTE_OVER_CANOPY;
        lastCruise = Double.NaN;
        double cruise = target.y;
        for (int i = 1; i <= 3; i++) {
            cruise = Math.max(cruise, canopyTop(getX() + dx * i / 4.0, getZ() + dz * i / 4.0));
        }
        cruise += 2.0;
        if (getY() >= cruise - 0.75) return new Vec3(target.x, cruise, target.z);
        if (canopyTop(getX(), getZ()) <= getY() + 0.6) return new Vec3(getX(), cruise + 0.5, getZ());
        // Under cover: slip out sideways through the nearest sampled gap, then climb.
        long seed = AdapterMath.seed(getUUID());
        for (int i = 0; i < 8; i++) {
            int x = getBlockX() + AdapterMath.sampleOffset(seed, searchRound, 100 + i * 2, 5);
            int z = getBlockZ() + AdapterMath.sampleOffset(seed, searchRound, 101 + i * 2, 5);
            if (canopyTop(x + 0.5, z + 0.5) <= getY() + 0.6) return new Vec3(x + 0.5, getY() + 0.3, z + 0.5);
        }
        return target;
    }

    /**
     * The low route: level flight at about the target's height (at least a little above the ground there),
     * rising at most {@link BirdLogic#MAX_RISE} blocks over whatever the sampled line crosses, first straight,
     * then through one of a few fixed side waypoints. The bird first climbs or drops in its own column to that
     * height, so it never cuts diagonally through foliage. Null when no low way exists from here. Each line
     * costs at most {@code 2 * LEG_SAMPLES * (MAX_RISE + 1)} block reads, in loaded columns only.
     */
    private Vec3 lowRoute(Vec3 target) {
        BlockPos targetColumn = BlockPos.containing(target);
        double ground = perch != null ? perch.landing().y - perch.height()
                : level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, targetColumn.getX(), targetColumn.getZ());
        double base = BirdLogic.cruiseBase(target.y, ground);
        double cruise = legCruise(getX(), getZ(), target.x, target.z, base);
        double wx = target.x, wz = target.z;
        int choice;
        if (!Double.isNaN(cruise)) {
            choice = BirdLogic.ROUTE_DIRECT;
        } else {
            double dx = target.x - getX(), dz = target.z - getZ();
            double length = Math.max(1.0e-3, Math.sqrt(dx * dx + dz * dz));
            double px = -dz / length, pz = dx / length;
            double mx = getX() + dx * 0.5, mz = getZ() + dz * 0.5;
            for (int i = 0; i < sideClear.length; i++) sideClear[i] = false;
            for (int i = 0; i < sideClear.length; i++) {
                double off = BirdLogic.SIDE_OFFSETS[i];
                double sx = mx + px * off, sz = mz + pz * off;
                double first = legCruise(getX(), getZ(), sx, sz, base);
                double second = Double.isNaN(first) ? Double.NaN : legCruise(sx, sz, target.x, target.z, base);
                if (Double.isNaN(second)) continue;
                sideClear[i] = true;
                cruise = Math.max(first, second);
                break;
            }
            choice = BirdLogic.chooseRoute(false, sideClear);
            if (choice == BirdLogic.ROUTE_OVER_CANOPY) return null;
            wx = mx + px * BirdLogic.SIDE_OFFSETS[choice - 1];
            wz = mz + pz * BirdLogic.SIDE_OFFSETS[choice - 1];
        }
        // Both ends need a free column between their own height and the cruise height.
        if (!columnFree(targetColumn.getX(), targetColumn.getZ(), target.y, cruise)) return null;
        lastRoute = choice;
        lastCruise = cruise;
        if (Math.abs(getY() - cruise) > 0.6) {
            if (!columnFree(getBlockX(), getBlockZ(), getY(), cruise)) return null;
            return new Vec3(getX(), cruise, getZ());
        }
        return new Vec3(wx, cruise, wz);
    }

    /**
     * Cruise height for a straight leg at {@code base}, raised by the smallest step that clears every sample
     * point between the ends (the ends themselves are checked as columns); NaN when blocked or unloaded.
     */
    private double legCruise(double ax, double az, double bx, double bz, double base) {
        double dx = bx - ax, dz = bz - az;
        int n = Mth.clamp(Mth.ceil(Math.sqrt(dx * dx + dz * dz)), 1, LEG_SAMPLES);
        int count = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 1; i < n; i++) {
            int x = Mth.floor(ax + dx * i / n), z = Mth.floor(az + dz * i / n);
            int rise = -1;
            for (int r = 0; r <= BirdLogic.MAX_RISE; r++) {
                if (free(cursor.set(x, Mth.floor(base + r), z)) && free(cursor.set(x, Mth.floor(base + r + 0.7), z))) {
                    rise = r;
                    break;
                }
            }
            freeRise[count++] = rise;
            if (rise < 0) return Double.NaN;
        }
        int rise = BirdLogic.cruiseRise(freeRise, count);
        return rise < 0 ? Double.NaN : base + rise;
    }

    // Every block between two heights in a column is free of collision, fluid and leaves; short columns only.
    private boolean columnFree(int x, int z, double fromY, double toY) {
        int low = Mth.floor(Math.min(fromY, toY)), high = Mth.floor(Math.max(fromY, toY) + 0.7);
        if (high - low > COLUMN_LIMIT) return false;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = low; y <= high; y++) {
            if (!free(cursor.set(x, y, z))) return false;
        }
        return true;
    }

    private boolean free(BlockPos pos) {
        if (!level().isLoaded(pos)) return false;
        BlockState state = level().getBlockState(pos);
        return !state.is(BlockTags.LEAVES) && state.getFluidState().isEmpty()
                && state.getCollisionShape(level(), pos).isEmpty();
    }

    // Highest motion-blocking block (leaves included) of a loaded column; unloaded columns count as open.
    private double canopyTop(double x, double z) {
        BlockPos column = BlockPos.containing(x, getY(), z);
        if (!level().isLoaded(column)) return level().getMinBuildHeight();
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
    }

    private boolean near(Vec3 target, double horizontal, double vertical) {
        return AdapterMath.withinReach(getX() - target.x, getY() - target.y, getZ() - target.z, horizontal, vertical);
    }

    // Keeps a flight target inside the home region so a frightened bird circles back instead of leaving.
    private Vec3 leash(Vec3 target) {
        double limit = profile.homeRadius() + 6.0;
        double dx = target.x - (home.getX() + 0.5), dz = target.z - (home.getZ() + 0.5);
        double distance = Math.sqrt(dx * dx + dz * dz);
        double scale = distance > limit ? limit / distance : 1.0;
        double y = Mth.clamp(target.y, home.getY() - VERTICAL_LEASH, home.getY() + VERTICAL_LEASH);
        return new Vec3(home.getX() + 0.5 + dx * scale, y, home.getZ() + 0.5 + dz * scale);
    }

    private boolean perchStillValid() {
        BlockPos block = perch.block();
        if (!level().isLoaded(block)) return false;
        BlockState state = level().getBlockState(block);
        return switch (perch.kind()) {
            case LEAVES -> state.is(BlockTags.LEAVES);
            case LOG_TOP, LOG_SIDE -> state.is(BlockTags.LOGS);
            case GROUND -> state.blocksMotion();
            case POST -> !state.getCollisionShape(level(), block).isEmpty();
            default -> false;
        };
    }

    /** One bounded search round: a fixed number of heightmap samples around home, best score wins. */
    private void searchPerch(long now, boolean awake) {
        long seed = AdapterMath.seed(getUUID());
        foraging = !profile.clings() && BirdLogic.wantsForage(profile, seed, perchCount, awake);
        boolean ground = foraging || BirdLogic.wantsGround(profile, seed, perchCount, awake);
        // After repeated failed low approaches the bird falls back to the old canopy-top search once.
        boolean canopyOnly = lowFailures >= LOW_FAILURES;
        if (canopyOnly) lowFailures = 0;
        int fresh = profile.clings() ? CLING_SAMPLES : SAMPLES;
        int samples = profile.clings() ? fresh + KNOWN_TRUNKS : fresh;
        Perch[] found = new Perch[samples];
        float[] scores = new float[samples];
        searchRound++;
        fallbackPerch = false;
        for (int i = 0; i < samples; i++) {
            int x, z;
            scores[i] = -1f;
            if (i < fresh && profile.clings()) {
                // Trunks are single columns: sweep the home square systematically instead of sampling at random.
                int radius = profile.homeRadius(), side = 2 * radius + 1;
                int index = BirdLogic.sweepIndex(seed, searchRound, i, fresh, radius);
                x = home.getX() + index % side - radius;
                z = home.getZ() + index / side - radius;
            } else if (i < fresh) {
                x = home.getX() + AdapterMath.sampleOffset(seed, searchRound, i * 2, profile.homeRadius());
                z = home.getZ() + AdapterMath.sampleOffset(seed, searchRound, i * 2 + 1, profile.homeRadius());
            } else {
                // Trunks used before are offered again, so the bird commutes between a few known trees.
                BlockPos known = knownTrunks[i - fresh];
                if (known == null) continue;
                x = known.getX();
                z = known.getZ();
            }
            if (!level().isLoaded(new BlockPos(x, home.getY(), z))) continue;
            Perch candidate = profile.clings() ? trunkAt(x, z, seed + i)
                    : ground || canopyOnly ? topAt(x, z, ground) : lowAt(x, z);
            if (candidate == null && !profile.clings() && !ground && !canopyOnly) candidate = topAt(x, z, false);
            if (candidate == null || Math.abs(candidate.block().getY() - home.getY()) > VERTICAL_LEASH) continue;
            double dx = x - home.getX(), dz = z - home.getZ();
            found[i] = candidate;
            scores[i] = profile.clings() ? BirdLogic.perchScore(profile, candidate.kind(), candidate.height(),
                    Math.sqrt(dx * dx + dz * dz), candidate.block().equals(lastPerchBlock), ground)
                    : BirdLogic.perchScoreLow(profile, candidate.kind(), candidate.height(), Math.sqrt(dx * dx + dz * dz),
                    candidate.block().equals(lastPerchBlock), ground, candidate.canopy(), !awake);
        }
        int best = BirdLogic.selectPerch(scores, samples);
        Perch previous = lastPerch;
        if (best < 0 && profile.clings()) {
            // No trunk in this round: rest in the canopy like any other bird and try again after that perch.
            best = fallbackTop(seed, found, scores, false);
            fallbackPerch = best >= 0;
        } else if (best < 0 && !ground && profile.groundChance() > 0f) {
            // No tree in reach (open meadow): a bird that is at home on the ground settles there instead of
            // circling for a perch that does not exist.
            best = fallbackTop(seed, found, scores, true);
        }
        if (best < 0 && previous != null) {
            // Nothing new in this round: back to the place just left rather than hanging in the air.
            perch = previous;
            if (!perchStillValid()) perch = null;
            if (perch != null) {
                fallbackPerch = profile.clings() && perch.kind() != PerchKind.LOG_SIDE;
                stateUntil = now + BirdLogic.MAX_FLIGHT_TICKS;
                perchCount++;
                flyTo(perch.landing(), FLY_SPEED);
                return;
            }
        }
        if (best < 0) {
            // Still nothing (sparse trees, or a fresh load): a bird that stands on something suitable stays
            // there instead of beating its wings on the spot while it keeps looking.
            perch = standingPerch();
            if (perch != null) {
                fallbackPerch = profile.clings();
                stateUntil = now + BirdLogic.MAX_FLIGHT_TICKS;
                perchCount++;
                flyTo(perch.landing(), FLY_SPEED);
                return;
            }
        }
        stateUntil = now + (best < 0 ? 40 : BirdLogic.MAX_FLIGHT_TICKS);
        if (best < 0) return;
        perch = found[best];
        if (perch.kind() == PerchKind.LOG_SIDE) rememberTrunk(perch.block());
        perchCount++;
        flyTo(perch.landing(), FLY_SPEED);
    }

    // The block under the bird's feet as a perch, if it is foliage or a log (or ground for a ground bird).
    private Perch standingPerch() {
        if (!onGround()) return null;
        BlockPos below = BlockPos.containing(getX(), getY() - 0.2, getZ());
        BlockState state = level().getBlockState(below);
        PerchKind perchKind = state.is(BlockTags.LEAVES) ? PerchKind.LEAVES : state.is(BlockTags.LOGS) ? PerchKind.LOG_TOP
                : profile.groundChance() > 0f && state.blocksMotion() ? PerchKind.GROUND : PerchKind.NONE;
        if (perchKind == PerchKind.NONE) return null;
        return new Perch(below, new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5), perchKind, null, 1, null, false);
    }

    private void rememberTrunk(BlockPos log) {
        for (BlockPos known : knownTrunks) {
            if (known != null && known.getX() == log.getX() && known.getZ() == log.getZ()) return;
        }
        knownTrunks[trunkSlot] = log.immutable();
        trunkSlot = (trunkSlot + 1) % KNOWN_TRUNKS;
    }

    private int fallbackTop(long seed, Perch[] found, float[] scores, boolean ground) {
        BirdLogic.Profile plain = BirdLogic.Profile.songbird();
        for (int i = 0; i < SAMPLES; i++) {
            int x = home.getX() + AdapterMath.sampleOffset(seed, searchRound, i * 2, profile.homeRadius());
            int z = home.getZ() + AdapterMath.sampleOffset(seed, searchRound, i * 2 + 1, profile.homeRadius());
            scores[i] = -1f;
            found[i] = null;
            if (!level().isLoaded(new BlockPos(x, home.getY(), z))) continue;
            Perch candidate = topAt(x, z, ground);
            if (candidate == null || Math.abs(candidate.block().getY() - home.getY()) > VERTICAL_LEASH) continue;
            double dx = x - home.getX(), dz = z - home.getZ();
            found[i] = candidate;
            scores[i] = BirdLogic.perchScore(plain, candidate.kind(), candidate.height(),
                    Math.min(plain.homeRadius(), Math.sqrt(dx * dx + dz * dz)), false, ground);
        }
        return BirdLogic.selectPerch(scores, SAMPLES);
    }

    /**
     * The lowest usable perch of one column within the species' height band: a leaf block, log, fence, wall
     * or raised rock with free air above, found by a short upward probe from the ground (at most
     * {@link BirdLogic#LOW_PROBE} levels, two block reads each, plus six heightmap reads). A perch whose free
     * air is the open sky is flagged as a canopy top. Null when the column offers nothing below the probe limit.
     */
    private Perch lowAt(int x, int z) {
        int floor = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        int top = level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        int ground = Math.min(floor, lowestNeighbourFloor(x, z));
        BirdLogic.Band band = BirdLogic.band(profile);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Perch best = null;
        int limit = Math.min(top, ground + BirdLogic.LOW_PROBE);
        for (int y = Math.max(floor - 1, ground); y < limit; y++) {
            BlockState state = level().getBlockState(cursor.set(x, y, z));
            PerchKind perchKind = state.is(BlockTags.LEAVES) ? PerchKind.LEAVES
                    : state.is(BlockTags.LOGS) ? PerchKind.LOG_TOP
                    : state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) ? PerchKind.POST
                    : y == floor - 1 && floor > ground && state.blocksMotion() ? PerchKind.POST : PerchKind.NONE;
            if (perchKind == PerchKind.NONE) continue;
            var shape = state.getCollisionShape(level(), cursor);
            double surface = y + (shape.isEmpty() ? 1.0 : shape.max(Direction.Axis.Y));
            if (!free(cursor.set(x, Mth.floor(surface), z)) || !free(cursor.set(x, Mth.floor(surface + 0.7), z))) continue;
            int height = Mth.floor(surface) - ground;
            if (height < 1) continue;
            Perch candidate = new Perch(new BlockPos(x, y, z), new Vec3(x + 0.5, surface, z + 0.5), perchKind, null,
                    height, null, Mth.floor(surface) >= top);
            if (band.contains(height)) return candidate;
            if (best == null || band.miss(height) < band.miss(best.height())) best = candidate;
        }
        return best;
    }

    // Canopy top (or bare ground when asked) of one column: two heightmap reads and one block read.
    private Perch topAt(int x, int z, boolean ground) {
        int floor = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (ground) {
            BlockPos below = new BlockPos(x, floor - 1, z);
            BlockState state = level().getBlockState(below);
            if (!state.blocksMotion() || !level().getFluidState(below.above()).isEmpty()) return null;
            return new Perch(below, new Vec3(x + 0.5, floor, z + 0.5), PerchKind.GROUND, null, 0, null, false);
        }
        int top = level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockPos below = new BlockPos(x, top - 1, z);
        BlockState state = level().getBlockState(below);
        PerchKind perchKind = state.is(BlockTags.LEAVES) ? PerchKind.LEAVES
                : state.is(BlockTags.LOGS) ? PerchKind.LOG_TOP : PerchKind.NONE;
        if (perchKind == PerchKind.NONE) return null;
        int height = perchKind == PerchKind.LOG_TOP ? top - lowestNeighbourFloor(x, z) : Math.max(1, top - floor);
        return new Perch(below, new Vec3(x + 0.5, top, z + 0.5), perchKind, null, height, null, true);
    }

    // Exposed trunk side a few blocks up: five heightmap reads and at most six block reads.
    private Perch trunkAt(int x, int z, long salt) {
        int top = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (!level().getBlockState(new BlockPos(x, top - 1, z)).is(BlockTags.LOGS)) return null;
        int floor = lowestNeighbourFloor(x, z);
        int up = BirdLogic.clingHeight(top - floor, salt + searchRound);
        if (up < 0) return null;
        int y = floor + up;
        BlockPos log = new BlockPos(x, y, z);
        if (!level().getBlockState(log).is(BlockTags.LOGS)) return null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos free = log.relative(side);
            if (!level().isLoaded(free) || !level().getBlockState(free).isAir()) continue;
            double out = 0.5 + getBbWidth() * 0.5 + 0.02;
            Vec3 landing = new Vec3(x + 0.5 + side.getStepX() * out, y + 0.25, z + 0.5 + side.getStepZ() * out);
            Vec3 entry = entryFor(free, side, landing.y);
            if (entry == null) continue;
            return new Perch(log, landing, PerchKind.LOG_SIDE, side, y - floor, entry, false);
        }
        return null;
    }

    /**
     * The nearest column around a spot below the canopy that is open to the sky down to the spot's height and
     * has free air between itself and the spot: at most 54 heightmap reads, plus a short line of block reads
     * for each open column. Null when the spot cannot be reached from above within reach.
     */
    private Vec3 entryFor(BlockPos spot, Direction side, double y) {
        if (openTo(spot)) return new Vec3(spot.getX() + 0.5, y, spot.getZ() + 0.5);
        for (int r = 1; r <= ENTRY_REACH; r++) {
            for (int d = -1; d < 8; d++) {
                // The side the bird clings to first, then the eight compass directions.
                int sx = d < 0 ? side.getStepX() : COMPASS_X[d], sz = d < 0 ? side.getStepZ() : COMPASS_Z[d];
                BlockPos column = spot.offset(sx * r, 0, sz * r);
                if (!level().isLoaded(column) || !openTo(column) || !clearLine(spot, column)) continue;
                return new Vec3(column.getX() + 0.5, y, column.getZ() + 0.5);
            }
        }
        return null;
    }

    private static final int[] COMPASS_X = {1, 1, 0, -1, -1, -1, 0, 1};
    private static final int[] COMPASS_Z = {0, 1, 1, 1, 0, -1, -1, -1};

    private boolean openTo(BlockPos pos) {
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY();
    }

    private boolean clearLine(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i <= steps; i++) {
            cursor.set(from.getX() + Math.round(dx * i / (float) steps), from.getY(), from.getZ() + Math.round(dz * i / (float) steps));
            if (!level().getBlockState(cursor).isAir()) return false;
        }
        return true;
    }

    private int lowestNeighbourFloor(int x, int z) {
        int lowest = Integer.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int nx = x + side.getStepX(), nz = z + side.getStepZ();
            if (!level().isLoaded(new BlockPos(nx, home.getY(), nz))) continue;
            lowest = Math.min(lowest, level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nx, nz));
        }
        return lowest == Integer.MAX_VALUE ? level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : lowest;
    }

    /** Number of living birds of one species around a point; the query box is fixed and small. */
    static int countNear(Level level, BirdKind kind, Vec3 center) {
        double size = BirdLogic.POPULATION_RADIUS * 2.0;
        return level.getEntitiesOfClass(BirdEntity.class, AABB.ofSize(center, size, size, size),
                bird -> bird.kind == kind && bird.isAlive()).size();
    }

    // Local cap, conservative: per check at most the single highest-UUID wild bird of an over-full
    // neighbourhood removes itself, so overlapping neighbourhoods can never take more than the surplus at once.
    private void cullSurplus() {
        if (hasCustomName() || isLeashed() || isPassenger()) return;
        double size = BirdLogic.POPULATION_RADIUS * 2.0;
        if (isPersistenceRequired()) return;
        // Named, leashed or player-kept birds neither count nor go.
        List<BirdEntity> near = level().getEntitiesOfClass(BirdEntity.class,
                AABB.ofSize(position(), size, size, size), bird -> bird.kind == kind && bird.isAlive() && bird.wild
                        && !bird.hasCustomName() && !bird.isPersistenceRequired() && !bird.isLeashed());
        int rank = 0;
        for (BirdEntity other : near) {
            if (other != this && other.getUUID().compareTo(getUUID()) < 0) rank++;
        }
        if (BirdLogic.shouldCull(profile, near.size(), rank)) discard();
    }

    /** Debug lines for the inspect command. */
    String[] describe() {
        long now = level().getGameTime();
        int groundHere = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, getBlockX(), getBlockZ());
        int canopyHere = level().getHeight(Heightmap.Types.MOTION_BLOCKING, getBlockX(), getBlockZ());
        String perchText = perch == null ? "-" : perch.kind() + "@" + perch.block().toShortString()
                + (perch.side() == null ? "" : " side=" + perch.side().getName()) + " height=" + perch.height();
        return new String[] {
                String.format(Locale.ROOT, "kind=%s state=%s awake=%s clinging=%s noGravity=%s onGround=%s variant=%d wild=%s",
                        kind.path(), birdState(), lastAwake, isClinging(), isNoGravity(), onGround(), variant(), wild),
                String.format(Locale.ROOT, "perch=%s fallback=%s home=%s pos=%.2f,%.2f,%.2f", perchText, fallbackPerch,
                        home == null ? "-" : home.toShortString(), getX(), getY(), getZ()),
                String.format(Locale.ROOT, "knownTrunks=%d groundVisits=%d strolls=%d watching=%s headTurn=%.0f perchIn=%d",
                        knownTrunkCount(), groundCount, strollCount, watched != null,
                        Mth.wrapDegrees(getYHeadRot() - yBodyRot), Math.max(0, perchUntil - now)),
                String.format(Locale.ROOT, "aboveGround=%.2f canopyTopAboveGround=%d route=%s cruiseAboveGround=%s foraging=%s inLeaves=%s lowFailures=%d",
                        getY() - groundHere, canopyHere - groundHere, routeName(),
                        Double.isNaN(lastCruise) ? "-" : String.format(Locale.ROOT, "%.2f", lastCruise - groundHere),
                        foraging, insideLeaves(), lowFailures),
                String.format(Locale.ROOT, "calls=%d nextCallIn=%d perches=%d searchRounds=%d nearbySameKind=%d/%d flightSpeed=%.2f",
                        callCount, nextCall == Long.MIN_VALUE ? 0L : Math.max(0, nextCall - now), perchCount, searchRound,
                        countNear(level(), kind, position()), profile.localCap(), flightSpeed)
        };
    }

    private int knownTrunkCount() {
        int count = 0;
        for (BlockPos known : knownTrunks) if (known != null) count++;
        return count;
    }

    /** Vanilla body control, except that a perched owl keeps its body still and only turns its head. */
    private static final class BirdBodyControl extends BodyRotationControl {
        private final BirdEntity bird;

        BirdBodyControl(BirdEntity bird) {
            super(bird);
            this.bird = bird;
        }

        @Override
        public void clientTick() {
            State state = bird.profile == null ? State.FLYING : bird.birdState();
            if (bird.profile != null && bird.profile.nocturnal() && (state == State.PERCHED || state == State.SINGING)) {
                bird.yBodyRot = Mth.rotateIfNecessary(bird.yBodyRot, bird.yHeadRot, bird.getMaxHeadYRot());
                return;
            }
            super.clientTick();
        }
    }

    /**
     * Vanilla flying control, except that a clinging bird is held motionless against its trunk and a bird on
     * the ground walks under gravity instead of skimming.
     */
    private static final class BirdMoveControl extends FlyingMoveControl {
        private final BirdEntity bird;

        BirdMoveControl(BirdEntity bird) {
            super(bird, 20, false);
            this.bird = bird;
        }

        @Override
        public void tick() {
            if (bird.isClinging()) {
                // No leftover flight input: the bird must neither creep up nor slide down the trunk.
                operation = Operation.WAIT;
                bird.setNoGravity(true);
                bird.setXxa(0f);
                bird.setYya(0f);
                bird.setZza(0f);
                bird.setDeltaMovement(Vec3.ZERO);
                Perch hold = bird.perch;
                if (hold != null && hold.side() != null && bird.position().distanceToSqr(hold.landing()) > 1.0e-4) {
                    bird.setPos(hold.landing().x, hold.landing().y, hold.landing().z);
                }
                return;
            }
            if (bird.birdState() == State.GROUND) {
                walk();
                return;
            }
            super.tick();
        }

        private void walk() {
            bird.setNoGravity(false);
            bird.setYya(0f);
            if (operation != Operation.MOVE_TO) {
                bird.setZza(0f);
                return;
            }
            operation = Operation.WAIT;
            double dx = wantedX - bird.getX(), dz = wantedZ - bird.getZ();
            if (dx * dx + dz * dz < 0.09) {
                bird.setZza(0f);
                return;
            }
            float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
            bird.setYRot(rotlerp(bird.getYRot(), yaw, 30f));
            bird.setSpeed((float) (GROUND_WALK_SPEED * speedModifier));
            // A one-block rise is taken with a hop.
            if (bird.horizontalCollision && bird.onGround()) bird.getJumpControl().jump();
        }
    }
}
