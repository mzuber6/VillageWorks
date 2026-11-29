package io.github.mzuber.villageworks.core;

import java.util.Objects;
import java.util.UUID;

public abstract class AbstractProject {
    private final UUID id;
    private final UUID owner;
    private final String name;
    private ProjectStatus status = ProjectStatus.PLANNING;
    private boolean surveyPaid;

    protected AbstractProject(UUID id, UUID owner, String name) {
        this.id = Objects.requireNonNull(id);
        this.owner = Objects.requireNonNull(owner);
        this.name = Objects.requireNonNull(name).strip();
        if (this.name.isEmpty()) throw new IllegalArgumentException("Empty project name");
    }

    public final UUID id() { return id; }
    public final UUID owner() { return owner; }
    public final String name() { return name; }
    public final ProjectStatus status() { return status; }
    public final boolean surveyPaid() { return surveyPaid; }
    public final int surveyFee() { return surveyPaid ? 0 : 3; }

    protected final void restoreLifecycle(ProjectStatus status, boolean paid) {
        this.status = Objects.requireNonNull(status);
        this.surveyPaid = paid;
    }
    protected abstract boolean canSurvey();
    protected final void requireEditable() {
        if (status != ProjectStatus.PLANNING && status != ProjectStatus.READY)
            throw new IllegalStateException("Project is not editable: " + status);
    }
    protected final void invalidateSurvey() {
        requireEditable();
        status = ProjectStatus.PLANNING;
    }

    // Caller must validate authorization and atomically collect the quoted fee.
    public final void beginSurvey() {
        requireEditable();
        if (!canSurvey()) throw new IllegalStateException("Insufficient survey inputs");
        surveyPaid = true;
        status = ProjectStatus.SURVEYING;
    }
    public final void finishSurvey(boolean valid) {
        requireStatus(ProjectStatus.SURVEYING);
        status = valid ? ProjectStatus.READY : ProjectStatus.PLANNING;
    }
    public final void startConstruction() {
        requireStatus(ProjectStatus.READY);
        status = ProjectStatus.IN_PROGRESS;
    }
    public final void pause() {
        if (status != ProjectStatus.IN_PROGRESS && status != ProjectStatus.BLOCKED
                && status != ProjectStatus.AWAITING_MATERIALS)
            throw new IllegalStateException("No active construction");
        status = ProjectStatus.PAUSED;
    }
    public final void resume() {
        requireStatus(ProjectStatus.PAUSED);
        status = ProjectStatus.IN_PROGRESS;
    }
    public final void complete() {
        requireStatus(ProjectStatus.IN_PROGRESS);
        status = ProjectStatus.COMPLETED;
    }
    public final void cancel() {
        if (status == ProjectStatus.COMPLETED || status == ProjectStatus.CANCELLED)
            throw new IllegalStateException("Project already terminal");
        status = ProjectStatus.CANCELLED;
    }
    private void requireStatus(ProjectStatus expected) {
        if (status != expected) throw new IllegalStateException("Expected " + expected + ", got " + status);
    }
}
