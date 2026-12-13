package dev.twilightwonderland;

import com.google.gson.Gson;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.*;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Naga;
import twilightforest.init.*;
import twilightforest.world.components.structures.courtyard.CourtyardMain;
import java.nio.file.Files;
import java.util.*;

@Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID)
public final class NagaTerrainVisualFixture {
    private static final String RUN=Long.toString(System.currentTimeMillis());
    private static final String ONLY=System.getProperty("wonderland.terrainScenario","");
    private static final int AMBUSH_TAKE=720, ARENA_GROUND_TICKS=235;
    private static final boolean ARENA=ONLY.equals("arena"), AIR_REFUGE=ONLY.equals("air-refuge"), AMBUSH=ONLY.equals("ambush")||AIR_REFUGE;
    private static final int END=ARENA?790:ONLY.isEmpty()?5000:AMBUSH?2*AMBUSH_TAKE:1800;
    private static final String OUTPUT=ARENA?"naga-arena":AIR_REFUGE?"naga-air-refuge":AMBUSH?"naga-ambush":"naga-terrain";
    private static Naga naga;private static Cow target;private static ServerPlayer observer;
    private static Vec3 targetOrigin;
    private static int pressureAt, arenaFlightCount, arenaSequence=-1;
    private static boolean arenaPursued;
    private static String view="oblique";
    private static volatile int tick;private static volatile boolean ready;
    private static String stage="up";private static final List<Object> frames=new ArrayList<>();
    private static volatile List<Object> completed=List.of();
    private static NagaCombat c(){return ((NagaAccess)naga).twilightWonderland$combat();}
    private static final class Target extends Cow{
        Target(Naga n){super(EntityType.COW,n.level());}
        @Override public boolean hurt(DamageSource source,float amount){return source.getEntity()==naga&&super.hurt(source,amount);}
    }
    private static void create(String scenario){
        stage=scenario;var level=observer.serverLevel();
        for(var old:level.getEntitiesOfClass(LivingEntity.class,new AABB(35,55,45,165,120,195)))
            if(old instanceof Naga||old instanceof NagaRemnant||old instanceof Cow cow&&cow.isNoAi())old.discard();
        for(int x=40;x<=160;x++)for(int z=50;z<=190;z++){
            int floor=65+(scenario.equals("up")?Math.min(8,Math.max(0,Math.floorDiv(z-118,4))):0);
            for(int y=62;y<floor;y++)level.setBlock(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState(),2);
            for(int y=floor;y<108;y++){
                var p=new BlockPos(x,y,z);if(!level.getBlockState(p).isAir())level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
            }
        }
        if(scenario.equals("obstacle"))for(int x=88;x<=112;x++)for(int z=119;z<=122;z++)for(int y=65;y<71;y++)
            level.setBlock(new BlockPos(x,y,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
        BlockPos home=new BlockPos(100,65,110);double floor=65;
        if(scenario.equals("courtyard")){
            var random=RandomSource.create(0x4e414741);var main=new CourtyardMain(random,0,100,63,110,level.getStructureManager());
            var builder=new StructurePiecesBuilder();builder.addPiece(main);main.addChildren(main,builder,random);
            for(var part:builder.build().pieces())part.postProcess(level,level.structureManager(),level.getChunkSource().getGenerator(),
                    random,new BoundingBox(40,55,50,160,110,190),new ChunkPos(home),home);
            for(int x=50;x<=150;x++)for(int z=60;z<=160;z++)for(int y=63;y<76;y++){
                var p=new BlockPos(x,y,z);if(level.getBlockState(p).is(TFBlocks.NAGA_BOSS_SPAWNER.get())){home=p;level.setBlock(p,Blocks.AIR.defaultBlockState(),2);}
            }
            floor=level.clip(new ClipContext(Vec3.atCenterOf(home).add(0,8,0),Vec3.atCenterOf(home).add(0,-8,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null)).getLocation().y;
        }
        naga=NagaEntities.WONDERLAND_NAGA.get().create(level);naga.setNoAi(true);naga.moveTo(home.getX()+.5,floor,home.getZ()+.5,0,0);level.addFreshEntity(naga);
        c().updateBody();naga.setRestrictionPoint(GlobalPos.of(level.dimension(),BlockPos.containing(naga.position())));naga.getRandom().setSeed(0x4e414741);
        target=new Target(naga);target.setNoAi(true);target.setNoGravity(true);target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);target.setHealth(1000);
        targetOrigin=naga.position();
        if(ARENA){target.setTarget(naga);target.setPos(targetOrigin.add(0,0,28));}
        else target.setPos(naga.getX(),scenario.equals("up")?73:floor,naga.getZ()+(scenario.equals("courtyard")?24:42));
        if(AMBUSH){
            CompoundTag opened=new CompoundTag();
            c().saveTail(opened);opened.putBoolean("WonderlandNagaOpened",true);
            c().loadTail(opened);c().updateBody();
            target.setPos(targetOrigin.add(14,0,32));
        }else if(scenario.equals("orbit"))target.setPos(targetOrigin.add(0,0,26));
        if(scenario.equals("courtyard")){
            boolean placed=false;
            for(int dz:new int[]{24,20,28,16,30})for(int dx:new int[]{0,4,-4,8,-8}){
                double x=naga.getX()+dx,z=naga.getZ()+dz,h=NagaTerrain.floor(naga,x,z,floor);
                if(!placed&&Double.isFinite(h)&&Math.abs(h-floor)<=2&&level.noCollision(target,new AABB(x-.5,h+.05,z-.5,x+.5,h+2,z+.5))){target.setPos(x,h,z);placed=true;}
            }
        }
        level.addFreshEntity(target);naga.setTarget(target);naga.setNoAi(false);frameCamera();
        System.out.println("NAGA_TERRAIN_VISUAL "+stage+" target="+target.position());
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;observer=p;
        p.setGameMode(GameType.CREATIVE);p.serverLevel().setDayTime(6000);p.serverLevel().setWeatherParameters(0,100000,false,false);
        create(ONLY.isEmpty()?"up":ONLY);naga.setNoAi(true);System.out.println("NAGA_TERRAIN_RUN="+RUN);
    }
    private static void frameCamera(){
        if(!c().hasPose())return;
        AABB box=new AABB(target.position(),target.position());
        for(var p:c().poses())if(!(AMBUSH||ARENA)||p.center().y>=65)
            box=box.minmax(new AABB(p.center(),p.center()));
        Vec3 center=box.getCenter();double radius=Math.max(20,Math.max(box.getXsize(),box.getZsize())*.5+6);
        Vec3 eye=center.add(radius*1.5,radius+8,radius*1.7);
        if(ARENA){
            if(pressureAt==0){
                center=targetOrigin.add(0,1.5,5);
                double scale=c().action()==NagaAction.ROAR?32:Math.max(20,radius);
                eye=center.add(scale*.92,scale*1.67,-scale*1.28);
            }else{
                center=new Vec3(center.x,67,center.z);
                eye=center.add(radius*.92,radius*1.38,-radius*1.38);
            }
        }
        if(AMBUSH){
            double lift=AIR_REFUGE?view.equals("side")?29:10:0;
            center=new Vec3(center.x,66.5+lift*.43,center.z);
            eye=view.equals("side")?center.add(radius*1.62+lift*.75,7,radius*.48):center.add(0,radius*1.93+lift,-7);
        }
        Vec3 d=center.subtract(eye);
        observer.teleportTo(observer.serverLevel(),eye.x,eye.y-observer.getEyeHeight(),eye.z,
                (float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
        observer.getAbilities().flying=true;observer.onUpdateAbilities();
    }
    private static void tickArena(){
        var combat=c();
        if(pressureAt==0&&tick>=ARENA_GROUND_TICKS&&(combat.action()==NagaAction.ADVANCE||!combat.busy())){
            pressureAt=tick;
            target.setPos(naga.position().add(NagaRig.forward(combat.facing()).scale(14)));
            target.setDeltaMovement(Vec3.ZERO);target.setTarget(naga);
            for(int i=0;i<3;i++){
                naga.invulnerableTime=0;
                naga.hurt(naga.damageSources().mobAttack(target),naga.getMaxHealth()*.052F);
            }
        }
        if(combat.action()==NagaAction.AIR_HUNT&&arenaSequence!=combat.sequence()){
            arenaSequence=combat.sequence();arenaFlightCount++;
        }
        if(arenaFlightCount==1&&combat.action()==NagaAction.EMERGE&&!arenaPursued&&combat.air().exitTell()!=null){
            arenaPursued=true;
            target.setPos(combat.air().exitTell().add(2,0,0));
            target.setDeltaMovement(Vec3.ZERO);target.setTarget(naga);
            frameCamera();
        }
        if(tick%28==0)frameCamera();
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||naga==null||!ready||tick>=END)return;tick++;
        if(tick==1)naga.setNoAi(false);
        if(ONLY.isEmpty()&&tick==1600)create("obstacle");
        if(ONLY.isEmpty()&&tick==3200)create("courtyard");
        if(stage.equals("orbit")) {
            target.setPos(targetOrigin.add(14*Math.sin(tick*.014),0,12+14*Math.cos(tick*.014)));
            target.setDeltaMovement(Vec3.ZERO);
        }
        if(ARENA)tickArena();
        if(AMBUSH){
            int local=(tick-1)%AMBUSH_TAKE+1;
            if(local==1){
                view=tick==1?"top":"side";pressureAt=0;
                if(tick>1)create(ONLY);
                frameCamera();
            }
            if(pressureAt==0){
                target.setPos(targetOrigin.add(14+2*Math.sin(local*.022),0,32));
                target.setDeltaMovement(Vec3.ZERO);
                if(local>=235&&c().action()==NagaAction.ADVANCE||local==300){
                    pressureAt=local;
                    double lift=AIR_REFUGE?view.equals("side")?29:10:0;
                    target.setPos(naga.position().add(NagaRig.forward(c().facing()).scale(AIR_REFUGE?11:14)).add(0,lift,0));
                    for(int i=0;i<3;i++){
                        naga.invulnerableTime=0;
                        naga.hurt(naga.damageSources().mobAttack(target),naga.getMaxHealth()*.052F);
                    }
                    target.setDeltaMovement(Vec3.ZERO);
                }
            }
            if(local%35==0)frameCamera();
        }
        if(tick%200==0){frameCamera();System.out.println("NAGA_TERRAIN_VISUAL "+stage+" tick="+tick+" action="+c().action()+" hp="+target.getHealth());}
        if(tick%4==0||AMBUSH||ARENA){
            var data=new LinkedHashMap<String,Object>();data.put("run",RUN);data.put("tick",tick);data.put("stage",stage);data.put("action",c().action().name());
            data.put("root",new double[]{naga.getX(),naga.getY(),naga.getZ()});data.put("hp",target.getHealth());
            data.put("age",c().age());data.put("sequence",c().sequence());data.put("view",view);
            data.put("hidden",c().hidden());data.put("captured",c().air().capturedCount());data.put("floor",65);
            data.put("headYaw",c().poses().get(0).yaw());data.put("headPitch",c().poses().get(0).pitch());
            data.put("countered",c().air().countered());
            var path=c().air().path();
            if(path!=null&&c().action()==NagaAction.AIR_HUNT){
                data.put("impactAge",path.impactAge());
                data.put("landing",new double[]{path.end().x,path.end().y,path.end().z});
            }
            Vec3 exit=c().action()==NagaAction.REFUGE?c().air().exitTell():null;
            if(exit!=null)data.put("exit",new double[]{exit.x,exit.y,exit.z});
            data.put("parts",c().poses().stream().map(p->new double[]{p.center().x,p.center().y,p.center().z}).toList());
            data.put("supported",c().subterranean()||NagaTerrain.clear(naga,c().poses(),true));data.put("replans",c().routeReplans());
            data.put("rejections",c().rejectedMoves());
            if(ARENA){
                data.put("maxHealth",naga.getMaxHealth());data.put("headExposed",c().headExposed());
                data.put("rearReleases",c().rearReleases());
                if(c().action()==NagaAction.ROAR)data.put("roarRadius",NagaRoar.radius(c().age()));
            }
            frames.add(data);
        }
        if(tick==END)completed=List.copyOf(frames);
    }
    @Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID,value=Dist.CLIENT)
    public static final class Client{
        private static int last=-1;private static boolean saved;private static final List<Object> shots=new ArrayList<>();
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
            var mc=Minecraft.getInstance();if(event.phase!=TickEvent.Phase.END||mc.player==null||mc.level==null||mc.screen!=null||saved||naga==null)return;
            ready=true;mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;mc.options.fov().set(50);mc.options.framerateLimit().set(60);
            mc.options.tutorialStep=TutorialSteps.NONE;mc.getTutorial().stop();
            int now=tick,spacing=ARENA?2:AMBUSH?4:8;
            if(now>=24&&now<END-4&&now%spacing==0&&now!=last){
                last=now;String file=OUTPUT+"-"+RUN+"-%04d.png".formatted(now);
                var observed=mc.level.getEntity(naga.getId());
                var client=observed instanceof WonderlandNaga clientNaga?clientNaga.twilightWonderland$combat():null;
                shots.add(Map.of("run",RUN,"tick",now,"stage",stage,"view",view,"file",file,
                        "clientHidden",client!=null&&client.hidden(),"clientAction",client==null?"unknown":client.action().name(),
                        "clientAge",client==null?-1:client.age()));
                Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),m->{});
            }
            if(!completed.isEmpty()){
                saved=true;try{var dir=mc.gameDirectory.toPath();Files.writeString(dir.resolve(OUTPUT+"-server.json"),new Gson().toJson(completed));
                    Files.writeString(dir.resolve(OUTPUT+"-captures.json"),new Gson().toJson(shots));}catch(Exception e){throw new IllegalStateException(e);}
                System.out.println("NAGA_TERRAIN_VISUAL_DONE");mc.stop();
            }
        }
    }
}
