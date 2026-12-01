package io.github.mzuber.villageworks.core;

import java.util.Objects;
import java.util.UUID;

public abstract class AbstractProject {
    private final UUID id;
    private final UUID owner;
    private final String name;
    private ProjectStatus status = ProjectStatus.PLANNING;
    private boolean surveyRetry;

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
    public final boolean hasSurveyRetry() { return surveyRetry; }
    public final int surveyFee() { return surveyRetry ? 0 : 3; }

    protected final void restoreLifecycle(ProjectStatus status, boolean retry) {
        this.status = Objects.requireNonNull(status);
        this.surveyRetry = retry;
    }
    protected abstract boolean canSurvey();
    protected final void requireEditable() {
        if (status != ProjectStatus.PLANNING && status != ProjectStatus.READY)
            throw new IllegalStateException("Project is not editable: " + status);
    }
    protected final void clearSurveyRetry() { surveyRetry = false; }
    protected final void invalidateSurvey() {
        requireEditable();
        status = ProjectStatus.PLANNING;
        clearSurveyRetry();
    }

    // Caller must validate authorization and atomically collect the quoted fee.
    public final void beginSurvey() {
        requireEditable();
        if (!canSurvey()) throw new IllegalStateException("Insufficient survey inputs");
        surveyRetry = true;
        status = ProjectStatus.SURVEYING;
    }
    public final void finishSurvey(boolean valid) {
        requireStatus(ProjectStatus.SURVEYING);
        status = valid ? ProjectStatus.READY : ProjectStatus.PLANNING;
        if(valid) clearSurveyRetry();
    }
    public final void startConstruction() {
        requireStatus(ProjectStatus.READY);
        status = ProjectStatus.IN_PROGRESS;
    }
    public final void waitForMaterials(){if(status!=ProjectStatus.IN_PROGRESS&&status!=ProjectStatus.AWAITING_MATERIALS)throw new IllegalStateException("Not constructing");status=ProjectStatus.AWAITING_MATERIALS;}
    public final void blockConstruction(){if(status!=ProjectStatus.IN_PROGRESS&&status!=ProjectStatus.AWAITING_MATERIALS)throw new IllegalStateException("Not constructing");status=ProjectStatus.BLOCKED;}
    public final void continueConstruction(){if(status!=ProjectStatus.IN_PROGRESS&&status!=ProjectStatus.AWAITING_MATERIALS&&status!=ProjectStatus.BLOCKED&&status!=ProjectStatus.PAUSED)throw new IllegalStateException("No construction to resume");status=ProjectStatus.IN_PROGRESS;}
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
