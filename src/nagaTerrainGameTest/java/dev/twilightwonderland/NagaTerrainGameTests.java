package dev.twilightwonderland;

import com.google.gson.Gson;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import twilightforest.entity.boss.Naga;
import twilightforest.init.*;
import twilightforest.world.components.structures.courtyard.CourtyardMain;
import java.nio.file.*;
import java.util.*;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaTerrainGameTests {
    private static int arenas;
    private static final Map<String,Object> report=new LinkedHashMap<>();
    private static NagaCombat c(Naga n){return ((NagaAccess)n).twilightWonderland$combat();}
    private static final class Target extends Cow {
        private final Naga attacker;
        int deliberateHits;
        Target(Naga attacker){super(EntityType.COW,attacker.level());this.attacker=attacker;}
        @Override public boolean hurt(DamageSource source,float amount){
            float before=getHealth();
            if(source.getEntity()!=attacker||!super.hurt(source,amount))return false;
            var action=c(attacker).action();
            if(getHealth()<before&&(action.activeStart>=0||action==NagaAction.ROAR))deliberateHits++;
            return true;
        }
    }
    private static int height(String kind,int x,int z){
        if(kind.equals("up"))return 80+Math.min(8,Math.max(0,Math.floorDiv(z-8,4)));
        if(kind.equals("down"))return 88-Math.min(8,Math.max(0,Math.floorDiv(z-8,4)));
        if(kind.equals("cliff")&&z>10)return 96;
        return 80;
    }
    private static void scenario(GameTestHelper h,String kind,int duration){
        var level=h.getLevel();int x=9000+arenas++*180,z=2000;boolean courtyard=kind.startsWith("courtyard");
        for(int cx=-4;cx<=4;cx++)for(int cz=-4;cz<=4;cz++)level.setChunkForced((x>>4)+cx,(z>>4)+cz,true);
        for(var e:level.getEntitiesOfClass(LivingEntity.class,new AABB(x-65,60,z-65,x+65,130,z+65)))
            if(e instanceof Naga||e instanceof Cow||e instanceof NagaRemnant)e.discard();
        for(int dx=-55;dx<=55;dx++)for(int dz=-55;dz<=55;dz++){
            int floor=height(kind,dx,dz);
            for(int y=74;y<floor;y++)level.setBlock(new BlockPos(x+dx,y,z+dz),Blocks.STONE.defaultBlockState(),2);
            for(int y=floor;y<118;y++){
                var p=new BlockPos(x+dx,y,z+dz);if(!level.getBlockState(p).isAir())level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
            }
        }
        if(kind.equals("obstacle"))for(int dx=-12;dx<=12;dx++)for(int dz=9;dz<=12;dz++)for(int y=80;y<86;y++)
            level.setBlock(new BlockPos(x+dx,y,z+dz),Blocks.STONE_BRICKS.defaultBlockState(),2);
        BlockPos home=new BlockPos(x,80,z);
        BlockPos spawnerHome=home;
        int piecesCount=0;
        if(courtyard){
            var random=RandomSource.create(0x4e414741);
            var main=new CourtyardMain(random,0,x,78,z,level.getStructureManager());
            var builder=new StructurePiecesBuilder();builder.addPiece(main);main.addChildren(main,builder,random);
            var generated=builder.build().pieces();piecesCount=generated.size();
            var box=new BoundingBox(x-60,68,z-60,x+60,118,z+60);
            for(var piece:generated)piece.postProcess(level,level.structureManager(),level.getChunkSource().getGenerator(),
                    random,box,new ChunkPos(home),home);
            for(int dx=-50;dx<=50;dx++)for(int dz=-50;dz<=50;dz++)for(int y=78;y<90;y++){
                var p=new BlockPos(x+dx,y,z+dz);
                if(level.getBlockState(p).is(TFBlocks.NAGA_BOSS_SPAWNER.get())){home=p;spawnerHome=p;level.setBlock(p,Blocks.AIR.defaultBlockState(),2);}
            }
        }
        boolean survivalCourtyard=kind.equals("courtyard_survival");
        double base=height(kind,0,0);
        if(courtyard){
            var hit=level.clip(new ClipContext(Vec3.atCenterOf(home).add(0,8,0),Vec3.atCenterOf(home).add(0,-8,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null));
            base=hit.getLocation().y;
        }
        Naga n=NagaEntities.WONDERLAND_NAGA.get().create(level);n.setNoAi(true);
        n.moveTo(home.getX()+.5,base,home.getZ()+.5,survivalCourtyard?135F:0F,0);level.addFreshEntity(n);
        // Survival spawner keeps restrictionPoint at the floating spawner block above the courtyard floor.
        n.setRestrictionPoint(GlobalPos.of(level.dimension(),
                survivalCourtyard?spawnerHome:new BlockPos(home.getX(),(int)base,home.getZ())));
        c(n).updateBody();
        h.assertTrue(c(n).hasPose(),kind+" must spawn a supported whole body at "+n.position());
        Target target=new Target(n);target.setNoAi(true);target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);target.setHealth(1000);
        double targetY=height(kind,0,courtyard?24:42);
        target.setPos(n.getX(),targetY,n.getZ()+(courtyard?24:42));
        List<Vec3> patrol=new ArrayList<>();
        if(courtyard){
            boolean placed=false;
            for(int dz:new int[]{24,20,28,16,30})for(int dx:new int[]{0,4,-4,8,-8}){
                if(placed)continue;double tx=n.getX()+dx,tz=n.getZ()+dz;
                double floor=NagaTerrain.floor(n,tx,tz,base);
                if(Double.isFinite(floor)&&(kind.equals("courtyard_perch")||Math.abs(floor-base)<=2)
                        &&level.noCollision(target,new AABB(tx-.5,floor+.05,tz-.5,tx+.5,floor+2,tz+.5))){
                    target.setPos(tx,floor,tz);placed=true;
                }
            }
            h.assertTrue(placed,"Courtyard target must occupy free space, never a hedge or pillar");
            if(!survivalCourtyard)n.setRestrictionPoint(GlobalPos.of(level.dimension(),BlockPos.containing(n.position())));
            if(survivalCourtyard){
                for(int[] offset:new int[][]{{0,24},{18,14},{22,-10},{0,-22},{-20,-10},{-18,16}}){
                    for(int r=0;r<=6;r+=2){
                        double tx=home.getX()+.5+offset[0]+r,tz=home.getZ()+.5+offset[1];
                        double floor=NagaTerrain.floor(n,tx,tz,base);
                        if(Double.isFinite(floor)&&Math.abs(floor-base)<=2
                                &&level.noCollision(target,new AABB(tx-.5,floor+.05,tz-.5,tx+.5,floor+2,tz+.5))){
                            patrol.add(new Vec3(tx,floor,tz));break;
                        }
                    }
                }
                h.assertTrue(patrol.size()>=4,"Survival courtyard patrol must have open courtyard waypoints");
                target.setPos(patrol.get(0));
            }
        }
        level.addFreshEntity(target);n.setTarget(target);n.getRandom().setSeed(0x4e414741);n.setNoAi(false);
        Vec3 start=n.position();double initialDistance=n.distanceTo(target);
        int nativePieces=piecesCount;
        final double[] minDistance={initialDistance},maxY={n.getY()},minY={n.getY()};
        final int[] unsupported={0};Set<String> actions=new HashSet<>();
        List<String> supportFailures=new ArrayList<>();
        final int[] firstHit={-1},damageEvents={0},lastHit={0},maxQuiet={0};
        final float[] health={target.getHealth()};
        if (kind.equals("courtyard_perch")) System.out.println("NAGA_PERCH start="+n.position()+" target="+target.position());
        String[] lastAirPlan={""};
        if(survivalCourtyard&&!patrol.isEmpty()){
            final int[] waypointIndex={0};
            for(int tick=1;tick<duration;tick++){
                int t=tick;
                h.runAtTickTime(t,()->{
                    if(c(n).air().isCaptured(target))return;
                    Vec3 dest=patrol.get(waypointIndex[0]);
                    Vec3 toDest=dest.subtract(target.position()).multiply(1,0,1);
                    if(toDest.length()<1.5){
                        waypointIndex[0]=(waypointIndex[0]+1)%patrol.size();
                        dest=patrol.get(waypointIndex[0]);
                        toDest=dest.subtract(target.position()).multiply(1,0,1);
                    }
                    if(toDest.length()>1e-3){
                        Vec3 step=toDest.normalize().scale(.17);
                        Vec3 next=target.position().add(step);
                        double floor=NagaTerrain.floor(n,next.x,next.z,target.getY());
                        if(Double.isFinite(floor)&&Math.abs(floor-target.getY())<=1.5
                                &&level.noCollision(target,new AABB(next.x-.4,floor+.05,next.z-.4,next.x+.4,floor+1.9,next.z+.4))){
                            target.setPos(next.x,floor,next.z);
                        }else{
                            waypointIndex[0]=(waypointIndex[0]+1)%patrol.size();
                        }
                    }
                });
            }
        }
        for(int time=20;time<duration;time+=20){
            int t=time;
            h.runAtTickTime(time,()->{
                var combat=c(n);actions.add(combat.action().name());minDistance[0]=Math.min(minDistance[0],n.distanceTo(target));
                maxY[0]=Math.max(maxY[0],n.getY());minY[0]=Math.min(minY[0],n.getY());
                if(target.getHealth()<health[0]){
                    if(firstHit[0]<0)firstHit[0]=t;
                    damageEvents[0]++;maxQuiet[0]=Math.max(maxQuiet[0],t-lastHit[0]);lastHit[0]=t;health[0]=target.getHealth();
                }
                if(!combat.subterranean()&&!NagaTerrain.clear(n,combat.poses(),true)){
                    unsupported[0]++;
                    if(supportFailures.size()<3)supportFailures.add(t+" "+combat.action()+" "+NagaTerrain.rejection(n,List.of(),combat.poses()));
                }
                if(kind.equals("courtyard_perch")&&!combat.air().planStatus().equals(lastAirPlan[0])){
                    lastAirPlan[0]=combat.air().planStatus();
                    System.out.println("NAGA_PERCH t="+t+" action="+combat.action()+" target="+target.position()+" "+lastAirPlan[0]);
                }
                if(t%200==0)System.out.println("NAGA_TERRAIN "+kind+" t="+t+" pos="+n.position()+" hp="+target.getHealth()
                        +" action="+combat.action()+" rejected="+combat.rejectedMoves()+" replans="+combat.routeReplans()+" cleared="+combat.clearedObstacles()+" reason="+combat.lastRejection());
            });
        }
        h.runAtTickTime(duration,()->{
            var combat=c(n);var row=new LinkedHashMap<String,Object>();
            row.put("kind",kind);row.put("ticks",duration);row.put("travel",start.distanceTo(n.position()));row.put("damage",1000-target.getHealth());
            row.put("minDistance",minDistance[0]);row.put("minY",minY[0]);row.put("maxY",maxY[0]);row.put("unsupported",unsupported[0]);
            row.put("actions",actions);row.put("replans",combat.routeReplans());row.put("rejections",combat.rejectedMoves());row.put("courtyardPieces",nativePieces);
            row.put("clearedObstacles",combat.clearedObstacles());
            row.put("firstHitTick",firstHit[0]);row.put("damageEvents",damageEvents[0]);
            row.put("maxQuietTicks",Math.max(maxQuiet[0],duration-lastHit[0]));
            row.put("supportFailures",supportFailures);
            row.put("airPlan",combat.air().planStatus());
            row.put("deliberateHits",target.deliberateHits);
            report.put(kind,row);
            try{Path out=Path.of(System.getProperty("wonderland.terrainReport"));Files.createDirectories(out.getParent());Files.writeString(out,new Gson().toJson(report));}
            catch(Exception e){throw new IllegalStateException(e);}
            try{
                h.assertTrue(unsupported[0]==0,kind+" may not tunnel through terrain: "+row);
                if(!kind.equals("cliff")){
                    h.assertTrue(target.getHealth()<1000,kind+" must actually connect after navigating: "+row);
                    int firstBudget=kind.equals("flat")?600:kind.equals("up")||kind.equals("down")?700:1100;
                    int minimumHits=courtyard?4:kind.equals("obstacle")?4:6;
                    h.assertTrue(firstHit[0]>=0&&firstHit[0]<=firstBudget,kind+" takes too long to land the first hit: "+row);
                    h.assertTrue(damageEvents[0]>=minimumHits,kind+" has insufficient sustained attack pressure: "+row);
                    h.assertTrue(target.deliberateHits>=minimumHits,kind+" must use attacks, not only contact grazes: "+row);
                    h.assertTrue(start.distanceTo(n.position())>5,kind+" must leave the starting coil");
                    if(kind.equals("up"))h.assertTrue(maxY[0]>=86,"Must climb at least six ground blocks");
                    if(kind.equals("down"))h.assertTrue(minY[0]<=82,"Must descend at least six ground blocks");
                    if(courtyard)h.assertTrue(nativePieces>20,"Use actual Twilight Forest courtyard pieces");
                }else h.assertTrue(combat.routeReplans()>0,"Unreachable cliff still requests routes");
                h.succeed();
            }finally{
                n.discard();target.discard();
                for(int cx=-4;cx<=4;cx++)for(int cz=-4;cz<=4;cz++)level.setChunkForced((x>>4)+cx,(z>>4)+cz,false);
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=1700) public static void flat(GameTestHelper h){scenario(h,"flat",1600);}
    @GameTest(template="empty",timeoutTicks=1700) public static void uphill(GameTestHelper h){scenario(h,"up",1600);}
    @GameTest(template="empty",timeoutTicks=1700) public static void downhill(GameTestHelper h){scenario(h,"down",1600);}
    @GameTest(template="empty",timeoutTicks=1900) public static void obstacles(GameTestHelper h){scenario(h,"obstacle",1800);}
    @GameTest(template="empty",timeoutTicks=1900) public static void realCourtyard(GameTestHelper h){scenario(h,"courtyard",1800);}
    @GameTest(template="empty",timeoutTicks=1900) public static void courtyardSurvivalMovingTarget(GameTestHelper h){scenario(h,"courtyard_survival",1800);}
    @GameTest(template="empty",timeoutTicks=2100) public static void courtyardHighPerch(GameTestHelper h){scenario(h,"courtyard_perch",2000);}
    @GameTest(template="empty",timeoutTicks=1300) public static void impassableCliff(GameTestHelper h){scenario(h,"cliff",1200);}
}
