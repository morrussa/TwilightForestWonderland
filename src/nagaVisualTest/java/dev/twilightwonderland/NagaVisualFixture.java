package dev.twilightwonderland;

import dev.twilightwonderland.combat.naga.*;
import dev.twilightwonderland.client.naga.NagaGeoRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaVisualFixture {
    private static Naga naga;
    private static Naga second;
    private static Cow target;
    private static ServerPlayer observer;
    private static int age;
    private static final boolean AIR_TEST = Boolean.getBoolean("naga.burrow.visual");
    private static int airShots, airFrames;
    private static final int[] AIR_SHOTS = {75, 115, 148, 165, 184, 205, 218, 232, 366,
            415, 448, 465, 505, 532, 666, 848, 865, 905, 915, 932, 1066, 1420};
    private static final String[] AIR_LABELS = {"ready", "vertical-dive", "vertical-underground", "vertical-warning",
            "vertical-rise", "vertical-caught", "vertical-carry", "vertical-slam", "vertical-recover",
            "diagonal-dive", "diagonal-underground", "diagonal-warning", "diagonal-caught",
            "diagonal-slam", "diagonal-recover", "turn-dive", "turn-warning",
            "turn-caught", "turn-carry", "turn-slam", "turn-recover", "automatic-repeat"};
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var level = player.serverLevel();
        // Only this explicitly opted-in, disposable fixture arena is reset.
        for (var old : level.getEntitiesOfClass(Naga.class, new AABB(70, 60, 70, 130, 90, 130))) old.discard();
        for (var old : level.getEntitiesOfClass(Cow.class, new AABB(70, 60, 70, 130, 90, 130)))
            if (old.isNoAi() && old.isInvulnerable()) old.discard();
        observer = player;
        level.setDayTime(6000);
        level.setWeatherParameters(0, 100000, false, false);
        for (int x = 55; x <= 145; x++) for (int z = 55; z <= 145; z++) {
            level.setBlock(new BlockPos(x, 64, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            for (int y = 65; y < (AIR_TEST ? 112 : 85); y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 116, 75, 126, 148, 16);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        naga = TFEntities.NAGA.get().create(level);
        naga.moveTo(100, 65, 100, 0, 0);
        naga.setNoAi(true);
        level.addFreshEntity(naga);
        target = EntityType.COW.create(level);
        target.moveTo(100, 65, 112, 0, 0);
        target.setNoAi(true); target.setInvulnerable(true);
        level.addFreshEntity(target);
        naga.setTarget(target);
        if (AIR_TEST) {
            target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40);
            target.setHealth(40);
            target.setNoGravity(true);
            target.setInvulnerable(false);
            target.setPos(103, 89, 102);
            aimCamera(new Vec3(120, 78, 130), new Vec3(101, 74, 100));
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || naga == null || naga.isRemoved()) return;
        age++;
        NagaCombat c = ((NagaAccess) naga).twilightWonderland$combat();
        if (AIR_TEST) { tickAir(c); return; }
        if (age == 100) c.start(NagaAction.BITE);
        if (age == 170) c.start(NagaAction.TAIL);
        if (age == 250) c.start(NagaAction.SCATTER);
        if (age == 330) c.start(NagaAction.RESONATE);
        if (age == 410) c.start(NagaAction.COIL);
        if (age == 520) c.stagger();
        if (age == 580) {
            c.start(NagaAction.IDLE);
            for (int hit = 0; hit < 11; hit++) {
                naga.invulnerableTime = 0;
                naga.hurt(naga.damageSources().generic(), naga.getMaxHealth() * 0.08F);
            }
            if (c.count() != 12) throw new IllegalStateException("Head-only damage shed a segment");
            System.out.println("NAGA_TAIL head-only intact at health=" + naga.getHealth());
        }
        if (age == 640) {
            naga.setHealth(naga.getMaxHealth());
            naga.invulnerableTime = 0;
            naga.getParts()[7].hurt(naga.damageSources().generic(), NagaTailState.threshold(naga.getMaxHealth()) * 1.6F);
            if (c.count() != 7) throw new IllegalStateException("Body hit did not sever at section eight");
            System.out.println("NAGA_TAIL severed at eight; count=" + c.count());
        }
        if (age == 700) lookAtStump();
        if (age == 750) {
            naga.setHealth(naga.getMaxHealth());
            if (c.count() != 7) throw new IllegalStateException("Healing regrew tail");
        }
        if (age == 810) {
            naga.invulnerableTime = 0;
            naga.getParts()[3].hurt(naga.damageSources().generic(), NagaTailState.threshold(naga.getMaxHealth()) * 1.6F);
            System.out.println("NAGA_TAIL second cut; count=" + c.count());
        }
        if (age == 870) lookAtStump();
        if (age == 950) {
            second = TFEntities.NAGA.get().create(naga.level());
            second.moveTo(117, 65, 99, 30, 0);
            second.setNoAi(true);
            naga.level().addFreshEntity(second);
            second.setTarget(target);
            observer.teleportTo(observer.serverLevel(), 128, 81, 138, 150, 20);
            observer.getAbilities().flying = true;
            observer.onUpdateAbilities();
        }
        if (age == 990) ((NagaAccess) second).twilightWonderland$combat().start(NagaAction.BITE);
        if (age == 1110) {
            second.discard();
            naga.setHealth(naga.getMaxHealth());
            c.start(NagaAction.IDLE);
            lookAtStump();
        }
        if (age == 1210) naga.hurt(naga.damageSources().genericKill(), Float.MAX_VALUE);
        if (age >= 100 && c.busy() && naga.isAlive()) c.tickDecision();
        if (second != null && second.isAlive()) {
            var other = ((NagaAccess) second).twilightWonderland$combat();
            if (other.busy()) other.tickDecision();
        }
    }
    private static void aimCamera(Vec3 eye, Vec3 point) {
        Vec3 delta=point.subtract(eye);
        observer.teleportTo(observer.serverLevel(),eye.x,eye.y-observer.getEyeHeight(),eye.z,
                (float)Math.toDegrees(Math.atan2(-delta.x,delta.z)),
                (float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance())));
        observer.getAbilities().flying=true;
        observer.onUpdateAbilities();
    }
    private static void tickAir(NagaCombat c) {
        if(age==100)c.start(NagaAction.BURROW_DIAGONAL);
        if(age==100)aimCamera(new Vec3(127,83,136),new Vec3(104,78,101));
        if(age==380 || age==750) {
            naga.discard();
            naga=TFEntities.NAGA.get().create(observer.serverLevel());
            naga.moveTo(100,65,100,0,0);
            naga.setNoAi(true);
            observer.serverLevel().addFreshEntity(naga);
            naga.setTarget(target);
            c=((NagaAccess)naga).twilightWonderland$combat();
            target.setPos(age==380?112:115,89,100);
            target.setHealth(target.getMaxHealth());
            target.invulnerableTime=0;
            aimCamera(new Vec3(120,78,130),new Vec3(103,73,100));
        }
        if(age==400)c.start(NagaAction.BURROW_DIAGONAL);
        if(age>=470&&age<490&&!target.isPassenger())target.setPos(target.getX(),target.getY(),target.getZ()+0.12);
        if(age==465)aimCamera(new Vec3(135,85,135),new Vec3(112,80,100));
        if(age==800)c.start(NagaAction.BURROW_TURN);
        if(age==865)aimCamera(new Vec3(135,85,135),new Vec3(112,80,100));
        if(age==1080) {
            naga.discard();
            naga=TFEntities.NAGA.get().create(observer.serverLevel());
            naga.moveTo(100,65,100,0,0);
            observer.serverLevel().addFreshEntity(naga);
            naga.setTarget(target);
            c=((NagaAccess)naga).twilightWonderland$combat();
            target.setPos(112,89,100);
            target.setInvulnerable(true);
            target.setHealth(target.getMaxHealth());
            naga.setNoAi(false);
        }
        if(naga.isNoAi() && c.busy())c.tickDecision();
        if(age%40==0)System.out.println("NAGA_AIR fixture="+age+" action="+c.action()+" age="+c.age()
                +" head="+(c.poses().isEmpty()?"none":c.poses().get(0).center())+" abort="+c.burrowFailure()
                +" holding="+c.holding()+" victimHealth="+target.getHealth());
    }
    private static void lookAtStump() {
        var c = ((NagaAccess) naga).twilightWonderland$combat();
        var pose = c.poses().get(c.count());
        double yaw = Math.toRadians(pose.yaw()), pitch = Math.toRadians(pose.pitch());
        Vec3 back = new Vec3(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), -Math.cos(yaw) * Math.cos(pitch));
        Vec3 eye = pose.center().add(back.scale(10)).add(2, 3, 0);
        Vec3 delta = pose.center().subtract(eye);
        observer.teleportTo(observer.serverLevel(), eye.x, eye.y - observer.getEyeHeight(), eye.z,
                (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        observer.getAbilities().flying = true;
        observer.onUpdateAbilities();
    }
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private static int shot;
        private static final int[] SHOTS = {80, 115, 197, 272, 360, 480, 530, 615, 650, 720, 780, 890, 1010, 1160, 1223, 1246};
        private static final String[] LABELS = {"idle", "bite", "tail", "scatter", "sonic", "coil", "stagger",
                "head-only-intact", "severed-falling", "stump", "healed-still-cut", "short-stump",
                "two-nagas", "cut-after-reload", "death", "death-hidden"};
        private static boolean reloaded, checkedRenderer;
        private static final java.util.List<Object> poseFrames=new java.util.ArrayList<>();
        private static boolean auditSaved;
        @SubscribeEvent public static void renderTick(TickEvent.RenderTickEvent event) {
            Minecraft mc=Minecraft.getInstance();
            if(!AIR_TEST||event.phase!=TickEvent.Phase.END||mc.level==null||naga==null
                    ||!(mc.level.getEntity(naga.getId()) instanceof Naga client)||age<90)return;
            var combat=((NagaAccess)client).twilightWonderland$combat();
            var pose=combat.renderPoses(event.renderTickTime);
            if(pose.isEmpty())return;
            java.util.List<Object> parts=new java.util.ArrayList<>();
            for(var p:pose){
                var q=NagaPoseSolver.orientation(p);
                parts.add(java.util.Map.of("p",new double[]{p.center().x,p.center().y,p.center().z},
                        "q",new double[]{q.x,q.y,q.z,q.w}));
            }
            poseFrames.add(java.util.Map.of("fixtureTick",age,"clientTime",client.tickCount+event.renderTickTime,
                    "action",combat.renderAction(event.renderTickTime).name(),"age",combat.renderAge(event.renderTickTime),
                    "holding",combat.holding(),"entity",client.getId(),"parts",parts,
                    "serverAge",((NagaAccess)naga).twilightWonderland$combat().age(),
                    "serverAction",((NagaAccess)naga).twilightWonderland$combat().action().name()));
        }
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
            Minecraft mc = Minecraft.getInstance();
            if (event.phase != TickEvent.Phase.END || mc.level == null || mc.player == null) return;
            mc.options.hideGui = true;
            mc.options.fov().set(50);
            if (!checkedRenderer && naga != null && mc.level.getEntity(naga.getId()) instanceof Naga clientNaga) {
                if (!(mc.getEntityRenderDispatcher().getRenderer(clientNaga) instanceof NagaGeoRenderer))
                    throw new IllegalStateException("Naga GeckoLib renderer was not registered");
                checkedRenderer = true;
                System.out.println("NAGA_GECKOLIB renderer verified");
            }
            if(AIR_TEST) {
                if(airShots<AIR_SHOTS.length && age>=AIR_SHOTS[airShots]) {
                    String name=AIR_LABELS[airShots++];
                    Screenshot.grab(mc.gameDirectory,"naga-worm-final-"+name+".png",mc.getMainRenderTarget(),
                            text->System.out.println("NAGA_AIR screenshot "+name));
                }
                if(age>=100 && age<=370 && age%2==0 && airFrames!=age) {
                    airFrames=age;
                    Screenshot.grab(mc.gameDirectory,"naga-worm-final-frame-"+String.format("%04d",age)+".png",mc.getMainRenderTarget(),text->{});
                }
                if(age>1660){
                    if(!auditSaved)try{
                        auditSaved=true;
                        java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve("naga-worm-final-render-frames.json"),
                                new com.google.gson.Gson().toJson(poseFrames));
                        System.out.println("NAGA_AIR audited-render-frames="+poseFrames.size());
                    }catch(java.io.IOException e){throw new IllegalStateException(e);}
                    mc.stop();
                }
                return;
            }
            if (!reloaded && age >= 1050) {
                reloaded = true;
                mc.reloadResourcePacks().thenRun(() -> System.out.println("NAGA_GECKOLIB resource reload complete"));
            }
            if (shot < SHOTS.length && age >= SHOTS[shot]) {
                String label = LABELS[shot++];
                Screenshot.grab(mc.gameDirectory, "naga-tail-v2-" + label + ".png", mc.getMainRenderTarget(),
                        text -> System.out.println("NAGA_VISUAL " + text.getString()));
            }
            if (age > 1290) mc.stop();
        }
    }
}
