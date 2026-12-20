package io.github.codingjona.jonacraft.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Small particle bursts and sounds of the moves. Vanilla particle types only, counts are capped. */
final class CombatFx {
    /** No burst of this module sends more particles than this in one call. */
    static final int MAX_PARTICLES = 16;

    private CombatFx() {}

    /** Plays at {@code at}. At a mob only impact, cloth and thud sounds: a mob never gets a voice it does not have. */
    static void sound(Entity at, SoundEvent e, float volume, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), e, SoundSource.PLAYERS, volume, pitch);
    }

    /** Dust of the block under a mob that has just hit the ground (knockdown landing). */
    static void landing(LivingEntity t) {
        if (!(t.level() instanceof ServerLevel sl)) {
            return;
        }
        BlockState ground = sl.getBlockState(BlockPos.containing(t.getX(), t.getY() - 0.2, t.getZ()));
        if (!ground.isAir()) {
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), t.getX(), t.getY() + 0.1, t.getZ(),
                    Math.min(14, MAX_PARTICLES), 0.35, 0.05, 0.35, 0.05);
        }
        sound(t, CombatSounds.LAND, 0.9f, 0.9f + 0.2f * t.getRandom().nextFloat());
    }

    /** A sweep-like arc in front of the kicking leg. */
    static void kickArc(LivingEntity p) {
        if (p.level() instanceof ServerLevel sl) {
            Vec3 look = p.getLookAngle();
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX() + look.x * 1.2, p.getY(0.35), p.getZ() + look.z * 1.2,
                    1, 0, 0, 0, 0);
        }
    }

    /** Crit-like sparks at the point of impact, more of them for a fuller charge. */
    static void sparks(LivingEntity t, float charge) {
        if (t.level() instanceof ServerLevel sl) {
            int n = Math.min(MAX_PARTICLES, 8 + Math.round(8 * charge));
            sl.sendParticles(ParticleTypes.CRIT, t.getX(), t.getY(0.6), t.getZ(), n, 0.3, 0.3, 0.3, 0.12);
        }
    }

    /** A puff at the feet (tackle contact, slam). */
    static void puff(LivingEntity t, int count) {
        if (t.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.POOF, t.getX(), t.getY() + 0.1, t.getZ(), Math.min(count, MAX_PARTICLES),
                    0.3, 0.05, 0.3, 0.02);
        }
    }
}
