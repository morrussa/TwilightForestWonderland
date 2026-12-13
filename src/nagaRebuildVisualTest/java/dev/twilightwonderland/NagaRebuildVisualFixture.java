package dev.twilightwonderland;

import com.google.gson.Gson;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.nbt.CompoundTag;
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
import java.util.*;
import java.nio.file.Files;

/** Disposable, opt-in arena. Not compiled into the normal mod. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaRebuildVisualFixture {
    private static final String RUN = Long.toString(System.currentTimeMillis());
    private static volatile int tick;
    private static Naga naga;
    private static Cow target;
    private static Zombie shield;
    private static Cow aerialExtra;
    private static boolean airPlaced,counterPlaced;
    private static ServerPlayer observer;
    private static final List<Object> serverFrames = new ArrayList<>();
    private static volatile List<Object> completedServerFrames = List.of();
    private static NagaCombat combat() { return ((NagaAccess) naga).twilightWonderland$combat(); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        observer = player;
        var level = player.serverLevel();
        for (var old : level.getEntitiesOfClass(Naga.class, new AABB(40, 60, 30, 175, 112, 190))) old.discard();
        for (var old : level.getEntitiesOfClass(Cow.class, new AABB(40, 60, 30, 175, 112, 190))) if (old.isNoAi()) old.discard();
        for (var old : level.getEntitiesOfClass(Zombie.class, new AABB(40, 60, 30, 175, 112, 190))) if (old.isNoAi()) old.discard();
        level.setDayTime(6000); level.setWeatherParameters(0, 100000, false, false);
        for (int x = 50; x <= 160; x++) for (int z = 40; z <= 180; z++) {
            level.setBlock(new BlockPos(x, 64, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            for (int y = 65; y <= 100; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        player.setGameMode(GameType.CREATIVE);
        naga = NagaEntities.WONDERLAND_NAGA.get().create(level);
        naga.setNoAi(true); naga.moveTo(100, 65, 110, 0, 0); level.addFreshEntity(naga);
        target = EntityType.COW.create(level); target.setNoAi(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); target.setHealth(1000);
        target.moveTo(100, 65, 114.5, 0, 0); level.addFreshEntity(target); naga.setTarget(target);
        shield = EntityType.ZOMBIE.create(level); shield.setNoAi(true); shield.setInvulnerable(true);
        shield.moveTo(105, 65, 117, 180, 0);
        shield.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        shield.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD)); level.addFreshEntity(shield);
        shield.startUsingItem(InteractionHand.OFF_HAND);
        camera(new Vec3(132, 84, 143), new Vec3(100, 69, 99));
        System.out.println("NAGA_REBUILD_RUN=" + RUN);
    }
    private static void camera(Vec3 eye, Vec3 point) {
        Vec3 delta = point.subtract(eye);
        observer.teleportTo(observer.serverLevel(), eye.x, eye.y - observer.getEyeHeight(), eye.z,
                (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        observer.getAbilities().flying = true; observer.onUpdateAbilities();
    }
    private static void frameBody() {
        if (!combat().hasPose()) return;
        AABB bounds = new AABB(naga.position(), naga.position());
        for (var part : combat().poses()) bounds = bounds.minmax(new AABB(part.center(), part.center()));
        bounds = bounds.minmax(target.getBoundingBox());
        Vec3 center = bounds.getCenter();
        double radius = Math.max(14, Math.max(bounds.getXsize(), bounds.getZsize()) * .5 + 5);
        camera(center.add(radius * 1.8, radius * 1.25 + 4, radius * 2.0), center);
    }
    private static void begin(NagaAction action) {
        System.out.println("NAGA_REBUILD_START " + action + " accepted=" + combat().start(action));
    }
    private static void resetArena(){
        combat().cleanUp();
        CompoundTag saved=new CompoundTag();combat().saveTail(saved);
        naga.moveTo(100,65,110,0,0);combat().loadTail(saved);combat().updateBody();
        target.stopRiding();target.setNoGravity(false);target.setPos(100,65,116);
        if(aerialExtra!=null)aerialExtra.discard();
    }
    private static void aerialTargets(boolean counter){
        var path=combat().air().path();
        target.setPos(path.at(counter?.23:.35).add(0,-.5,0));target.setNoGravity(true);
        if(counter){
            shield=EntityType.ZOMBIE.create(observer.serverLevel());shield.setNoAi(true);shield.setNoGravity(true);
            shield.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.NETHERITE_HELMET));
            shield.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
            shield.setPos(path.at(.56).add(0,-.6,0));observer.serverLevel().addFreshEntity(shield);
            shield.startUsingItem(InteractionHand.OFF_HAND);
            Vec3 direction=path.at(.52).subtract(shield.position());
            float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
            shield.setYRot(yaw);shield.setYHeadRot(yaw);shield.yBodyRot=yaw;
        }else{
            aerialExtra=EntityType.COW.create(observer.serverLevel());aerialExtra.setNoAi(true);aerialExtra.setNoGravity(true);
            aerialExtra.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);aerialExtra.setHealth(500);
            aerialExtra.setPos(path.at(.57).add(0,-.5,0));observer.serverLevel().addFreshEntity(aerialExtra);
        }
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || naga == null || observer == null || tick >= 3220) return;
        tick++;
        if (tick == 60) begin(NagaAction.ROAR);
        if (tick == 190) { shield.discard(); target.setPos(naga.position().add(0, 0, 5.5)); begin(NagaAction.BITE); }
        if (tick == 320) { target.setPos(naga.position().add(0,0,5.5)); begin(NagaAction.DOUBLE_BITE); }
        if (tick == 470) begin(NagaAction.TAIL);
        if(tick==770){target.setPos(naga.position().add(0,0,9));begin(NagaAction.SCATTER);}
        if(tick==865){
            var scales=observer.serverLevel().getEntitiesOfClass(ResonantScale.class,naga.getBoundingBox().inflate(45));
            if(!scales.isEmpty()){
                Vec3 p=scales.get(0).position();scales.get(0).hurt(observer.damageSources().playerAttack(observer),1);
                camera(p.add(6,4,6),p.add(0,.6,0));
            }
        }
        if(tick==890){frameBody();begin(NagaAction.RESONATE);}
        if(tick==1010){target.setPos(naga.position().add(0,0,20));begin(NagaAction.CHARGE);frameBody();}
        if(tick==1160)resetArena();
        if(tick==1200){
            target.setNoGravity(true);target.setPos(100,79,126);begin(NagaAction.BURROW);
            camera(new Vec3(139,94,151),new Vec3(100,75,118));
        }
        if(tick>=1200&&tick<1500&&!airPlaced&&combat().action()==NagaAction.AIR_HUNT){
            airPlaced=true;aerialTargets(false);
        }
        if(tick==1640)resetArena();
        if(tick==1680){
            target.setNoGravity(true);target.setPos(100,79,126);begin(NagaAction.BURROW);
            camera(new Vec3(139,94,151),new Vec3(100,75,118));
        }
        if(tick>=1680&&tick<2000&&!counterPlaced&&combat().action()==NagaAction.AIR_HUNT){
            counterPlaced=true;aerialTargets(true);
        }
        if(tick==2120){if(shield!=null)shield.discard();resetArena();}
        if(tick==2160){target.setNoGravity(true);target.setPos(106,80,126);naga.setNoAi(false);}
        if(tick>2160&&tick<3050&&!target.isPassenger()){target.setPos(106,80,126);target.setDeltaMovement(Vec3.ZERO);}
        if(tick==3060){naga.setNoAi(true);combat().cancel();}
        var c = combat();
        if (shield.isAlive() && c.action() == NagaAction.ROAR && c.age() <= NagaAction.ROAR.eventTick()) {
            Vec3 direction = NagaRoar.mouth(c.poses().get(0)).subtract(shield.position());
            float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            shield.setYRot(yaw); shield.setYHeadRot(yaw); shield.yBodyRot = yaw;
        }
        if(tick==25)frameBody();
        if (tick % 2 == 0 && c.hasPose()) {
            List<double[]> parts = c.poses().stream().map(p -> new double[]{p.center().x, p.center().y, p.center().z, p.yaw(), p.pitch()}).toList();
            var frame=new LinkedHashMap<String,Object>(Map.of("run", RUN, "tick", tick, "action", c.action().name(), "age", c.age(),
                    "phase", c.recovering() ? "interrupted" : c.action().phase(c.age()),
                    "root", new double[]{naga.getX(), naga.getY(), naga.getZ()}, "parts", parts,
                    "supported", c.subterranean()||NagaTerrain.clear(naga, c.poses(), true), "targetHealth", target.getHealth()));
            frame.put("fan",c.fan());frame.put("captured",c.air().capturedCount());frame.put("countered",c.air().countered());
            frame.put("airborneTicks",c.airborneTicks());frame.put("targetRiding",target.isPassenger());
            serverFrames.add(frame);
        }
        if (tick % 100 == 0) System.out.println("NAGA_REBUILD tick=" + tick + " action=" + c.action() + " root=" + naga.position() + " hp=" + target.getHealth());
        if (tick == 3220) completedServerFrames = List.copyOf(serverFrames);
    }
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private static int lastShot = -1;
        private static boolean saved;
        private static final List<Object> captures = new ArrayList<>(), frames = new ArrayList<>();
        @SubscribeEvent public static void render(TickEvent.RenderTickEvent event) {
            var mc = Minecraft.getInstance();
            if (event.phase != TickEvent.Phase.END || saved || mc.level == null || naga == null
                    || !(mc.level.getEntity(naga.getId()) instanceof Naga n)) return;
            var c = ((NagaAccess) n).twilightWonderland$combat();
            var parts = c.renderPoses(event.renderTickTime).stream()
                    .map(p -> new double[]{p.center().x, p.center().y, p.center().z, p.yaw(), p.pitch()}).toList();
            if (!parts.isEmpty()) frames.add(Map.of("run", RUN, "tick", tick, "action", c.action().name(),
                    "age", c.renderAge(event.renderTickTime), "parts", parts, "sequence", c.sequence(),
                    "jaw", c.renderJaw(event.renderTickTime),"passengers",n.getPassengers().size()));
        }
        @SubscribeEvent public static void client(TickEvent.ClientTickEvent event) {
            var mc = Minecraft.getInstance();
            if (event.phase != TickEvent.Phase.END || mc.level == null || mc.player == null || naga == null) return;
            mc.options.hideGui = true; mc.options.pauseOnLostFocus = false;
            mc.options.fov().set(48); mc.options.framerateLimit().set(60);
            int captureTick = tick;
            if (captureTick >= 30 && captureTick <= 3216 && captureTick % 4 == 0 && captureTick != lastShot) {
                lastShot = captureTick;
                String file = "naga-rebuild-" + RUN + "-%04d.png".formatted(captureTick);
                var entity = mc.level.getEntity(naga.getId());
                if (!(entity instanceof Naga n)) return;
                var c = ((NagaAccess) n).twilightWonderland$combat();
                captures.add(Map.of("run", RUN, "tick", captureTick, "file", file, "action", c.action().name(),
                        "age", c.age(), "phase", c.recovering() ? "interrupted" : c.action().phase(c.age())));
                Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> {});
            }
            var serverSnapshot = completedServerFrames;
            if (!serverSnapshot.isEmpty() && !saved) {
                saved = true;
                try {
                    var directory = mc.gameDirectory.toPath();
                    Files.writeString(directory.resolve("naga-rebuild-server.json"), new Gson().toJson(serverSnapshot));
                    Files.writeString(directory.resolve("naga-rebuild-client.json"), new Gson().toJson(frames));
                    Files.writeString(directory.resolve("naga-rebuild-captures.json"), new Gson().toJson(captures));
                } catch (Exception e) { throw new IllegalStateException(e); }
                System.out.println("NAGA_REBUILD_DONE frames=" + frames.size());
                mc.stop();
            }
        }
    }
}
