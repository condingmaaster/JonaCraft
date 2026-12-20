package io.github.codingjona.jonacraft.combat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.codingjona.jonacraft.combat.JonaCraftCombat;
import io.github.codingjona.jonacraft.combat.logic.Reaction;
import io.github.codingjona.jonacraft.combat.logic.ReactionPlayback;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Client-side mob reactions: synced state per entity id, applied as a pose-stack rotation in the renderer. */
public final class ClientReactions {
    private static final ReactionPlayback PLAYBACK = new ReactionPlayback();
    private static long clientTicks;
    private static int received;

    private ClientReactions() {}

    static void start(Entity e, Reaction reaction, int ticks) {
        received++;
        PLAYBACK.start(e.getId(), reaction, ticks, e.tickCount, clientTicks);
    }

    static void clear() {
        PLAYBACK.clear();
    }

    /** Once per client tick: hard expiry of every entry. */
    static void tick() {
        PLAYBACK.prune(++clientTicks);
    }

    /** Messages received since the game started (for the debug overlay of a later slice, and tests). */
    static int received() {
        return received;
    }

    /**
     * Called at the end of {@code LivingEntityRenderer.setupRotations}, where the pose stack origin is at the mob's
     * feet and the stack is rotated to the body yaw. In that frame +Z points behind the mob, so a positive rotation
     * about X tips the head backwards (the mob falls on its back); a rotation about Z rolls it sideways.
     *
     * <p>The clock is {@code tickCount + partialTick}, not the renderer's {@code ageInTicks}: chicken, wolf and parrot
     * renderers override {@code getBob} (wing flap, tail wag), which makes {@code ageInTicks} run on another scale, so
     * those mobs never lay down. Entities drawn upside down (the "Dinnerbone" / "Grumm" names) skip the backwards
     * tilt: the model is flipped around its feet, so the pivot would sit at the head and swing the body through the floor.
     */
    public static void applyRotations(LivingEntity entity, PoseStack pose, float partialTick) {
        if (PLAYBACK.size() == 0 || entity.deathTime > 0 || !JonaCraftCombat.config().animReactions()) {
            return;
        }
        ReactionPlayback.Pose p = PLAYBACK.poseAt(entity.getId(), entity.tickCount + partialTick);
        if (p == null) {
            return;
        }
        if (p.downDegrees() != 0f && !LivingEntityRenderer.isEntityUpsideDown(entity)) {
            pose.mulPose(Axis.XP.rotationDegrees(p.downDegrees()));
        }
        if (p.rollDegrees() != 0f) {
            pose.mulPose(Axis.ZP.rotationDegrees(p.rollDegrees()));
        }
    }
}
