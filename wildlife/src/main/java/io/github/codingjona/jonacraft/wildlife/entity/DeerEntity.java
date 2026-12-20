package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.AdapterMath;
import io.github.codingjona.jonacraft.wildlife.AnimalMind;
import io.github.codingjona.jonacraft.wildlife.DeerLogic;
import io.github.codingjona.jonacraft.wildlife.Needs;
import io.github.codingjona.jonacraft.wildlife.SpeciesProfile;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Original neutral herd animal. All behaviour is in {@link DeerGoal} (needs/utility decisions, idle life, herd
 * movement, calves keeping to their mother); this class holds identity, the synced pose and growth, the mother
 * link, breeding, natural calves and the sounds.
 *
 * <p>Breeding food: apples and sweet berries (fruit deer browse in the wild); a player holding either is no threat
 * and is followed. Feeding a calf speeds up its growth as in vanilla.
 */
public class DeerEntity extends Animal {
    /** Body posture shown by the client model. */
    public enum Posture { STAND, GRAZE, DRINK, LIE, ALERT, FLEE }

    private static final EntityDataAccessor<Byte> DATA_POSTURE =
            SynchedEntityData.defineId(DeerEntity.class, EntityDataSerializers.BYTE);
    /** Growth of a calf in whole percent (the client only knows "baby" from vanilla's flag). */
    private static final EntityDataAccessor<Byte> DATA_GROWTH =
            SynchedEntityData.defineId(DeerEntity.class, EntityDataSerializers.BYTE);
    private static final Posture[] POSTURES = Posture.values();
    /** Share of adults with antlers, in percent. */
    private static final int ANTLER_SHARE = 40;
    private static final int GROWTH_SYNC_TICKS = 40;

