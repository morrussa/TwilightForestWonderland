package dev.twilightwonderland.combat.collision;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * One instance per attack sequence, shared by all its body shapes.
 * A shield block is also a resolved contact: later tail shapes cannot hit through the same block.
 */
public final class AttackContacts {
    private final Set<Contact> resolved = new HashSet<>();
    private boolean cancelled;

    public boolean resolve(String hitGroup, UUID target) {
        if (hitGroup == null || hitGroup.isBlank() || target == null) {
            throw new IllegalArgumentException("Contact needs a hit group and victim");
        }
        return !cancelled && resolved.add(new Contact(hitGroup, target));
    }

    public void cancel() {
        cancelled = true;
        resolved.clear();
    }

    private record Contact(String group, UUID target) {}
}
