package dev.twilightwonderland;

import com.google.gson.Gson;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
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

/** Disposable source-turn inspection. Never included in normal builds. */
@Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID)
public final class NagaTurnVisualFixture {
    private static final String RUN=Long.toString(System.currentTimeMillis());
    private static volatile int tick;
    private static volatile boolean clientReady;
    private static Naga naga;
    private static Cow target;
    private static ServerPlayer camera;
    private static boolean movedDuringTurn;
    private static final List<Object> serverFrames=new ArrayList<>();
    private static volatile List<Object> completed=List.of();
    private static NagaCombat combat(){return ((NagaAccess)naga).twilightWonderland$combat();}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer player))return;
        camera=player;var level=player.serverLevel();
        AABB area=new AABB(25,55,15,195,120,225);
        for(var e:level.getEntitiesOfClass(LivingEntity.class,area))
            if(e instanceof Naga||e instanceof Cow c&&c.isNoAi())e.discard();
        level.setDayTime(6000);level.setWeatherParameters(0,100000,false,false);
        for(int x=30;x<=190;x++)for(int z=20;z<=220;z++){
            level.setBlock(new BlockPos(x,64,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
            for(int y=65;y<=100;y++){
                var p=new BlockPos(x,y,z);
                if(!level.getBlockState(p).isAir())level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
            }
        }
        player.setGameMode(GameType.CREATIVE);
        naga=NagaEntities.WONDERLAND_NAGA.get().create(level);naga.setNoAi(true);naga.moveTo(100,65,120,0,0);level.addFreshEntity(naga);
        target=EntityType.COW.create(level);target.setNoAi(true);target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);target.moveTo(100,65,128,0,0);level.addFreshEntity(target);naga.setTarget(target);
        System.out.println("NAGA_TURN_RUN="+RUN);
    }
    private static void camera(Vec3 eye,Vec3 point){
        Vec3 d=point.subtract(eye);
        camera.teleportTo(camera.serverLevel(),eye.x,eye.y-camera.getEyeHeight(),eye.z,
                (float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
        camera.getAbilities().flying=true;camera.onUpdateAbilities();
    }
    private static void frame(){
        var c=combat();if(!c.hasPose())return;
        AABB box=new AABB(naga.position(),target.position());
        for(var p:c.poses())box=box.minmax(new AABB(p.center(),p.center()));
        Vec3 middle=box.getCenter();double size=Math.max(17,Math.max(box.getXsize(),box.getZsize())*.5+6);
        camera(middle.add(size*1.35,size*.85+5,size*1.5),middle);
    }
    private static void start(NagaAction a){System.out.println("NAGA_TURN_START "+tick+" "+a+" accepted="+combat().start(a));}
    private static void reset(){
        naga.setNoAi(true);combat().cleanUp();
        CompoundTag saved=new CompoundTag();combat().saveTail(saved);saved.putBoolean("WonderlandNagaOpened",true);
        naga.moveTo(100,65,120,0,0);combat().loadTail(saved);combat().updateBody();
        target.setPos(100,65,128);naga.setTarget(target);
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||naga==null||!clientReady||tick>=1840)return;
        tick++;
        if(tick==20)frame();
        if(tick==60){start(NagaAction.TURN_LEFT);frame();}
        if(tick==250){start(NagaAction.TURN_RIGHT);frame();}
        if(tick==440){reset();frame();}
        if(tick==480)start(NagaAction.TAIL);
        if(tick==820){
            target.setPos(naga.position().add(NagaRig.forward(naga.getYRot()).scale(5.5)));
            start(NagaAction.BITE);frame();
        }
        if(tick==1000){reset();target.setPos(combat().anchor().add(NagaRig.forward(135).scale(18)));frame();}
        if(tick==1040)naga.setNoAi(false);
        if(tick>=1040&&combat().action().turning()&&combat().age()==70&&!movedDuringTurn){
            movedDuringTurn=true;target.setPos(combat().anchor().add(NagaRig.forward(-90).scale(20)));
            System.out.println("NAGA_TURN_TARGET_MOVED tick="+tick);
        }
        if(tick==1640)naga.setNoAi(true);
        if(tick==1100||tick==1250||tick==1450||tick==1650)frame();
        var c=combat();
        if(tick%2==0&&c.hasPose()){
            var row=new LinkedHashMap<String,Object>();
            row.put("run",RUN);row.put("tick",tick);row.put("action",c.action().name());row.put("age",c.age());row.put("sequence",c.sequence());
            row.put("phase",c.action().phase(c.age()));row.put("facing",c.facing());row.put("recovering",c.recovering());
            row.put("parts",c.poses().stream().map(p->new double[]{p.center().x,p.center().y,p.center().z,p.yaw(),p.pitch()}).toList());
            row.put("root",new double[]{naga.getX(),naga.getY(),naga.getZ()});
            row.put("supported",c.subterranean()||NagaTerrain.clear(naga,c.poses(),true));row.put("targetHealth",target.getHealth());
            row.put("target",new double[]{target.getX(),target.getY(),target.getZ()});serverFrames.add(row);
        }
        if(tick%200==0)System.out.println("NAGA_TURN tick="+tick+" action="+c.action()+" age="+c.age()+" heading="+c.facing()+" hp="+target.getHealth());
        if(tick==1840)completed=List.copyOf(serverFrames);
    }
    @Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID,value=Dist.CLIENT)
    public static final class Client {
        private static int lastShot=-1;
        private static boolean saved;
        private static final List<Object> shots=new ArrayList<>(),frames=new ArrayList<>();
        @SubscribeEvent public static void render(TickEvent.RenderTickEvent event){
            var mc=Minecraft.getInstance();
            if(event.phase!=TickEvent.Phase.END||saved||naga==null||mc.level==null||!(mc.level.getEntity(naga.getId()) instanceof Naga n))return;
            var c=((NagaAccess)n).twilightWonderland$combat();
            frames.add(Map.of("run",RUN,"tick",tick,"action",c.action().name(),"age",c.renderAge(event.renderTickTime),
                    "parts",c.renderPoses(event.renderTickTime).stream().map(p->new double[]{p.center().x,p.center().y,p.center().z,p.yaw(),p.pitch()}).toList()));
        }
        @SubscribeEvent public static void client(TickEvent.ClientTickEvent event){
            var mc=Minecraft.getInstance();
            if(event.phase!=TickEvent.Phase.END||mc.level==null||mc.player==null||naga==null||saved)return;
            if(mc.screen!=null)return;
            clientReady=true;
            mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;mc.options.fov().set(48);mc.options.framerateLimit().set(60);
            int capture=tick;
            if(capture>=28&&capture<1838&&capture%3==0&&capture!=lastShot&&mc.level.getEntity(naga.getId()) instanceof Naga n){
                lastShot=capture;var c=((NagaAccess)n).twilightWonderland$combat();
                String file="naga-turn-"+RUN+"-%04d.png".formatted(capture);
                shots.add(Map.of("run",RUN,"tick",capture,"file",file,"action",c.action().name(),"age",c.age(),"phase",c.action().phase(c.age())));
                Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),message->{});
            }
            if(!completed.isEmpty()){
                saved=true;
                try{
                    var dir=mc.gameDirectory.toPath();var gson=new Gson();
                    Files.writeString(dir.resolve("naga-turn-server.json"),gson.toJson(completed));
                    Files.writeString(dir.resolve("naga-turn-client.json"),gson.toJson(frames));
                    Files.writeString(dir.resolve("naga-turn-captures.json"),gson.toJson(shots));
                }catch(Exception e){throw new IllegalStateException(e);}
                System.out.println("NAGA_TURN_DONE renderFrames="+frames.size());mc.stop();
            }
        }
    }
}
