package io.github.mzuber.villageworks.core;

import java.util.*;

public final class ProjectRegistry {
    private final Map<UUID, AbstractProject> projects = new LinkedHashMap<>();

    public void register(AbstractProject project) {
        Objects.requireNonNull(project);
        if (projects.putIfAbsent(project.id(), project) != null)
            throw new IllegalArgumentException("Duplicate project ID");
    }
    public Optional<AbstractProject> find(UUID id) {
        return Optional.ofNullable(projects.get(id));
    }
    public List<AbstractProject> ownedBy(UUID owner) {
        return projects.values().stream().filter(p -> p.owner().equals(owner)).toList();
    }
    public List<AbstractProject> all() { return List.copyOf(projects.values()); }
}
