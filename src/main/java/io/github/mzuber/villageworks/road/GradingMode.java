package io.github.mzuber.villageworks.road;

public enum GradingMode {
    MINIMAL("Minimal",0), MODERATE("Moderate",1), EXTENSIVE("Extensive",Integer.MAX_VALUE);
    public final String label;
    public final int limit;
    GradingMode(String label,int limit){this.label=label;this.limit=limit;}
}
