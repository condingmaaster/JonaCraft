package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.RotationIntake;

/** Implemented by block entities that receive rotation leases from sources (shafts and machines). */
public interface RotationReceiver {
    RotationIntake rotationIntake();
}
