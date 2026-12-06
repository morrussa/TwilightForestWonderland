package dev.twilightwonderland.isolation;

import java.util.*;

/** Per-routing-pass 96-block buckets; callers still apply precise distance and visibility predicates. */
public final class IsolationSpatialIndex<T> {
    private record Cell(Object scene, int x, int z) {}
    private final Map<Cell, List<T>> cells = new HashMap<>();
    private static int cell(double coordinate) { return (int) Math.floor(coordinate / 96); }
    public void add(Object scene, double x, double z, T value) {
        cells.computeIfAbsent(new Cell(scene, cell(x), cell(z)), ignored -> new ArrayList<>()).add(value);
    }
    public List<T> nearby(Object scene, double x, double z) {
        List<T> result = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            result.addAll(cells.getOrDefault(new Cell(scene, cell(x) + dx, cell(z) + dz), List.of()));
        return result;
    }
}
