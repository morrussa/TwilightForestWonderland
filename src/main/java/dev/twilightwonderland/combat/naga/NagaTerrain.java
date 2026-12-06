package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import net.minecraft.tags.BlockTags;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.level.block.Blocks;

/** Validate fitted whole-body motion against solid terrain and retained ground contacts. */
public final class NagaTerrain {
    private NagaTerrain() {}
    public static double floor(Naga naga, double x, double z, double expected) {
        if (!naga.level().hasChunkAt(BlockPos.containing(x, expected, z))) return Double.NaN;
        // Select an exposed top surface, never the interior of a block containing a ray origin.
        // The rear of a 36-block body can still be on the previous terrace after the head descends.
        double best=Double.NaN,distance=Double.MAX_VALUE;
        int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
        for(int radius=0;radius<=14;radius++)for(int sign:radius==0?new int[]{1}:new int[]{-1,1}){
            int y=(int)Math.floor(expected)-1+radius*sign;
            if(y<naga.level().getMinBuildHeight()||y>=naga.level().getMaxBuildHeight()||radius>distance+2)continue;
            BlockPos block=new BlockPos(bx,y,bz);
            var state=naga.level().getBlockState(block);
            if(state.is(BlockTags.LEAVES))continue;
            for(var box:state.getCollisionShape(naga.level(),block).toAabbs()){
                double lx=x-bx,lz=z-bz;
                if(lx<box.minX||lx>box.maxX||lz<box.minZ||lz>box.maxZ)continue;
                double top=y+box.maxY;
                if(Math.abs(top-expected)>=distance)continue;
                double probeX=bx+Math.max(.002,Math.min(.998,lx)),probeZ=bz+Math.max(.002,Math.min(.998,lz));
                AABB air=new AABB(probeX-.001,top+.025,probeZ-.001,probeX+.001,top+2,probeZ+.001);
                if(naga.level().getBlockCollisions(naga,air).iterator().hasNext())continue;
                best=top;distance=Math.abs(top-expected);
            }
        }
        return best;
    }
    public static NagaRig.Surface surface(Naga naga,double expected){
        Map<Long,Double> cache=new java.util.HashMap<>();
        return new NagaRig.Surface(){
            @Override public double height(double x,double z){
                int qx=(int)Math.floor(x*4),qz=(int)Math.floor(z*4);long key=((long)qx<<32)^(qz&0xffffffffL);
                return cache.computeIfAbsent(key,k->floor(naga,(qx+.5)/4.0,(qz+.5)/4.0,expected));
            }
            @Override public double support(double x,double z,double rx,double rz){
                double highest=height(x,z);if(!Double.isFinite(highest))return highest;
                double base=highest;
                for(int ix=-1;ix<=1;ix++)for(int iz=-1;iz<=1;iz++){
                    double h=height(x+ix*(rx+.2),z+iz*(rz+.2));
                    if(Double.isFinite(h)&&h-base<=3.1)highest=Math.max(highest,h);
                    double far=height(x+ix*(rx+1.5),z+iz*(rz+1.5));
                    if(Double.isFinite(far)&&far-base<=3.1)highest=Math.max(highest,far-.35);
                }
                // Corners and centres alone miss a narrow stair/stone edge inside the belly.
                for(int bx=(int)Math.floor(x-rx);bx<=Math.floor(x+rx);bx++)
                    for(int bz=(int)Math.floor(z-rz);bz<=Math.floor(z+rz);bz++){
                        double h=height(Math.max(x-rx,Math.min(x+rx,bx+.5)),Math.max(z-rz,Math.min(z+rz,bz+.5)));
                        if(Double.isFinite(h)&&h-base<=3.1)highest=Math.max(highest,h);
                    }
                return highest;
            }
        };
    }
    public static boolean clear(Naga naga, List<NagaCombat.PartPose> poses, boolean support) {
        return clear(naga, poses, support, support ? surface(naga,naga.getY()) : null);
    }
    static boolean clear(Naga naga, List<NagaCombat.PartPose> poses, boolean support, NagaRig.Surface terrain) {
        if (poses.size() < 3) return false;
        int contacts = 0;
        for (int i = 0; i < poses.size(); i++) {
            var p = poses.get(i);
            if (!naga.level().hasChunkAt(BlockPos.containing(p.center()))) return false;
            if (naga.isRestrictionPointValid(naga.level().dimension())) {
                var home = naga.getRestrictionPoint().pos();
                if (Math.abs(p.center().x - home.getX()) > 46 || Math.abs(p.center().z - home.getZ()) > 46) return false;
            }
            var box = NagaDimensions.box(p, i, false);
            if (hitsBlock(naga, box)) return false;
            if (support) {
                double floor = terrain.height(p.center().x, p.center().z);
                if (!Double.isFinite(floor)) return false;
                double supporting=floor;
                double rx=(box.boundsMax().x-box.boundsMin().x)/2,rz=(box.boundsMax().z-box.boundsMin().z)/2;
                for(int x:new int[]{-1,1})for(int z:new int[]{-1,1}){
                    double edge=terrain.height(p.center().x+x*rx,p.center().z+z*rz);
                    if(Double.isFinite(edge))supporting=Math.max(supporting,edge);
                }
                if (box.boundsMin().y - supporting < 1.1) contacts++;
            }
            if (i > 0 && p.center().distanceTo(poses.get(i - 1).center()) > 4.5) return false;
        }
        return !support || contacts > 0;
    }
    private static boolean hitsBlock(Naga naga, OrientedBox box) {
        var broad = NagaCombat.bounds(box).deflate(.025);
        for (var shape : naga.level().getBlockCollisions(naga, broad)) for (AABB block : shape.toAabbs()) {
            double inset = Math.min(.025, Math.min(block.getXsize(), Math.min(block.getYsize(), block.getZsize())) * .2);
            if (box.intersects(OrientedBox.axisAligned(
                    new Vector3d(block.minX + inset, block.minY + inset, block.minZ + inset),
                    new Vector3d(block.maxX - inset, block.maxY - inset, block.maxZ - inset)))) return true;
        }
        return false;
    }

