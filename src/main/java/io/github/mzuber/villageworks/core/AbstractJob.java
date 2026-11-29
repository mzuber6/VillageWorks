package io.github.mzuber.villageworks.core;

import java.util.Objects;
import java.util.UUID;

/** Identity and assignment shared by future survey/construction jobs. */
public abstract class AbstractJob {
    private final UUID projectId;
    private final UUID workerId;
    protected AbstractJob(UUID projectId, UUID workerId) {
        this.projectId=Objects.requireNonNull(projectId);
        this.workerId=Objects.requireNonNull(workerId);
    }
    public final UUID projectId() { return projectId; }
    public final UUID workerId() { return workerId; }
}
