package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;

import java.util.List;

/** Received presentation samples; independent of the server's decision and contact state. */
public final class NagaPoseHistory {
    public record Sample(long serverTick, int sequence, NagaAction action, int age,
                         List<NagaCombat.PartPose> poses, double jaw, double fan) {
        public Sample {
            poses = List.copyOf(poses);
        }
    }

    private Sample previous;
    private Sample current;
    private int receivedAt;
    private boolean snapPose;

    public boolean receive(Sample next, int clientTick) {
        if (current != null && next.serverTick() <= current.serverTick()) return false;
        previous = current == null ? next : current;
        snapPose = current == null || previous.action().concealed() || next.action().concealed()
                || (next.action() == NagaAction.EMERGE || next.action() == NagaAction.AIR_HUNT)
                && next.age() == 0 && next.sequence() != previous.sequence();
        current = next;
        receivedAt = clientTick;
        return true;
    }

    private double fraction(int clientTick, float partialTick) {
        return Mth.clamp(clientTick - receivedAt + partialTick, 0, 1);
    }

    public List<NagaCombat.PartPose> poses(int clientTick, float partialTick) {
        if (current == null) return List.of();
        return snapPose ? current.poses()
                : NagaCombat.interpolate(previous.poses(), current.poses(), fraction(clientTick, partialTick));
    }

    public double age(int clientTick, float partialTick) {
        if (current == null) return 0;
        // A repeated action is a new clock, even when its enum value has not changed.
        return previous.action() == current.action() && previous.sequence() == current.sequence()
                ? Mth.lerp(fraction(clientTick, partialTick), previous.age(), current.age()) : current.age();
    }

    public double jaw(int clientTick, float partialTick) {
        return current == null ? 5 : Mth.lerp(fraction(clientTick, partialTick), previous.jaw(), current.jaw());
    }

    public double fan(int clientTick, float partialTick) {
        return current == null ? .12 : Mth.lerp(fraction(clientTick, partialTick), previous.fan(), current.fan());
    }
}
