package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.AnimalMind;
import io.github.codingjona.jonacraft.wildlife.Needs;
import io.github.codingjona.jonacraft.wildlife.SpeciesProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Original neutral herd animal. All behaviour is in {@link DeerGoal} (needs/utility decisions, idle life, herd
 * movement); this class holds identity, the synced pose and the persisted needs. No breeding in this prototype.
 */
public class DeerEntity extends Animal {
    /** Body posture shown by the client model. */
    public enum Posture { STAND, GRAZE, DRINK, LIE, ALERT, FLEE }

    private static final EntityDataAccessor<Byte> DATA_POSTURE =
            SynchedEntityData.defineId(DeerEntity.class, EntityDataSerializers.BYTE);
    private static final Posture[] POSTURES = Posture.values();
    /** Share of adults with antlers, in percent. */
    private static final int ANTLER_SHARE = 40;

    private final SmoothMoveControl control;
    private AnimalMind mind;
    private Needs savedNeeds;
    private DeerGoal goal;
    private Vec3 startlePos;
    private long startleUntil = Long.MIN_VALUE;
    // Client-side pose blends (0..1) so posture changes ease instead of snapping.
    private float headDown, headDownO, alert, alertO, lying, lyingO;

    public DeerEntity(EntityType<? extends DeerEntity> type, Level level) {
        super(type, level);
        this.control = new SmoothMoveControl(this);
        this.control.setSmooth(true);
        this.moveControl = control;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 12.0)
                .add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    @Override
    protected void registerGoals() {
        goal = new DeerGoal(this);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.8));
        goalSelector.addGoal(2, goal);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_POSTURE, (byte) 0);
    }

    public Posture posture() { return POSTURES[Mth.clamp(entityData.get(DATA_POSTURE), 0, POSTURES.length - 1)]; }
    void setPosture(Posture posture) { entityData.set(DATA_POSTURE, (byte) posture.ordinal()); }
    /** Deterministic per individual, identical on both sides. */
    public boolean hasAntlers() { return Math.floorMod(AdapterMath.seed(getUUID()) >>> 9, 100L) < ANTLER_SHARE; }
    SmoothMoveControl control() { return control; }
    DeerGoal goal() { return goal; }

    // Created lazily: the UUID and the saved needs are only final after the entity data was read.
    AnimalMind mind() {
        if (mind == null) {
            mind = new AnimalMind(SpeciesProfile.deer(), AdapterMath.personalityFor(getUUID()),
                    savedNeeds != null ? savedNeeds : AdapterMath.initialNeeds(getUUID()));
        }
        return mind;
    }

    /** Debug/test hook: makes this deer perceive a full threat at a position for a few seconds. */
    void startle(Vec3 where, long now) {
        startlePos = where;
        startleUntil = now + 60;
    }

    Vec3 startlePos(long now) { return now < startleUntil ? startlePos : null; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            Posture posture = posture();
            headDownO = headDown;
            alertO = alert;
            lyingO = lying;
            headDown = approach(headDown, posture == Posture.GRAZE || posture == Posture.DRINK);
            alert = approach(alert, posture == Posture.ALERT || posture == Posture.FLEE);
            lying = approach(lying, posture == Posture.LIE);
        }
    }

    private static float approach(float value, boolean on) {
        return Mth.clamp(value + (on ? 0.12f : -0.12f), 0f, 1f);
    }

    public float headDown(float partial) { return Mth.lerp(partial, headDownO, headDown); }
    public float alert(float partial) { return Mth.lerp(partial, alertO, alert); }
    public float lying(float partial) { return Mth.lerp(partial, lyingO, lying); }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        Needs needs = mind == null ? savedNeeds : mind.needs();
        if (needs != null) {
            tag.putFloat("Hunger", needs.hunger());
            tag.putFloat("Thirst", needs.thirst());
            tag.putFloat("Fatigue", needs.fatigue());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Hunger") || tag.contains("Thirst") || tag.contains("Fatigue")) {
            // Needs sanitises out-of-range and NaN values.
            savedNeeds = new Needs(tag.getFloat("Hunger"), tag.getFloat("Thirst"), tag.getFloat("Fatigue"), 0f);
            mind = null;
        }
    }

    @Override public boolean isFood(ItemStack stack) { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) { return null; }
}
