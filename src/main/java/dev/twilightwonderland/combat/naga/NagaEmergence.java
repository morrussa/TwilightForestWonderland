package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import twilightforest.entity.boss.Naga;

import java.util.ArrayList;
import java.util.List;

/** A checked exit from the soil, including its final support and every frame above the surface. */
record NagaEmergence(Vec3 root, float yaw, double floor, List<NagaCombat.PartPose> settled, boolean nativeMotion) {
    static final int ENTRY = 16;

    static NagaEmergence plan(Naga naga, Vec3 root, float yaw, double floor, int count, boolean tryNative) {
        var surface = NagaTerrain.surface(naga, floor);
        var rest = NagaRig.idle(root, yaw, count, 0, surface);
        if (NagaTerrain.clear(naga, rest, true, surface)) {
            if (tryNative) {
                var exit = new NagaEmergence(root, yaw, floor, rest, true);
                if (exit.fits(naga, surface)) return exit;
            }
            var exit = new NagaEmergence(root, yaw, floor, rest, false);
            if (exit.fits(naga, surface)) return exit;
        }
        // A courtyard lane may fit a travelling snake but never the large neutral coil.
        // Search narrow, connected resting spines before declaring that landing impossible.
        Vec3 head=root.add(NagaRig.rotate(NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1),yaw));
        for(float bend:new float[]{0,-6,6,-12,12}){
            var points=new ArrayList<Vec3>();
            Vec3 at=head;
            for(int part=0;part<=count;part++){
                if(part>0)at=at.subtract(NagaRig.forward(yaw+bend*(part-.5F)).scale(NagaRig.LINK));
                double ground=surface.height(at.x,at.z);
                if(!Double.isFinite(ground)){points.clear();break;}
                points.add(new Vec3(at.x,ground+NagaDimensions.height(part)+(part==0?.4:.1),at.z));
            }
            if(points.isEmpty())continue;
            var narrow=NagaRig.fit(points,NagaRig.forward(yaw),surface);
            if(!NagaTerrain.clear(naga,narrow,true,surface))continue;
            var exit=new NagaEmergence(root,yaw,floor,narrow,false);
            if(exit.fits(naga,surface))return exit;
        }
        return null;
    }

    NagaEmergence trim(int count) {
        return settled.size()<=count+1?this:new NagaEmergence(root,yaw,floor,settled.subList(0,count+1),nativeMotion);
    }

    boolean fits(Naga naga, NagaRig.Surface surface) {
        if (!NagaTerrain.clear(naga, settled, true, surface)) return false;
        var previous = shape(0, surface);
        if (!NagaTerrain.buried(previous, floor)) return false;
        for (int tick = ENTRY + 1; tick <= NagaAction.EMERGE.duration; tick++) {
            var frame = shape(tick, surface);
            if (!NagaTerrain.exitStep(naga, previous, frame, floor)) return false;
            previous = frame;
        }
        return true;
    }

    List<NagaCombat.PartPose> pose(List<NagaCombat.PartPose> start, int age, NagaRig.Surface surface) {
        var frame = shape(age, surface);
        if (age >= ENTRY) return frame;
        return NagaCombat.interpolate(start, frame, NagaRig.smooth(age / (double) ENTRY));
    }

    /** Recheck the same exit frames in retreat order, before committing the visible reversal. */
    boolean canRetract(Naga naga, List<NagaCombat.PartPose> start, List<NagaCombat.PartPose> current, int age, NagaRig.Surface surface) {
        for (int tick = age - 1; tick >= 0; tick--) {
            var next = pose(start, tick, surface);
            if (!retractStep(naga, current, next)) return false;
            if (NagaTerrain.buried(next, floor)) return true;
            current = next;
        }
        return false;
    }

    boolean retractStep(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to) {
        if (from.size() != to.size()) return false;
        for (int part = 0; part < to.size(); part++)
            if (from.get(part).center().distanceToSqr(to.get(part).center()) > 2.2 * 2.2) return false;
        return NagaTerrain.exitStep(naga, from, to, floor);
    }

    List<NagaCombat.PartPose> entryPose(NagaRig.Surface surface) { return shape(0, surface); }

    record Tell(Vec3 point, int age) {}

    Tell tell(NagaRig.Surface surface) {
        for (int age = ENTRY; age <= NagaAction.EMERGE.duration; age += 2) {
            var head = shape(age, surface).get(0);
            if (NagaDimensions.box(head, 0, false).boundsMax().y > floor + .025)
                return new Tell(new Vec3(head.center().x, floor, head.center().z), age);
        }
        var head = settled.get(0).center();
        return new Tell(new Vec3(head.x, floor, head.z), NagaAction.EMERGE.duration);
    }

    private List<NagaCombat.PartPose> shape(int age, NagaRig.Surface surface) {
        if (!nativeMotion) {
            double depth = 8 * (1 - NagaRig.smooth((age - ENTRY) / 74.0));
            return settled.stream().map(p -> new NagaCombat.PartPose(
                    p.center().add(0, -depth, 0), p.yaw(), p.pitch())).toList();
        }
        Vec3 origin = root.subtract(NagaRig.rotate(NagaSourceMotion.endOffset(NagaAction.EMERGE), yaw));
        double phase = Math.max(0,(age-ENTRY)/(double)(NagaAction.EMERGE.duration-ENTRY));
        double t = (phase-.14*Math.sin(Math.PI*phase))*NagaAction.EMERGE.duration;
        if(t>=NagaAction.EMERGE.duration)return settled;
        var frame = new ArrayList<>(NagaRig.subterranean(settled,NagaAction.EMERGE,t,yaw,origin,surface));
        var head=frame.get(0);
        // The source's near-vertical head axis crosses through the yaw pole.
        // Keep the crown facing the actual exit; its rise and pitch are still animated.
        frame.set(0,new NagaCombat.PartPose(head.center(),settled.get(0).yaw(),head.pitch()));
        return List.copyOf(frame);
    }
}
