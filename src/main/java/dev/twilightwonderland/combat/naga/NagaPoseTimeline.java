package dev.twilightwonderland.combat.naga;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Two-tick interpolation buffer. Packet bursts do not restart interpolation at partialTick=0. */
public final class NagaPoseTimeline {
    public record Frame(long tick, int sequence, NagaAction action, double age, List<NagaCombat.PartPose> poses) {}
    private final ArrayDeque<Frame> history = new ArrayDeque<>();
    private double clockOffset;
    private double lastClientTime=Double.NaN,displayTime;
    public void accept(Frame frame,int clientTick) {
        if(history.isEmpty())clockOffset=frame.tick-clientTick;
        else if(frame.tick<history.getLast().tick || frame.sequence<history.getLast().sequence)return;
        else if(frame.tick==history.getLast().tick)history.removeLast();
        clockOffset=frame.tick-clientTick;
        history.addLast(frame);
        while(history.size()>16)history.removeFirst();
    }
    public Frame sample(double clientTick) {
        if(history.isEmpty())return null;
        double wanted=clientTick+clockOffset-2;
        if(Double.isNaN(lastClientTime))displayTime=wanted;
        else if(clientTick>lastClientTime){
            // Rendering may miss several ticks during chunk loading or screenshots. Dropping
            // elapsed time here leaves the body visibly behind the authoritative impact point.
            double dt=clientTick-lastClientTime;
            double speed=Math.max(.85,Math.min(1.15,1+(wanted-displayTime-dt)*.04));
            displayTime+=dt*speed;
        }
        if(Double.isNaN(lastClientTime)||clientTick>lastClientTime)lastClientTime=clientTick;
        // Client simulation itself may run behind while the integrated server keeps ticking.
        // Bound accumulated clock error as well as interpolation delay; never queue an old leap.
        displayTime=Math.max(history.getLast().tick-4,Math.min(history.getLast().tick,displayTime));
        double time=Math.max(history.getFirst().tick,Math.min(history.getLast().tick,displayTime));
        Frame a=history.getFirst(),b=a;
        for(Frame frame:history){b=frame;if(frame.tick>=time)break;a=frame;}
        double fraction=a==b?0:(time-a.tick)/(b.tick-a.tick);
        // Once a sever packet arrives, a delayed frame cannot briefly regrow the removed parts.
        int count=Math.min(history.getLast().poses.size(),Math.min(a.poses.size(),b.poses.size()));
        List<NagaCombat.PartPose> poses=NagaPoseSolver.interpolateChain(a.poses,b.poses,fraction,count);
        Frame state=a.sequence==b.sequence||fraction<1?a:b;
        double age=a.sequence==b.sequence?a.age+(b.age-a.age)*fraction:state.age+time-state.tick;
        return new Frame((long)time,state.sequence,state.action,age,poses);
    }
}
