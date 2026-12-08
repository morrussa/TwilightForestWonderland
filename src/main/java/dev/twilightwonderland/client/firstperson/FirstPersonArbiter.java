package dev.twilightwonderland.client.firstperson;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure arbitration, also usable in tests without loading Minecraft's client. */
public final class FirstPersonArbiter {
    public record Claim<T>(T owner, int priority, Set<FirstPersonChannel> channels) {
        public Claim {
            channels = Set.copyOf(channels);
        }
    }

    /** Highest priority wins each channel. Equal priorities keep registration order. */
    public static <T> Map<FirstPersonChannel, T> resolve(List<Claim<T>> claims) {
        var priorities = new EnumMap<FirstPersonChannel, Integer>(FirstPersonChannel.class);
        var owners = new EnumMap<FirstPersonChannel, T>(FirstPersonChannel.class);
        for (Claim<T> claim : claims) {
            for (FirstPersonChannel channel : claim.channels()) {
                if (!priorities.containsKey(channel) || claim.priority() > priorities.get(channel)) {
                    priorities.put(channel, claim.priority());
                    owners.put(channel, claim.owner());
                }
            }
        }
        return Map.copyOf(owners);
    }

    private FirstPersonArbiter() {}
}
