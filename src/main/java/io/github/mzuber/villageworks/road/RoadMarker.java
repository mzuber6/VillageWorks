package io.github.mzuber.villageworks.road;

import java.util.Objects;

public record RoadMarker(String dimension, int x, int y, int z) {
    public RoadMarker { Objects.requireNonNull(dimension); }
}
