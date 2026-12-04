package dev.twilightwonderland.combat.collision;

import org.joml.Vector3dc;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/**
 * A snapshot of active, independently named hurt parts. An empty space between parts stays empty.
 * Entity lookup, block occlusion and authoritative validation belong to the caller.
 */
public final class BodyHitboxes {
    public record Part(String id, OrientedBox box) {
        public Part {
            if (id == null || id.isBlank() || box == null) {
                throw new IllegalArgumentException("A part requires a stable id and geometry");
            }
        }
    }

    public record Hit(String partId, double fraction) {}

    private final List<Part> parts;

    public BodyHitboxes(List<Part> parts) {
        this.parts = List.copyOf(parts);
        HashSet<String> ids = new HashSet<>();
        for (Part part : this.parts) {
            if (!ids.add(part.id())) throw new IllegalArgumentException("Duplicate part id: " + part.id());
        }
    }

    public Optional<Hit> raycast(Vector3dc from, Vector3dc to) {
        OrientedBox.requireFinite(from);
        OrientedBox.requireFinite(to);
        Hit closest = null;
        for (Part part : parts) {
            var fraction = part.box().raycast(from, to);
            if (fraction.isPresent() && (closest == null || fraction.getAsDouble() < closest.fraction())) {
                closest = new Hit(part.id(), fraction.getAsDouble());
            }
        }
        return Optional.ofNullable(closest);
    }

    public boolean intersects(OrientedBox attack) {
        return parts.stream().anyMatch(part -> part.box().intersects(attack));
    }
}
