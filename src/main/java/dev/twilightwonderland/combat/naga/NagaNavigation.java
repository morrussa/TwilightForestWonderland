package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.*;
import twilightforest.entity.boss.Naga;
import java.util.*;

/** Bounded coarse route search. Each committed step is still checked for the entire spine. */
public final class NagaNavigation {
    private record Cell(int x,int z){}
    private record Node(Cell cell,double y,double cost,double estimate,Node parent){}
    private final Naga naga;
    private List<Vec3> route=List.of();
    private Vec3 goal,lastProgress;
    private int lifetime,stalled,replans,rejections,failedRoutes;
    public NagaNavigation(Naga naga){this.naga=naga;}
    public int replans(){return replans;}
    public int rejections(){return rejections;}
    public int stalled(){return stalled;}
    public void tick(){
        if(lifetime>0)lifetime--;
        if(lastProgress==null||lastProgress.distanceToSqr(naga.position())>1){lastProgress=naga.position();stalled=0;failedRoutes=0;}
        else stalled++;
    }
    public void blocked(){
        rejections++;
        // Recomputing the same impossible cliff route every few ticks creates no new option.
        lifetime=Math.min(lifetime,Math.min(40,4+failedRoutes*4));
    }
    public Vec3 waypoint(Vec3 target){
        if(goal==null||goal.distanceToSqr(target)>16&&lifetime<48||lifetime==0){
            goal=target;lifetime=60;route=find(naga.position(),target);replans++;
            if(stalled>12)failedRoutes++;
        }
        if(route.isEmpty())return target;
        if(route.size()==1&&route.get(0).equals(goal))return target;
        int next=0;
        while(next<route.size()-1&&route.get(next).subtract(naga.position()).horizontalDistance()<1.6)next++;
        if(next>0)route=List.copyOf(route.subList(next,route.size()));
        Vec3 chosen=route.get(0);
        for(var p:route){
            if(p.subtract(naga.position()).horizontalDistance()>9)break;
            if(!walkableLine(naga.position(),p))break;chosen=p;
        }
        return chosen;
    }
    private boolean inside(double x,double z){
        if(!naga.isRestrictionPointValid(naga.level().dimension()))return true;
        var p=naga.getRestrictionPoint().pos();return Math.abs(x-p.getX())<41&&Math.abs(z-p.getZ())<41;
    }
    private double floor(double x,double z,double expected){
        if(!inside(x,z))return Double.NaN;
        double y=NagaTerrain.floor(naga,x,z,expected);
        if(!Double.isFinite(y)||Math.abs(y-expected)>2.1)return Double.NaN;
        if(naga.level().getBlockCollisions(naga,new AABB(x-1.65,y+.15,z-1.65,x+1.65,y+3,z+1.65)).iterator().hasNext())
            return Double.NaN;
        return y;
    }
    private boolean walkableLine(Vec3 a,Vec3 b){
        int samples=Math.max(1,(int)Math.ceil(a.subtract(b).horizontalDistance()/1.2));double y=a.y;
        for(int i=1;i<=samples;i++){Vec3 p=a.lerp(b,i/(double)samples);y=floor(p.x,p.z,y);if(!Double.isFinite(y))return false;}
        return true;
    }
    private List<Vec3> find(Vec3 start,Vec3 target){
        if(walkableLine(start,target))return List.of(target);
        final double step=3;Cell origin=new Cell(0,0);
        PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingDouble(Node::estimate));
        Map<Cell,Double> best=new HashMap<>();Set<Cell> closed=new HashSet<>();
        Node first=new Node(origin,start.y,0,start.subtract(target).horizontalDistance(),null);open.add(first);best.put(origin,0.0);
        Node closest=first;
        for(int expanded=0;expanded<320&&!open.isEmpty();expanded++){
            Node current=open.poll();if(!closed.add(current.cell))continue;
            Vec3 here=new Vec3(start.x+current.cell.x*step,current.y,start.z+current.cell.z*step);
            double distance=here.subtract(target).horizontalDistance();
            Vec3 old=new Vec3(start.x+closest.cell.x*step,closest.y,start.z+closest.cell.z*step);
            if(distance<old.subtract(target).horizontalDistance())closest=current;
            if(distance<5){closest=current;break;}
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                if(dx==0&&dz==0)continue;
                Cell cell=new Cell(current.cell.x+dx,current.cell.z+dz);
                if(Math.abs(cell.x)>16||Math.abs(cell.z)>16||closed.contains(cell))continue;
                double x=start.x+cell.x*step,z=start.z+cell.z*step,y=floor(x,z,current.y);
                if(!Double.isFinite(y))continue;
                Vec3 next=new Vec3(x,y,z);if(!walkableLine(here,next))continue;
                double cost=current.cost+Math.hypot(dx,dz)*step+Math.abs(y-current.y)*1.5;
                if(cost>=best.getOrDefault(cell,Double.MAX_VALUE))continue;
                best.put(cell,cost);open.add(new Node(cell,y,cost,cost+next.subtract(target).horizontalDistance(),current));
            }
        }
        if(closest==first)return List.of();
        List<Vec3> result=new ArrayList<>();
        for(Node n=closest;n.parent!=null;n=n.parent)result.add(new Vec3(start.x+n.cell.x*step,n.y,start.z+n.cell.z*step));
        Collections.reverse(result);return List.copyOf(result);
    }
}
