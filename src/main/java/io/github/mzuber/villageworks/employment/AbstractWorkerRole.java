package io.github.mzuber.villageworks.employment;

/** Occupation identity independent of Minecraft entity and project implementations. */
public abstract class AbstractWorkerRole {
    public abstract String id();
    public abstract String label();
    public abstract boolean supports(String projectType);
}
