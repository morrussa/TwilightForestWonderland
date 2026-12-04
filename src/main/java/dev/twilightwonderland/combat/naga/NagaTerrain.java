package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;

import java.util.*;

/** Bounded block-shape checks for every physical section, not just the walking root. */
public final class NagaTerrain {
    private NagaTerrain() {}
    public static boolean clear(Naga naga,NagaCombat.PartPose pose,int part) {
        return clearAbove(naga,pose,part,Double.NEGATIVE_INFINITY);
    }
    private static boolean clearAbove(Naga naga,NagaCombat.PartPose pose,int part,double floor) {
        var box=NagaDimensions.box(pose,part,false);
        AABB broad=NagaCombat.bounds(box).deflate(0.06);
        if(broad.maxY<=floor)return true;
        broad=new AABB(broad.minX,Math.max(broad.minY,floor),broad.minZ,broad.maxX,broad.maxY,broad.maxZ);
        if(!naga.level().hasChunksAt(BlockPos.containing(broad.minX,broad.minY,broad.minZ),
                BlockPos.containing(broad.maxX,broad.maxY,broad.maxZ)))return false;
        for(var shape:naga.level().getBlockCollisions(naga,broad))
            for(AABB block:shape.toAabbs()){
                if(block.maxY<=floor)continue;
                double inset=Math.min(.025,Math.min(block.getXsize(),Math.min(block.getYsize(),block.getZsize()))*.2);
                double bottom=Math.max(block.minY+inset,floor),top=block.maxY-inset;
                if(top<=bottom)continue;
                if(box.intersects(OrientedBox.axisAligned(new Vector3d(block.minX+inset,bottom,block.minZ+inset),
                        new Vector3d(block.maxX-inset,top,block.maxZ-inset))))return false;
            }
        return true;
    }
    public static boolean shaft(NagaCombat.PartPose part,Vec3 entrance,Vec3 exit) {
        // Underground passage is intentional only at the visible entry/exit shafts.
        Vec3 line=exit.subtract(entrance).multiply(1,0,1);
        double along=line.lengthSqr()<1e-6?0:Math.max(0,Math.min(1,part.center().subtract(entrance).dot(line)/line.lengthSqr()));
        Vec3 nearest=entrance.add(line.scale(along));
        // The source emergence curls a 48-block body under the surface (up to 15.4 blocks
        // lateral reach). Only the below-floor volume gets this allowance; walls still collide.
        return part.center().y < Math.max(entrance.y,exit.y)+6
                && part.center().subtract(nearest).horizontalDistanceSqr()<18*18;
    }
    public static boolean sweepClear(Naga naga,List<NagaCombat.PartPose> before,List<NagaCombat.PartPose> after,
                                     Vec3 entrance,Vec3 exit,boolean digging) {
        return blockedSection(naga,before,after,entrance,exit,digging)<0;
    }
    public static int blockedSection(Naga naga,List<NagaCombat.PartPose> before,List<NagaCombat.PartPose> after,
                                     Vec3 entrance,Vec3 exit,boolean digging) {
        for(int i=0;i<after.size();i++){
            var b=after.get(i);
            var a=before.size()>i?before.get(i):b;
            int samples=Math.min(12,Math.max(1,(int)Math.ceil(a.center().distanceTo(b.center())/.6)));
            for(int s=1;s<=samples;s++){
                var p=a.lerp(b,s/(double)samples);
                if(digging&&shaft(p,entrance,exit)){
                    double floor=Math.min(entrance.y,exit.y);
                    if(!clearAbove(naga,p,i,floor+.08))return i;
                    continue;
                }
                if(!clear(naga,p,i))return i;
            }
        }
        return -1;
    }
    public static Optional<Vec3> landing(Naga naga,Vec3 requested,Vec3 origin) {
        for(int ring=0;ring<=3;ring++) {
            int steps=ring==0?1:12;
            for(int i=0;i<steps;i++){
                double angle=2*Math.PI*i/steps;
                Vec3 p=requested.add(Math.cos(angle)*ring*4,0,Math.sin(angle)*ring*4);
                if(!naga.level().hasChunkAt(BlockPos.containing(p)))continue;
                if(naga.getRestrictionPoint()!=null&&(Math.abs(p.x-naga.getRestrictionPoint().pos().getX())>38
                        ||Math.abs(p.z-naga.getRestrictionPoint().pos().getZ())>38))continue;
                var hit=naga.level().clip(new ClipContext(p.add(0,10,0),p.add(0,-12,0),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,naga));
                if(hit.getType()==HitResult.Type.MISS||Math.abs(hit.getLocation().y-origin.y)>6)continue;
                Vec3 floor=hit.getLocation();
                AABB room=new AABB(floor.x-2.1,floor.y+.08,floor.z-2.1,floor.x+2.1,floor.y+6.1,floor.z+2.1);
                if(naga.level().getBlockCollisions(naga,room).iterator().hasNext())continue;
                boolean supported=true;
                for(double x:new double[]{-1.8,0,1.8})for(double z:new double[]{-1.8,0,1.8}){
                    var support=naga.level().clip(new ClipContext(floor.add(x,.2,z),floor.add(x,-1.2,z),
                            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,naga));
                    if(support.getType()==HitResult.Type.MISS||Math.abs(support.getLocation().y-floor.y)>.6)supported=false;
                }
                if(supported)return Optional.of(floor);
            }
        }
        return Optional.empty();
    }
    public static List<NagaCombat.PartPose> groundTargets(Naga naga,List<NagaCombat.PartPose> wanted) {
        List<NagaCombat.PartPose> result=new ArrayList<>(wanted);
        for(int i=0;i<result.size();i++){
            var pose=result.get(i);
            if(clear(naga,pose,i))continue;
            // Lift over stairs/slopes, or skirt a pillar. The length solver subsequently
            // reconnects the chain; only a clear final solution is committed.
            Vec3 best=null;
            double distance=Double.POSITIVE_INFINITY;
            for(Vec3 offset:List.of(new Vec3(0,.5,0),new Vec3(0,1,0),new Vec3(0,2,0),
                    new Vec3(0,3,0),new Vec3(1.5,1,0),new Vec3(-1.5,1,0),
                    new Vec3(0,1,1.5),new Vec3(0,1,-1.5),new Vec3(3,1,0),new Vec3(-3,1,0),
                    new Vec3(0,1,3),new Vec3(0,1,-3))){
                var candidate=new NagaCombat.PartPose(pose.center().add(offset),pose.yaw(),pose.pitch(),pose.roll());
                if(offset.lengthSqr()<distance&&clear(naga,candidate,i)){best=candidate.center();distance=offset.lengthSqr();}
            }
            if(best!=null)result.set(i,new NagaCombat.PartPose(best,pose.yaw(),pose.pitch(),pose.roll()));
        }
        return result;
    }