    static boolean roomToUnfold(Naga naga, List<NagaCombat.PartPose> poses) {
        for (int part = 0; part < poses.size(); part++) {
            var bounds = NagaCombat.bounds(NagaDimensions.box(poses.get(part), part, false));
            var envelope = new AABB(bounds.minX - 2.25, bounds.minY + .18, bounds.minZ - 2.25,
                    bounds.maxX + 2.25, bounds.maxY, bounds.maxZ + 2.25);
            if (naga.level().getBlockCollisions(naga, envelope).iterator().hasNext()) return false;
        }
        return true;
    }

    static int obstructedRear(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to) {
        int first = to.size();
        for (var frame : List.of(to, NagaCombat.interpolate(from, to, .5))) {
            for (int part = 0; part < first; part++)
                if (hitsBlock(naga, NagaDimensions.box(frame.get(part), part, false))) { first = part; break; }
        }
        return first >= 7 && first < to.size() ? first : -1;
    }

    static boolean buried(List<NagaCombat.PartPose> poses, double floor) {
        for (int part = 0; part < poses.size(); part++)
            if (NagaDimensions.box(poses.get(part), part, false).boundsMax().y > floor + .025) return false;
        return !poses.isEmpty();
    }

    static boolean exitStep(Naga naga,List<NagaCombat.PartPose> from,List<NagaCombat.PartPose> to,double floor) {
        if(to.size()<3||to.size()!=from.size())return false;
        for(List<NagaCombat.PartPose> poses:List.of(to,NagaCombat.interpolate(from,to,.5))){
            for(int part=0;part<poses.size();part++){
                var p=poses.get(part);
                var box=NagaDimensions.box(p,part,false);
                AABB bounds=NagaCombat.bounds(box);
                if(bounds.maxY<=floor+.025)continue;
                if(!naga.level().hasChunkAt(BlockPos.containing(p.center())))return false;
                if(naga.isRestrictionPointValid(naga.level().dimension())){
                    var home=naga.getRestrictionPoint().pos();
                    if(Math.abs(p.center().x-home.getX())>46||Math.abs(p.center().z-home.getZ())>46)return false;
                }
                // The subterranean part of the animation may cross the soil plane.
                // Colliders above it must remain solid to the entire emerging body.
                var above=new AABB(bounds.minX,Math.max(bounds.minY,floor+.025),bounds.minZ,bounds.maxX,bounds.maxY,bounds.maxZ);
                for(var shape:naga.level().getBlockCollisions(naga,above))
                    for(AABB collision:shape.toAabbs()){
                        double low=Math.max(collision.minY+.02,floor+.025),high=collision.maxY-.02;
                        if(high>low&&box.intersects(OrientedBox.axisAligned(
                                new Vector3d(collision.minX+.02,low,collision.minZ+.02),
                                new Vector3d(collision.maxX-.02,high,collision.maxZ-.02))))return false;
                    }
            }
        }
        return true;
    }
    public static boolean step(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to) {
        return step(naga, from, to, 2);
    }
    public static boolean step(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to, double maximumStep) {
        return step(naga,from,to,maximumStep,surface(naga,naga.getY()));
    }
    static boolean step(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to,
                        double maximumStep, NagaRig.Surface terrain) {
        if (!clear(naga, to, true, terrain)) return false;
        if (from.size() != to.size()) return true;
        double maximum = 0;
        for (int i = 0; i < from.size(); i++) maximum = Math.max(maximum, from.get(i).center().distanceTo(to.get(i).center()));
        if (maximum > maximumStep) return false;
        int samples = Math.max(1, (int) Math.ceil(maximum / .3));
        for (int s = 1; s < samples; s++)
            if (!clear(naga, NagaCombat.interpolate(from, to, s / (double) samples), false)) return false;
        return true;
    }
    public static String rejection(Naga naga,List<NagaCombat.PartPose> from,List<NagaCombat.PartPose> to){
        if(to.isEmpty())return "missing-ground";
        double maximum=0;
        int farthest=-1;
        for(int i=0;i<Math.min(from.size(),to.size());i++){
            double distance=from.get(i).center().distanceTo(to.get(i).center());
            if(distance>maximum){maximum=distance;farthest=i;}
        }
        for(int i=0;i<to.size();i++){
            var pose=to.get(i);double floor=floor(naga,pose.center().x,pose.center().z,naga.getY());
            if(!Double.isFinite(floor))return "ground part="+i+" y="+pose.center().y;
            if(i>0&&pose.center().distanceTo(to.get(i-1).center())>4.5)return "link part="+i+" length="+pose.center().distanceTo(to.get(i-1).center());
            var box=NagaDimensions.box(pose,i,false);
            for(var shape:naga.level().getBlockCollisions(naga,NagaCombat.bounds(box).deflate(.025)))for(AABB b:shape.toAabbs())
                if(box.intersects(OrientedBox.axisAligned(new Vector3d(b.minX+.02,b.minY+.02,b.minZ+.02),new Vector3d(b.maxX-.02,b.maxY-.02,b.maxZ-.02))))
                    return "solid part="+i+" at="+pose.center()+" floor="+floor+" block="
                            +naga.level().getBlockState(BlockPos.containing(b.getCenter())).getBlock();
        }
        int samples=Math.max(1,(int)Math.ceil(maximum/.3));
        for(int s=1;s<samples;s++){
            var mid=NagaCombat.interpolate(from,to,s/(double)samples);
            if(!clear(naga,mid,false))return "sweep "+s+"/"+samples+" "+rejection(naga,List.of(),mid);
        }
        return "endpoint-clear="+clear(naga,to,true)+" step="+maximum+" part="+farthest;
    }
    public static boolean breakableObstruction(Naga naga,BlockPos pos){
        var state=naga.level().getBlockState(pos);
        if(state.is(BlockTags.LEAVES))return pos.getY()>=(naga.isRestrictionPointValid(naga.level().dimension())
                ?naga.getRestrictionPoint().pos().getY():naga.getY());
        var current=((NagaAccess)naga).twilightWonderland$combat().poses();
        for(int part=0;part<current.size();part++){
            var box=NagaDimensions.box(current.get(part),part,false);
            var low=box.boundsMin();var high=box.boundsMax();
            // Only blocks beneath the belly carry weight. A neighbouring block below
            // the section's centre can still be the very obstacle wedging its side.
            if(pos.getX()+1>low.x&&pos.getX()<high.x&&pos.getZ()+1>low.z&&pos.getZ()<high.z
                    &&pos.getY()+1<=low.y+.2&&low.y-pos.getY()<2)return false;
        }
        if(!naga.isRestrictionPointValid(naga.level().dimension())||naga.level().getBlockEntity(pos)!=null)return false;
        var home=naga.getRestrictionPoint().pos();
        if(pos.getY()<home.getY()+1||Math.abs(pos.getX()-home.getX())>36||Math.abs(pos.getZ()-home.getZ())>36)return false;
        var id=ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if(id!=null&&id.getNamespace().equals("twilightforest")&&id.getPath().contains("nagastone"))return true;
        boolean decoration=state.is(Blocks.SMOOTH_STONE_SLAB)||state.is(Blocks.STONE_BRICK_SLAB)
                ||state.is(Blocks.COBBLESTONE_SLAB)||state.is(Blocks.STONE_BRICK_STAIRS)
                ||state.is(Blocks.COBBLESTONE_STAIRS)||state.is(Blocks.STONE_BRICKS)
                ||state.is(Blocks.MOSSY_STONE_BRICKS)||state.is(Blocks.CRACKED_STONE_BRICKS)
                ||state.is(Blocks.CHISELED_STONE_BRICKS)||state.is(Blocks.POLISHED_ANDESITE)
                ||state.is(Blocks.SMOOTH_STONE)||state.is(Blocks.COBBLESTONE)||state.is(Blocks.MOSSY_COBBLESTONE)
                ||state.is(Blocks.MOSSY_STONE_BRICK_SLAB)||state.is(Blocks.MOSSY_STONE_BRICK_STAIRS)
                ||state.is(Blocks.MOSSY_COBBLESTONE_SLAB)||state.is(Blocks.MOSSY_COBBLESTONE_STAIRS);
        if(!decoration)return false;
        // Vanilla stone pieces only qualify when attached to actual Naga-stone decoration.
        for(var neighbor:BlockPos.betweenClosed(pos.offset(-2,-2,-2),pos.offset(2,2,2))){
            var key=ForgeRegistries.BLOCKS.getKey(naga.level().getBlockState(neighbor).getBlock());
            if(key!=null&&key.getNamespace().equals("twilightforest")&&key.getPath().contains("nagastone"))return true;
        }
        return false;
    }
    public static Set<BlockPos> blockingObstructions(Naga naga,List<NagaCombat.PartPose> poses){
        Set<BlockPos> result=new LinkedHashSet<>();
        for(int i=0;i<poses.size();i++){
            var box=NagaDimensions.box(poses.get(i),i,false);var bounds=NagaCombat.bounds(box);
            for(BlockPos pos:BlockPos.betweenClosed(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ),
                    BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ))){
                if(!breakableObstruction(naga,pos))continue;
                if(box.intersects(OrientedBox.axisAligned(new Vector3d(pos.getX(),pos.getY(),pos.getZ()),
                        new Vector3d(pos.getX()+1,pos.getY()+1,pos.getZ()+1))))result.add(pos.immutable());
                if(result.size()>=24)return result;
            }
        }
        return result;
    }
}
