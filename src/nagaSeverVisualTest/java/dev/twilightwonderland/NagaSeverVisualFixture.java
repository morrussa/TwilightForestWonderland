package dev.twilightwonderland;

import com.google.gson.Gson;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.*;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;
import java.nio.file.Files;
import java.util.*;

@Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID)
public final class NagaSeverVisualFixture {
    private static final String RUN=Long.toString(System.currentTimeMillis());
    private static Naga naga;private static Cow target;private static ServerPlayer player;
    private static volatile int tick;private static volatile boolean ready;
    private static final List<Object> frames=new ArrayList<>();
    private static volatile List<Object> completed=List.of();
    private static NagaCombat c(){return ((NagaAccess)naga).twilightWonderland$combat();}
    private static List<NagaRemnant> pieces(){return player.serverLevel().getEntitiesOfClass(NagaRemnant.class,new AABB(40,50,20,180,110,210))
            .stream().filter(p->p.isAlive()&&naga.getUUID().equals(p.encounter())).sorted(Comparator.comparingInt(NagaRemnant::first)).toList();}
    private static void spawn(){
        naga=NagaEntities.WONDERLAND_NAGA.get().create(player.serverLevel());naga.setNoAi(true);naga.moveTo(100,65,110,0,0);player.serverLevel().addFreshEntity(naga);
        naga.setTarget(target);naga.startSeenByPlayer(player);
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;player=p;var level=p.serverLevel();
        for(var old:level.getEntitiesOfClass(LivingEntity.class,new AABB(20,40,0,210,130,230)))
            if(old instanceof Naga||old instanceof NagaRemnant||old instanceof Cow cow&&cow.isNoAi())old.discard();
        for(int x=50;x<=160;x++)for(int z=40;z<=180;z++){
            level.setBlock(new BlockPos(x,64,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
            for(int y=65;y<=100;y++){var pos=new BlockPos(x,y,z);if(!level.getBlockState(pos).isAir())level.setBlock(pos,Blocks.AIR.defaultBlockState(),2);}
        }
        level.setDayTime(6000);level.setWeatherParameters(0,100000,false,false);p.setGameMode(GameType.CREATIVE);
        target=EntityType.COW.create(level);target.setNoAi(true);target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        target.setHealth(500);target.moveTo(100,65,115.5,180,0);level.addFreshEntity(target);spawn();
        camera(new Vec3(129,83,139),new Vec3(100,68,105));System.out.println("NAGA_SEVER_RUN="+RUN);
    }
    private static void camera(Vec3 eye,Vec3 at){
        Vec3 d=at.subtract(eye);player.teleportTo(player.serverLevel(),eye.x,eye.y-player.getEyeHeight(),eye.z,
                (float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
        player.getAbilities().flying=true;player.onUpdateAbilities();
    }
    private static void cutCamera(NagaCombat.PartPose pose,boolean front){
        Vec3 forward=NagaRig.forward(pose.yaw()).scale(front?1:-1);
        Vec3 at=pose.center().add(forward.scale(2.5));
        camera(at.add(forward.scale(8)).add(NagaRig.forward(pose.yaw()+90).scale(3)).add(0,2.5,0),at);
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!ready||naga==null||tick>=1120)return;tick++;
        if(tick==60){c().hurtPart(naga.damageSources().playerAttack(player),151,11);System.out.println("NAGA_SEVER fan count="+c().count());}
        if(tick==155)cutCamera(c().poses().get(c().count()),false);
        if(tick==210){target.setPos(naga.position().add(0,0,5.5));c().start(NagaAction.BITE);}
        if(tick==320){naga.discard();spawn();target.setPos(100,65,115.5);camera(new Vec3(128,83,137),new Vec3(100,68,105));}
        if(tick==360||tick==380||tick==400||tick==420){
            c().hurtPart(naga.damageSources().playerAttack(player),40,5);
            System.out.println("NAGA_SEVER structural tick="+tick+" broken="+c().dismembered());
            if(c().dismembered())naga.setNoAi(false);
        }
        if(tick==505&&!pieces().isEmpty())cutCamera(pieces().get(0).poses().get(pieces().get(0).poses().size()-1),false);
        if(tick==580)camera(new Vec3(126,80,135),new Vec3(100,66,105));
        if(tick==630&&!pieces().isEmpty()){
            var head=pieces().get(0);Vec3 cut=head.poses().get(2).center();
            head.hurt(new DamageSource(naga.damageSources().generic().typeHolder(),cut),151);
            System.out.println("NAGA_SEVER recut pieces="+pieces().size());
        }
        if(tick==760||tick==880||tick==1000){
            if(!pieces().isEmpty())pieces().get(0).hurt(naga.damageSources().playerAttack(player),10000);
            System.out.println("NAGA_SEVER kill tick="+tick+" alive="+naga.isAlive()+" pieces="+pieces().size());
        }
        if(tick%2==0){
            var row=new LinkedHashMap<String,Object>();row.put("run",RUN);row.put("tick",tick);row.put("broken",c().dismembered());
            row.put("bossAlive",naga.isAlive());row.put("count",c().count());row.put("hasFan",c().hasTailFan());row.put("action",c().action().name());
            row.put("targetHealth",target.getHealth());row.put("progress",c().battleProgress());row.put("remaining",c().remainingRemnants());
            row.put("pieces",pieces().stream().map(p->Map.of("first",p.first(),"last",p.last(),"health",p.getHealth(),"front",p.frontCut(),"back",p.backCut(),
                    "points",p.poses().stream().map(q->new double[]{q.center().x,q.center().y,q.center().z}).toList())).toList());frames.add(row);
        }
        if(tick==1120)completed=List.copyOf(frames);
    }
    @Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID,value=Dist.CLIENT)
    public static final class Client {
        private static int shot=-1;private static boolean saved;private static final List<Object> captures=new ArrayList<>();
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
            var mc=Minecraft.getInstance();
            if(event.phase!=TickEvent.Phase.END||mc.level==null||mc.player==null||mc.screen!=null||naga==null||saved)return;
            ready=true;mc.options.hideGui=false;mc.options.pauseOnLostFocus=false;mc.options.fov().set(50);mc.options.framerateLimit().set(60);
            mc.options.tutorialStep=TutorialSteps.NONE;mc.getTutorial().stop();
            int now=tick;
            if(now>=30&&now<1118&&now%4==0&&now!=shot){
                shot=now;String file="naga-sever-"+RUN+"-%04d.png".formatted(now);
                captures.add(Map.of("run",RUN,"tick",now,"file",file));Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),message->{});
            }
            if(!completed.isEmpty()){
                saved=true;
                try{var dir=mc.gameDirectory.toPath();Files.writeString(dir.resolve("naga-sever-server.json"),new Gson().toJson(completed));
                    Files.writeString(dir.resolve("naga-sever-captures.json"),new Gson().toJson(captures));}
                catch(Exception e){throw new IllegalStateException(e);}
                System.out.println("NAGA_SEVER_DONE");mc.stop();
            }
        }
    }
}