    public static List<NagaCombat.PartPose> solveGround(Naga naga, List<NagaCombat.PartPose> wanted,
                                                        List<NagaCombat.PartPose> previous) {
        double[] minimumY = new double[wanted.size()];
        Arrays.fill(minimumY, Double.NEGATIVE_INFINITY);
        updateFloorLimits(naga, wanted, minimumY);
        List<NagaCombat.PartPose> solved = NagaPoseSolver.solve(groundTargets(naga, wanted), previous, minimumY);
        // Feed floor clearance into link placement. Lifting the whole chain instead
        // would also lift the attacking head and turn a valid bite into an air bite.
        for (int pass = 0; pass < 8; pass++) {
            if (clearStep(naga, previous, solved)) return solved;
            updateFloorLimits(naga, solved, minimumY);
            List<NagaCombat.PartPose> corrected = groundTargets(naga, solved);
            solved = NagaPoseSolver.solve(corrected, previous, minimumY);
        }
        if (!previous.isEmpty() && !clearStep(naga, previous, solved)) {
            // The temporal solver may translate the old chain with a descending head
            // when a turn exceeds its angular budget. Find a grounded destination,
            // then approach it with bounded, collision-checked connected poses.
            var destination = solveGround(naga, wanted, List.of());
            if (clearChain(naga, destination)) {
                for (double blend = 1; blend >= 1.0 / 64; blend *= .5) {
                    var interpolated = NagaPoseSolver.interpolateChain(previous, destination, blend, destination.size());
                    // A straight interpolation can cut through the old coil even
                    // when both endpoint chains are valid. Project its links back
                    // onto the separation and floor constraints before accepting it.
                    var step = NagaPoseSolver.solve(interpolated, List.of(), minimumY);
                    if (step.get(0).center().distanceTo(previous.get(0).center()) <= 4
                            && NagaPoseSolver.maximumStep(previous, step) <= Math.toRadians(18)
                            && NagaPoseSolver.valid(step) && clearStep(naga, previous, step)) return step;
                }
            }
        }
        return solved;
    }

    private static void updateFloorLimits(Naga naga, List<NagaCombat.PartPose> parts, double[] minimumY) {
        for (int part = 1; part < parts.size(); part++) {
            var pose = parts.get(part);
            Vec3 start = new Vec3(pose.center().x, naga.getY() + 1, pose.center().z);
            var hit = naga.level().clip(new ClipContext(start, start.add(0, -4, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga));
            if (hit.getType() == HitResult.Type.MISS) continue;
            double extent = pose.center().y - NagaDimensions.box(pose, part, false).boundsMin().y;
            // Leave room for the interpolated section to turn without scraping the
            // floor between two otherwise clear poses.
            minimumY[part] = Math.max(minimumY[part], hit.getLocation().y + extent + .65);
        }
    }

    private static boolean clearChain(Naga naga, List<NagaCombat.PartPose> parts) {
        for (int part = 0; part < parts.size(); part++)
            if (!clear(naga, parts.get(part), part)) return false;
        return true;
    }

    private static boolean clearStep(Naga naga, List<NagaCombat.PartPose> previous,
                                      List<NagaCombat.PartPose> parts) {
        return clearChain(naga, parts) && (previous.isEmpty()
                || sweepClear(naga, previous, parts, Vec3.ZERO, Vec3.ZERO, false));
    }
}