    private final SmoothMoveControl control;
    private AnimalMind mind;
    private Needs savedNeeds;
    // Saved water records, decoded when the mind is created (the game time is needed to sanitise ticks).
    private int[] savedWater;
    private io.github.codingjona.jonacraft.wildlife.HomeRange home;
    private DeerGoal goal;
    private Vec3 startlePos;
    private long startleUntil = Long.MIN_VALUE;
    private UUID motherId;
    private DeerEntity motherCache;
    private boolean motherDead;
    private UUID birthMotherId;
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
        goalSelector.addGoal(2, new BreedGoal(this, 1.0));
        goalSelector.addGoal(3, new TemptGoal(this, 1.0, DeerEntity::isDeerFood, false));
        goalSelector.addGoal(4, goal);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_POSTURE, (byte) 0);
        builder.define(DATA_GROWTH, (byte) 100);
    }

    public Posture posture() { return POSTURES[Mth.clamp(entityData.get(DATA_POSTURE), 0, POSTURES.length - 1)]; }
    void setPosture(Posture posture) { entityData.set(DATA_POSTURE, (byte) posture.ordinal()); }
    /** Growth 0..1 as known on both sides (1 for adults). */
    public float growth() { return isBaby() ? Mth.clamp(entityData.get(DATA_GROWTH), 0, 100) / 100f : 1f; }
    /** Deterministic per individual, identical on both sides; calves never carry antlers. */
    public boolean hasAntlers() {
        return !isBaby() && Math.floorMod(AdapterMath.seed(getUUID()) >>> 9, 100L) < ANTLER_SHARE;
    }
    SmoothMoveControl control() { return control; }
    DeerGoal goal() { return goal; }
    UUID motherId() { return motherId; }

    UUID birthMotherId() { return birthMotherId; }
    /** The mother was seen dying or killed (not merely unloaded); only then does the calf adopt quickly. */
    boolean motherDead() { return motherDead; }

    void setMother(DeerEntity mother) {
        motherId = mother == null ? null : mother.getUUID();
        motherCache = mother;
        motherDead = false;
    }

    /**
     * Adoption: a mother that is only out of reach (not known dead) is remembered as the birth mother, so she gets
     * her calf back when she turns up again. A second adoption keeps the first birth mother.
     */
    void foster(DeerEntity foster) {
        if (birthMotherId == null && motherId != null && !motherDead) birthMotherId = motherId;
        setMother(foster);
    }

    /** The birth mother of a fostered calf if she is loaded and alive again, else null (forgotten once dead). */
    DeerEntity returnedBirthMother() {
        if (birthMotherId == null || !(level() instanceof ServerLevel server)) return null;
        Entity found = server.getEntity(birthMotherId);
        if (!(found instanceof DeerEntity deer)) return null;
        if (deer.isDeadOrDying()) {
            birthMotherId = null;
            return null;
        }
        return deer.isAlive() && !deer.isBaby() ? deer : null;
    }

    void reunite(DeerEntity birthMother) {
        birthMotherId = null;
        setMother(birthMother);
    }

    /**
     * The loaded, living mother of a calf, or null. Looked up by UUID (one hash lookup), cached while valid. When
     * the cached mother is found dying or removed as KILLED, the calf remembers that she is dead.
     */
    DeerEntity mother() {
        if (motherId == null || !(level() instanceof ServerLevel server)) return null;
        if (motherCache != null && motherId.equals(motherCache.getUUID())) {
            if (motherCache.isAlive() && !motherCache.isRemoved()) return motherCache;
            if (motherCache.isDeadOrDying() || motherCache.getRemovalReason() == Entity.RemovalReason.KILLED) {
                motherDead = true;
            }
        }
        Entity found = server.getEntity(motherId);
        if (found instanceof DeerEntity deer && deer.isDeadOrDying()) motherDead = true;
        motherCache = found instanceof DeerEntity deer && deer.isAlive() ? deer : null;
        return motherCache;
    }

    /** Item tag {@code jonacraft_wildlife:deer_food}: apple and sweet berries here; other modules may add entries. */
    static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> DEER_FOOD = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM,
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("jonacraft_wildlife", "deer_food"));

    static boolean isDeerFood(ItemStack stack) {
        return stack.is(DEER_FOOD);
    }

    // Created lazily: the UUID and the saved needs are only final after the entity data was read.
    AnimalMind mind() {
        if (mind == null) {
            mind = new AnimalMind(SpeciesProfile.deer(), AdapterMath.personalityFor(getUUID()),
                    savedNeeds != null ? savedNeeds : AdapterMath.initialNeeds(getUUID()));
            if (savedWater != null) {
                long now = level().getGameTime();
                mind.restoreWater(io.github.codingjona.jonacraft.wildlife.WaterSearch.decode(savedWater,
                        level().getMinBuildHeight(), level().getMaxBuildHeight(), now), now);
                savedWater = null;
            }
        }
        return mind;
    }

    /** Home range anchor, or null before the first decision placed one. */
    io.github.codingjona.jonacraft.wildlife.HomeRange home() { return home; }

    void setHome(io.github.codingjona.jonacraft.wildlife.HomeRange anchor) { home = anchor; }

    /** Id of the dimension this deer is in, as saved next to its anchor and water. */
    String dimensionId() { return level().dimension().location().toString(); }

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
        } else if ((tickCount + getId()) % GROWTH_SYNC_TICKS == 0) {
            syncGrowth();
        }
    }

    private void syncGrowth() {
        entityData.set(DATA_GROWTH, (byte) DeerLogic.growthPercent(getAge()));
    }

    private static float approach(float value, boolean on) {
        return Mth.clamp(value + (on ? 0.12f : -0.12f), 0f, 1f);
    }

    public float headDown(float partial) { return Mth.lerp(partial, headDownO, headDown); }
    public float alert(float partial) { return Mth.lerp(partial, alertO, alert); }
    public float lying(float partial) { return Mth.lerp(partial, lyingO, lying); }

    // ---- Life cycle -------------------------------------------------------------------------------------------

    @Override
    public float getAgeScale() {
        return isBaby() ? DeerLogic.CALF_HITBOX_SCALE : 1f;
    }

    @Override
    public void setAge(int age) {
        super.setAge(age);
        if (!level().isClientSide()) syncGrowth();
    }

    @Override
    protected void ageBoundaryReached() {
        super.ageBoundaryReached();
        if (!isBaby()) {
            // Grown up: the family bond ends, the young deer joins the herd as an adult.
            motherId = null;
            motherCache = null;
            motherDead = false;
            birthMotherId = null;
        }
    }

    @Override public boolean isFood(ItemStack stack) { return isDeerFood(stack); }

    /**
     * A bred calf (and one from a spawn egg used on a deer, which vanilla routes through here with the clicked deer
     * as both parents). The mother is the parent without antlers; a calf clicked with an egg passes on its own
     * mother, so the new calf is its sibling.
     */
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        DeerEntity calf = WildlifeEntities.DEER.create(level);
        if (calf == null) return null;
        if (isBaby()) {
            calf.motherId = motherId;
        } else if (partner instanceof DeerEntity other && !other.isBaby()) {
            calf.setMother(DeerLogic.chooseMother(hasAntlers(), other.hasAntlers()) == 0 ? this : other);
        } else {
            calf.setMother(this);
        }
        return calf;
    }

    /** Natural herds (chunk generation and natural spawning): some members are calves of a doe of the same herd. */
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType,
                                        SpawnGroupData groupData) {
        boolean natural = spawnType == MobSpawnType.CHUNK_GENERATION || spawnType == MobSpawnType.NATURAL;
        if (!natural) return super.finalizeSpawn(level, difficulty, spawnType, groupData);
        HerdData herd = groupData instanceof HerdData h ? h : new HerdData();
        int index = herd.getGroupSize();
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, spawnType, herd);
        if (DeerLogic.naturalCalf(index, herd.freeDoes.size(), random.nextFloat())) {
            setAge(DeerLogic.naturalCalfAge(random.nextFloat()));
            motherId = herd.freeDoes.poll();
        } else if (!hasAntlers()) {
            herd.freeDoes.add(getUUID());
        }
        return result;
    }

    /** Group data of one natural herd: vanilla's random babies are off; does still without a calf are queued. */
    static final class HerdData extends AgeableMob.AgeableMobGroupData {
        final Deque<UUID> freeDoes = new ArrayDeque<>();

        HerdData() { super(false); }
    }

    // ---- Sounds (NEUTRAL, like every vanilla animal) ------------------------------------------------------------

    @Override
    protected SoundEvent getAmbientSound() {
        return isBaby() ? WildlifeSounds.DEER_CALF : WildlifeSounds.DEER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return isBaby() ? WildlifeSounds.DEER_CALF : WildlifeSounds.DEER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return WildlifeSounds.DEER_DEATH;
    }

    /** Deer are quiet animals: about one call every 20 s on average (vanilla default is 4 s). */
    @Override
    public int getAmbientSoundInterval() {
        return 400;
    }

    @Override
    protected float getSoundVolume() {
        return isBaby() ? 0.7f : 0.8f;
    }

    /** A dying calf sounds higher; otherwise a small random spread around the file's own pitch. */
    @Override
    public float getVoicePitch() {
        return (isBaby() && isDeadOrDying() ? 1.25f : 1f) + (random.nextFloat() - random.nextFloat()) * 0.08f;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(WildlifeSounds.DEER_STEP, isBaby() ? 0.1f : 0.15f, isBaby() ? 1.3f : 1f);
    }

    /** A call made by the behaviour goal (calf bleat, mother's answer, alarm snort), heard by everyone nearby. */
    void call(SoundEvent sound) {
        playSound(sound, getSoundVolume(), getVoicePitch());
    }

    // ---- Persistence ------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        Needs needs = mind == null ? savedNeeds : mind.needs();
        if (needs != null) {
            tag.putFloat("Hunger", needs.hunger());
            tag.putFloat("Thirst", needs.thirst());
            tag.putFloat("Fatigue", needs.fatigue());
        }
        int[] water = mind != null
                ? io.github.codingjona.jonacraft.wildlife.WaterSearch.encode(mind.knownWater(level().getGameTime()))
                : savedWater;
        if (water != null && water.length > 0) tag.putIntArray("Water", water);
        if (home != null) tag.putIntArray("Home", home.encode());
        // The anchor and the water spots belong to this dimension; a deer that arrives elsewhere drops them.
        if (home != null || (water != null && water.length > 0)) tag.putString("Dim", dimensionId());
        if (motherId != null) tag.putUUID("Mother", motherId);
        if (motherDead) tag.putBoolean("MotherDead", true);
        if (birthMotherId != null) tag.putUUID("BirthMother", birthMotherId);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Hunger") || tag.contains("Thirst") || tag.contains("Fatigue")) {
            // Needs sanitises out-of-range and NaN values.
            savedNeeds = new Needs(tag.getFloat("Hunger"), tag.getFloat("Thirst"), tag.getFloat("Fatigue"), 0f);
            mind = null;
        }
        // Data written in another dimension (through a portal or /execute in) is ignored: a new anchor is set where
        // the deer stands at its next decision. Saves without the key count as this dimension.
        boolean sameDimension = io.github.codingjona.jonacraft.wildlife.HomeRange.sameDimension(
                tag.contains("Dim", net.minecraft.nbt.Tag.TAG_STRING) ? tag.getString("Dim") : null, dimensionId());
        if (sameDimension && tag.contains("Water", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
            savedWater = tag.getIntArray("Water");
            mind = null;
        }
        // Sanitised: a malformed or out-of-world anchor is dropped and set anew at the next decision.
        home = sameDimension && tag.contains("Home", net.minecraft.nbt.Tag.TAG_INT_ARRAY)
                ? io.github.codingjona.jonacraft.wildlife.HomeRange.decode(tag.getIntArray("Home"),
                        level().getMinBuildHeight(), level().getMaxBuildHeight())
                : null;
        motherId = tag.hasUUID("Mother") && isBaby() ? tag.getUUID("Mother") : null;
        motherCache = null;
        motherDead = motherId != null && tag.getBoolean("MotherDead");
        birthMotherId = tag.hasUUID("BirthMother") && isBaby() ? tag.getUUID("BirthMother") : null;
        if (!level().isClientSide()) syncGrowth();
    }
}
