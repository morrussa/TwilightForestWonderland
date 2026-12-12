package dev.twilightwonderland.combat.naga;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.ForgeEventFactory;
import twilightforest.entity.boss.Naga;
import java.util.*;

/** Bounded courtyard-aware route search. Each committed step is still checked for the entire spine. */
public final class NagaNavigation {
    private record Cell(int x,int z){}
    private record Node(Cell cell,double y,double cost,double estimate,Node parent){}
    private record Probe(double y,double penalty){}
    private final Naga naga;
    private List<Vec3> route=List.of();
    private Vec3 goal,lastProgress;
    private int lifetime,stalled,replans,rejections,failedRoutes;
    private boolean unreachable;
    public NagaNavigation(Naga naga){this.naga=naga;}
    public int replans(){return replans;}
    public int rejections(){return rejections;}
    public int stalled(){return stalled;}
    public boolean noRoute(){return unreachable;}
    public void tick(){
        if(lifetime>0)lifetime--;
        if(lastProgress==null||lastProgress.distanceToSqr(naga.position())>1.4){lastProgress=naga.position();stalled=0;failedRoutes=0;}
        else stalled++;
    }
    public void blocked(){
        rejections++;
        // Replan briskly in cluttered courtyards while still bounding impossible cliff loops.
        lifetime=Math.min(lifetime,Math.min(18,4+failedRoutes*3));
    }
    public Vec3 waypoint(Vec3 target){
        if(goal==null||goal.distanceToSqr(target)>9&&lifetime<44||lifetime==0){
            goal=target;lifetime=48;route=find(naga.position(),target);replans++;
            if(stalled>12)failedRoutes++;
        }
        if(route.isEmpty())return target;
        if(route.size()==1&&route.get(0).equals(goal))return target;
        int next=0;
        while(next<route.size()-1&&route.get(next).subtract(naga.position()).horizontalDistance()<1.8)next++;
        if(next>0)route=List.copyOf(route.subList(next,route.size()));
        boolean canBreak=ForgeEventFactory.getMobGriefingEvent(naga.level(),naga);
        Vec3 chosen=route.get(0);
        for(var p:route){
            if(p.subtract(naga.position()).horizontalDistance()>9)break;
            if(linePenalty(naga.position(),p,canBreak)>1.5)break;
            chosen=p;
        }
        return chosen;
    }
    private boolean inside(double x,double z){
        if(!naga.isRestrictionPointValid(naga.level().dimension()))return true;
        var p=naga.getRestrictionPoint().pos();return Math.abs(x-p.getX())<42&&Math.abs(z-p.getZ())<42;
    }
    private Probe probe(double x,double z,double expected,boolean canBreak){
        if(!inside(x,z))return null;
        double y=NagaTerrain.floor(naga,x,z,expected);
        if(!Double.isFinite(y)||Math.abs(y-expected)>2.1)return null;
        double penalty=clearancePenalty(x,y,z,canBreak);
        if(!Double.isFinite(penalty))return null;
        return new Probe(y,penalty);
    }
    private double clearancePenalty(double x,double y,double z,boolean canBreak){
        AABB box=new AABB(x-1.55,y+.15,z-1.55,x+1.55,y+2.85,z+1.55);
        int minX=Mth.floor(box.minX),maxX=Mth.floor(box.maxX);
        int minY=Mth.floor(box.minY),maxY=Mth.floor(box.maxY);
        int minZ=Mth.floor(box.minZ),maxZ=Mth.floor(box.maxZ);
        double penalty=0;
        BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
        for(int bx=minX;bx<=maxX;bx++)for(int by=minY;by<=maxY;by++)for(int bz=minZ;bz<=maxZ;bz++){
            cursor.set(bx,by,bz);
            var state=naga.level().getBlockState(cursor);
            if(state.isAir())continue;
            var shape=state.getCollisionShape(naga.level(),cursor);
            if(shape.isEmpty())continue;
            boolean hits=false;
            for(AABB b:shape.toAabbs()){
                if(b.move(bx,by,bz).intersects(box)){hits=true;break;}
            }
            if(!hits)continue;
            if(!canBreak||!NagaTerrain.breakableObstruction(naga,cursor))return Double.POSITIVE_INFINITY;
            penalty=Math.max(penalty,state.is(BlockTags.LEAVES)?.8:14.0);
        }
        return penalty;
    }
    private double linePenalty(Vec3 a,Vec3 b,boolean canBreak){
        int samples=Math.max(1,(int)Math.ceil(a.subtract(b).horizontalDistance()/1.15));
        double y=a.y,maxPenalty=0;
        for(int i=1;i<=samples;i++){
            Vec3 p=a.lerp(b,i/(double)samples);
            Probe next=probe(p.x,p.z,y,canBreak);
            if(next==null)return Double.POSITIVE_INFINITY;
            y=next.y();
            maxPenalty=Math.max(maxPenalty,next.penalty());
        }
        return maxPenalty;
    }
    private List<Vec3> find(Vec3 start,Vec3 target){
        boolean canBreak=ForgeEventFactory.getMobGriefingEvent(naga.level(),naga);
        if(linePenalty(start,target,canBreak)<=1.5&&Math.abs(target.y-start.y)<=2.5){
            unreachable=false;
            return List.of(target);
        }
        final double step=2.0;Cell origin=new Cell(0,0);
        PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingDouble(Node::estimate));
        Map<Cell,Double> best=new HashMap<>();Set<Cell> closed=new HashSet<>();
        Node first=new Node(origin,start.y,0,start.subtract(target).horizontalDistance(),null);open.add(first);best.put(origin,0.0);
        Node closest=first;
        double closestDist=start.subtract(target).horizontalDistance();
        boolean reached=false;
        for(int expanded=0;expanded<640&&!open.isEmpty();expanded++){
            Node current=open.poll();if(!closed.add(current.cell))continue;
            Vec3 here=new Vec3(start.x+current.cell.x*step,current.y,start.z+current.cell.z*step);
            double distance=here.subtract(target).horizontalDistance();
            double verticalGap=Math.abs(target.y-current.y);
            if(distance+verticalGap*.5<closestDist+Math.abs(target.y-closest.y)*.5){
                closest=current;closestDist=distance;
            }
            if(distance<4.5&&verticalGap<=2.5){closest=current;reached=true;break;}
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                if(dx==0&&dz==0)continue;
                Cell cell=new Cell(current.cell.x+dx,current.cell.z+dz);
                if(Math.abs(cell.x)>22||Math.abs(cell.z)>22||closed.contains(cell))continue;
                double x=start.x+cell.x*step,z=start.z+cell.z*step;
                Probe nextProbe=probe(x,z,current.y,canBreak);
                if(nextProbe==null)continue;
                Vec3 next=new Vec3(x,nextProbe.y(),z);
                double edgePenalty=linePenalty(here,next,canBreak);
                if(!Double.isFinite(edgePenalty))continue;
                double cost=current.cost+Math.hypot(dx,dz)*step+Math.abs(nextProbe.y()-current.y)*1.5+edgePenalty;
                if(cost>=best.getOrDefault(cell,Double.MAX_VALUE))continue;
                best.put(cell,cost);open.add(new Node(cell,nextProbe.y(),cost,cost+next.subtract(target).horizontalDistance(),current));
            }
        }
        unreachable=!reached&&(closest==first||Math.abs(target.y-closest.y)>2.5||closestDist>8.0);
        if(closest==first)return List.of();
        List<Vec3> result=new ArrayList<>();
        for(Node n=closest;n.parent!=null;n=n.parent)result.add(new Vec3(start.x+n.cell.x*step,n.y,start.z+n.cell.z*step));
        Collections.reverse(result);return List.copyOf(result);
    }
}
