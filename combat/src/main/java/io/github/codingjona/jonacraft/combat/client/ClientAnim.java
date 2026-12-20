package io.github.codingjona.jonacraft.combat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.codingjona.jonacraft.combat.JonaCraftCombat;
import io.github.codingjona.jonacraft.combat.logic.Move;
import io.github.codingjona.jonacraft.combat.logic.PoseLibrary;
import io.github.codingjona.jonacraft.combat.logic.PosePlayback;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Client-side move playback: synced move per entity id, sampled into model rotations and first-person offsets. */
public final class ClientAnim {
    private static final PosePlayback PLAYBACK = new PosePlayback();
    private static long clientTicks;

    private ClientAnim() {}

    static void start(Entity e, Move move, int total) {
        PLAYBACK.start(e.getId(), move, total, e.tickCount, clientTicks);
    }

    static void clear() {
        PLAYBACK.clear();
    }

    /** Once per client tick: hard expiry of every entry (a lost NONE message cannot leave a pose stuck). */
    static void tick() {
        PLAYBACK.prune(++clientTicks);
    }

    /** Called at the tail of HumanoidModel.setupAnim (third person, every humanoid model). */
    public static void applyThirdPerson(HumanoidModel<?> model, Entity entity, float ageInTicks) {
        if (!(entity instanceof Player) || !JonaCraftCombat.config().animThirdPerson()) {
            return;
        }
        // ageInTicks 0: vanilla is drawing the first-person arm (PlayerRenderer.renderHand), which is posed by
        // applyFirstPerson instead; PosePlayback returns null for it and keeps the entry.
        float[] p = PLAYBACK.poseAt(entity.getId(), ageInTicks);
        if (p == null) {
            return;
        }
        model.body.xRot += p[PoseLibrary.BODY_X];
        float twist = p[PoseLibrary.BODY_Y];
        if (twist != 0f) {
            // same shoulder placement rule vanilla uses in HumanoidModel.setupAttackAnimation
            model.body.yRot += twist;
            float yaw = model.body.yRot;
            model.rightArm.z = (float) Math.sin(yaw) * 5f;
            model.rightArm.x = (float) -Math.cos(yaw) * 5f;
            model.leftArm.z = (float) -Math.sin(yaw) * 5f;
            model.leftArm.x = (float) Math.cos(yaw) * 5f;
            model.rightArm.yRot += twist;
            model.leftArm.yRot += twist;
        }
        model.rightArm.xRot += p[PoseLibrary.R_ARM_X];
        model.rightArm.yRot += p[PoseLibrary.R_ARM_Y];
        model.rightArm.zRot += p[PoseLibrary.R_ARM_Z];
        model.leftArm.xRot += p[PoseLibrary.L_ARM_X];
        model.leftArm.yRot += p[PoseLibrary.L_ARM_Y];
        model.leftArm.zRot += p[PoseLibrary.L_ARM_Z];
        model.rightLeg.xRot += p[PoseLibrary.R_LEG_X];
        model.rightLeg.zRot += p[PoseLibrary.R_LEG_Z];
        model.leftLeg.xRot += p[PoseLibrary.L_LEG_X];
        model.leftLeg.zRot += p[PoseLibrary.L_LEG_Z];
    }

    /** Height of the hips above the feet: the pivot of the root turn and lean (blocks, model scale 1). */
    private static final double HIP = 0.75;

    /**
     * Called at the end of {@code LivingEntityRenderer.setupRotations} (third person, every player model): turns and
     * tilts the whole model around its hips for the root channels. The stack origin is at the feet, the frame is
     * rotated to the body yaw, and the entity's front is -Z there, so a positive yaw turns it to the left and a
     * forward lean is a negative rotation about X (a positive one tips the head backwards).
     */
    public static void applyRoot(Entity entity, PoseStack pose, float ageInTicks) {
        if (PLAYBACK.size() == 0 || !(entity instanceof Player) || !JonaCraftCombat.config().animThirdPerson()) {
            return;
        }
        float[] p = PLAYBACK.poseAt(entity.getId(), ageInTicks);
        if (p == null || (p[PoseLibrary.ROOT_YAW] == 0f && p[PoseLibrary.ROOT_PITCH] == 0f)) {
            return;
        }
        pose.translate(0.0, HIP, 0.0);
        pose.mulPose(Axis.YP.rotation(p[PoseLibrary.ROOT_YAW]));
        pose.mulPose(Axis.XP.rotation(-p[PoseLibrary.ROOT_PITCH]));
        pose.translate(0.0, -HIP, 0.0);
    }

    /** Called right after the first pushPose of ItemInHandRenderer.renderArmWithItem (first person, main hand). */
    public static void applyFirstPerson(Player player, boolean mainHand, float partialTick, PoseStack pose) {
        if (!mainHand || !JonaCraftCombat.config().animFirstPerson()) {
            return;
        }
        // the entity's own clock (tickCount + partial tick) works here, unlike the 0 passed to renderHand
        float[] p = PLAYBACK.poseAt(player.getId(), player.tickCount + partialTick);
        if (p == null) {
            return;
        }
        pose.translate(p[PoseLibrary.FP_X], p[PoseLibrary.FP_Y], p[PoseLibrary.FP_Z]);
        pose.mulPose(Axis.XP.rotation(p[PoseLibrary.FP_ROT_X]));
        pose.mulPose(Axis.YP.rotation(p[PoseLibrary.FP_ROT_Y]));
    }
}
