package dev.twilightwonderland.combat.revolver.menu;

import java.util.UUID;
import java.util.function.Predicate;

/** One gesture per connection; a server-issued, single-use token is required to settle a self action. */
final class RevolverMenuSession<T> {
    static final int WHEEL_TICKS = 140;
    static final int PREPARED_TICKS = 80;

    private long newestRequest;
    private Entry<T> entry;

    boolean begin(long request, long now, T binding) {
        if (request <= newestRequest) return false;
        newestRequest = request;
        entry = binding == null ? null : new Entry<>(request, now + WHEEL_TICKS, binding, null);
        return true;
    }

    boolean isChoosing(long request) {
        return entry != null && entry.request == request && entry.token == null;
    }

    Choice<T> choose(long request, long now, boolean prepare, Predicate<T> valid) {
        if (!isChoosing(request)) return null;
        Entry<T> choosing = entry;
        entry = null;
        if (now >= choosing.expiresAt || !valid.test(choosing.binding)) return null;
        UUID token = prepare ? UUID.randomUUID() : null;
        if (prepare) entry = new Entry<>(request, now + PREPARED_TICKS, choosing.binding, token);
        return new Choice<>(choosing.binding, token);
    }

    boolean isAuthorized(long request, UUID token) {
        return entry != null && entry.request == request && entry.token != null && entry.token.equals(token);
    }

    T confirm(long request, UUID token, long now, Predicate<T> valid) {
        if (!isAuthorized(request, token)) return null;
        Entry<T> prepared = entry;
        entry = null; // Consume even if the context became invalid or the action fails to settle.
        return now < prepared.expiresAt && valid.test(prepared.binding) ? prepared.binding : null;
    }

    void cancel(long request) {
        if (request <= 0 || request < newestRequest) return;
        newestRequest = request;
        entry = null;
    }

    long invalidate(long now, Predicate<T> validChoice, Predicate<T> validPreparation) {
        if (entry == null) return 0;
        Predicate<T> valid = entry.token == null ? validChoice : validPreparation;
        return now >= entry.expiresAt || !valid.test(entry.binding) ? revoke() : 0;
    }

    long revoke() {
        if (entry == null) return 0;
        long request = entry.request;
        entry = null;
        return request;
    }

    record Choice<T>(T binding, UUID token) {}
    private record Entry<T>(long request, long expiresAt, T binding, UUID token) {}
}
