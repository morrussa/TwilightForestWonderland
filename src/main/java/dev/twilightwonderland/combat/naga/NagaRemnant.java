package dev.twilightwonderland.combat.naga;

import net.minecraft.nbt.*;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import java.util.*;

/** A contiguous surviving chain. It can be cut again, but it has no goals or attack code. */
public final class NagaRemnant extends Monster implements GeoEntity {
    private static final EntityDataAccessor<CompoundTag> SHAPE=SynchedEntityData.defineId(NagaRemnant.class,EntityDataSerializers.COMPOUND_TAG);
    private final AnimatableInstanceCache cache=GeckoLibUtil.createInstanceCache(this);
    private UUID owner;
    private int first,last;
    private boolean frontCut,backCut,initialized,reported;
    private final float[] structure=new float[13];
    private List<NagaCombat.PartPose> initial=List.of(),poses=List.of(),previous=List.of();
    private double[] floors=new double[0];
    private long started;
    private long twitchSeed;
    private NagaSpasm spasms=new NagaSpasm(0);
    private int squirmAudioCooldown=50;
    private int unseenCreepTicks;
    private int totalCreepSteps;
    private static final net.minecraft.core.particles.DustParticleOptions WOUND_SPRAY =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(.52F, .02F, .06F), 1.35F);
    public NagaRemnant(EntityType<? extends NagaRemnant> type,Level level){
        super(type,level);setNoAi(true);setNoGravity(true);setPersistenceRequired();xpReward=0;
    }
    public static AttributeSupplier.Builder attributes(){return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH,240).add(Attributes.MOVEMENT_SPEED,0).add(Attributes.ATTACK_DAMAGE,0).add(Attributes.KNOCKBACK_RESISTANCE,1);}
    @Override protected void registerGoals(){}
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(SHAPE,new CompoundTag());}
    @Override public boolean doHurtTarget(Entity entity){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public boolean canChangeDimensions(){return false;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override public void checkDespawn(){}
    @Override protected boolean shouldDropLoot(){return false;}
    public int first(){return first;}
    public int last(){return last;}
    public boolean frontCut(){return frontCut;}
    public boolean backCut(){return backCut;}
    public UUID encounter(){return owner;}
    public List<NagaCombat.PartPose> poses(){return poses;}
    public List<NagaCombat.PartPose> renderPoses(float partial){return NagaCombat.interpolate(previous,poses,partial);}
    public double jawMotion(){return 12+spasms.offset(Math.max(0,level().getGameTime()-started),first).length()*18;}
    public static NagaRemnant spawn(ServerLevel level,UUID owner,int first,int last,List<NagaCombat.PartPose> shape,
                                    boolean front,boolean back,float health){
        if(first>last||shape.size()!=last-first+1)return null;
        NagaRemnant part=NagaEntities.REMNANT.get().create(level);
        if(part==null)return null;
        part.owner=owner;part.first=first;part.last=last;part.frontCut=front;part.backCut=back;
        part.started=level.getGameTime();part.twitchSeed=part.getUUID().getLeastSignificantBits();
        part.spasms=new NagaSpasm(part.twitchSeed);
        part.initial=List.copyOf(shape);part.poses=shape;part.previous=shape;part.initialized=true;
        part.floors=new double[shape.size()];
        Entity encounterOwner=level.getEntity(owner);
        double surfaceReference=encounterOwner==null?shape.get(0).center().y:encounterOwner.getY();
        for(int i=0;i<shape.size();i++){
            Vec3 at=shape.get(i).center();
            Vec3 top=new Vec3(at.x,Math.max(at.y+1.5,surfaceReference+2),at.z);
            var hit=level.clip(new ClipContext(top,top.add(0,-128,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,part));
            part.floors[i]=hit.getType()==HitResult.Type.MISS?Math.max(level.getMinBuildHeight(),surfaceReference):hit.getLocation().y;
        }
        part.setPos(shape.get(0).center());part.getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.max(1,health));part.setHealth(Math.max(1,health));
        part.entityData.set(SHAPE,part.shapeTag());
        if(!level.addFreshEntity(part))return null;
        NagaRemnantLedger.get(level).put(owner,part.getUUID(),part.getHealth(),part.getMaxHealth());
        part.updateBounds();return part;
    }
    private CompoundTag shapeTag(){
        CompoundTag tag=new CompoundTag();tag.putInt("First",first);tag.putInt("Last",last);tag.putBoolean("Front",frontCut);tag.putBoolean("Back",backCut);
        tag.putLong("Started",started);tag.putLong("TwitchSeed",twitchSeed);ListTag points=new ListTag();
        for(int i=0;i<initial.size();i++){
            var p=initial.get(i);CompoundTag row=new CompoundTag();row.putDouble("X",p.center().x);row.putDouble("Y",p.center().y);row.putDouble("Z",p.center().z);
            row.putFloat("Yaw",p.yaw());row.putFloat("Pitch",p.pitch());row.putDouble("Floor",floors[i]);points.add(row);
        }
        tag.put("Points",points);return tag;
    }
    private void readShape(CompoundTag tag){
        first=Math.max(0,Math.min(12,tag.getInt("First")));last=Math.max(first,Math.min(12,tag.getInt("Last")));
        frontCut=tag.getBoolean("Front");backCut=tag.getBoolean("Back");started=tag.getLong("Started");
        twitchSeed=tag.contains("TwitchSeed")?tag.getLong("TwitchSeed"):started^first*137L;
        spasms=new NagaSpasm(twitchSeed);
        var rows=tag.getList("Points",10);if(rows.size()!=last-first+1)return;
        List<NagaCombat.PartPose> points=new ArrayList<>();floors=new double[rows.size()];
        for(int i=0;i<rows.size();i++){var p=rows.getCompound(i);Vec3 pos=new Vec3(p.getDouble("X"),p.getDouble("Y"),p.getDouble("Z"));
            if(!Double.isFinite(pos.lengthSqr()+p.getDouble("Floor")))return;
            points.add(new NagaCombat.PartPose(pos,p.getFloat("Yaw"),p.getFloat("Pitch")));floors[i]=p.getDouble("Floor");}
        initial=List.copyOf(points);poses=initial;previous=initial;initialized=true;
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){
        super.onSyncedDataUpdated(key);if(SHAPE.equals(key))readShape(entityData.get(SHAPE));
    }
    @Override public void tick(){
        super.tick();setDeltaMovement(Vec3.ZERO);
        if(!initialized||!isAlive())return;
        if(level() instanceof ServerLevel level&&!NagaRemnantLedger.get(level).contains(owner,getUUID())){discard();return;}
        previous=poses;double age=Math.max(0,level().getGameTime()-started);
        List<Vec3> points=new ArrayList<>();
        for(int i=0;i<initial.size();i++){
            var p=initial.get(i);
            double heightToGround=floors[i]+NagaDimensions.height(first+i)-p.center().y;
            double settle=Math.copySign(Math.min(Math.abs(heightToGround),.025*age*age),heightToGround);
            points.add(p.center().add(0,settle,0).add(spasms.offset((long)age,first+i)));
        }
        Vec3 look=points.size()>1?points.get(0).subtract(points.get(1)).multiply(1,0,1):NagaRig.forward(initial.get(0).yaw());
        poses=NagaRig.orient(points,look);setPos(poses.get(0).center());updateBounds();
        if(level() instanceof ServerLevel serverLevel)tickVisceraPresence(serverLevel);
    }

    /**
     * Uncanny living-flesh horror for severed Naga remnants (zero attack damage, pure dread):
     * - Emits wet squirming sounds & stump blood droplets when a survival player stands nearby.
     * - If a nearby survival player turns their back for >2.5s, drags itself a fraction of a block
     *   closer with wet meat-dragging foley so turning around reveals the severed meat moved.
     */
    private void tickVisceraPresence(ServerLevel level) {
        if (poses.isEmpty()) return;
        if (squirmAudioCooldown > 0) squirmAudioCooldown--;
        ServerPlayer nearest = null;
        double bestDistSq = 14.0 * 14.0;
        Vec3 anchor = poses.get(0).center();
        for (ServerPlayer candidate : level.players()) {
            if (!candidate.isAlive() || candidate.isCreative() || candidate.isSpectator()) continue;
            double dSq = candidate.position().distanceToSqr(anchor);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                nearest = candidate;
            }
        }
        if (nearest == null) {
            unseenCreepTicks = 0;
            return;
        }

        // 1) Wet spasm foley & crimson stump spray when close
        if (bestDistSq <= 5.5 * 5.5 && squirmAudioCooldown <= 0) {
            squirmAudioCooldown = 75 + level.random.nextInt(55);
            if (dev.twilightwonderland.sound.WonderlandSounds.FLESH_SQUIRM.isPresent()) {
                level.playSound(null, anchor.x, anchor.y, anchor.z,
                        dev.twilightwonderland.sound.WonderlandSounds.FLESH_SQUIRM.get(),
                        net.minecraft.sounds.SoundSource.HOSTILE, 0.55F, 0.88F + level.random.nextFloat() * 0.22F);
            }
            level.sendParticles(WOUND_SPRAY, anchor.x, anchor.y + 0.35, anchor.z, 5, 0.32, 0.16, 0.32, 0.02);
        }

        // 2) Unseen creeping drag toward a survival player whose back is turned
        if (bestDistSq >= 2.8 * 2.8 && totalCreepSteps < 10) {
            Vec3 toRemnant = anchor.subtract(nearest.getEyePosition()).normalize();
            double facingDot = toRemnant.dot(nearest.getLookAngle().normalize());
            if (facingDot < -0.20) {
                unseenCreepTicks++;
                if (unseenCreepTicks >= 52) {
                    unseenCreepTicks = 0;
                    creepSlightlyToward(level, nearest.position());
                }
            } else {
                unseenCreepTicks = Math.max(0, unseenCreepTicks - 2);
            }
        }
    }

    private void creepSlightlyToward(ServerLevel level, Vec3 targetPos) {
        if (initial.isEmpty()) return;
        Vec3 head = initial.get(0).center();
        Vec3 flat = new Vec3(targetPos.x - head.x, 0.0, targetPos.z - head.z);
        double dist = flat.length();
        if (dist < 1.2) return;
        Vec3 step = flat.scale(0.32 / dist);

        List<NagaCombat.PartPose> shifted = new ArrayList<>(initial.size());
        double[] nextFloors = new double[initial.size()];
        for (int i = 0; i < initial.size(); i++) {
            var p = initial.get(i);
            Vec3 next = p.center().add(step);
            Vec3 top = new Vec3(next.x, next.y + 2.0, next.z);
            var hit = level.clip(new ClipContext(top, top.add(0, -16, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() == HitResult.Type.MISS) return;
            double floorY = hit.getLocation().y;
            if (Math.abs(floorY - floors[i]) > 1.25) return; // never climb cliffs or fall into pits
            nextFloors[i] = floorY;
            shifted.add(new NagaCombat.PartPose(next, p.yaw(), p.pitch()));
        }
        initial = List.copyOf(shifted);
        floors = nextFloors;
        totalCreepSteps++;
        entityData.set(SHAPE, shapeTag());
        if (dev.twilightwonderland.sound.WonderlandSounds.FLESH_SQUIRM.isPresent()) {
            Vec3 at = shifted.get(0).center();
            level.playSound(null, at.x, at.y, at.z,
                    dev.twilightwonderland.sound.WonderlandSounds.FLESH_SQUIRM.get(),
                    net.minecraft.sounds.SoundSource.HOSTILE, 0.68F, 0.78F);
            level.sendParticles(WOUND_SPRAY, at.x, at.y + 0.25, at.z, 7, 0.4, 0.12, 0.4, 0.02);
        }
    }
    private void updateBounds(){
        if(poses.isEmpty())return;AABB box=NagaCombat.bounds(NagaDimensions.box(poses.get(0),first,false));
        for(int i=1;i<poses.size();i++)box=box.minmax(NagaCombat.bounds(NagaDimensions.box(poses.get(i),first+i,false)));
        setBoundingBox(box);
    }
    public Optional<Vec3> ray(Vec3 from,Vec3 to){
        Vec3 best=null;
        for(int i=0;i<poses.size();i++){
            var hit=NagaDimensions.box(poses.get(i),first+i,false).raycast(new Vector3d(from.x,from.y,from.z),new Vector3d(to.x,to.y,to.z));
            if(hit.isPresent()){Vec3 p=from.lerp(to,hit.getAsDouble());if(best==null||from.distanceToSqr(p)<from.distanceToSqr(best))best=p;}
        }
        return Optional.ofNullable(best);
    }
    private int hitIndex(DamageSource source){
        Vec3 from=source.getSourcePosition();
        if(source.getEntity() instanceof Player p){
            Vec3 eye=p.getEyePosition();var hit=ray(eye,eye.add(p.getViewVector(1).scale(p.getEntityReach()+.5)));
            if(hit.isPresent())from=hit.get();
        }
        if(from==null)from=position();
        int nearest=0;double best=Double.MAX_VALUE;
        for(int i=0;i<poses.size();i++){double d=poses.get(i).center().distanceToSqr(from);if(d<best){best=d;nearest=i;}}
        return nearest;
    }
    @Override public boolean hurt(DamageSource source,float amount){
        if(level().isClientSide||!initialized||!isAlive()||amount<=0||!Float.isFinite(amount))return false;
        int part=hitIndex(source);float before=getHealth();
        boolean accepted=super.hurt(source,amount*.35F);
        if(!accepted||!(level() instanceof ServerLevel level))return accepted;
        var ledger=NagaRemnantLedger.get(level);
        if(source.getEntity() instanceof ServerPlayer player)ledger.credit(owner,player.getUUID());
        if(!isAlive())return true;
        float actual=Math.max(0,before-getHealth())/.35F;
        structure[first+part]=Math.min(1,structure[first+part]+actual/NagaTailState.threshold(level.getDifficulty()));
        ledger.put(owner,getUUID(),getHealth(),getMaxHealth());
        if(structure[first+part]>=1-1e-6F)splitAt(part,source);
        return true;
    }
    public boolean splitAt(int index,DamageSource source){
        if(!(level() instanceof ServerLevel level)||!isAlive()||index<0||index>=poses.size())return false;
        if(poses.size()==1){die(source);return true;}
        float perPart=getHealth()/poses.size();
        NagaRemnant a=index>0?spawn(level,owner,first,first+index-1,poses.subList(0,index),frontCut,true,perPart*index):null;
        NagaRemnant b=index+1<poses.size()?spawn(level,owner,first+index+1,last,poses.subList(index+1,poses.size()),true,backCut,perPart*(poses.size()-index-1)):null;
        if(index>0&&a==null||index+1<poses.size()&&b==null){
            for(var child:new NagaRemnant[]{a,b})if(child!=null){NagaRemnantLedger.get(level).remove(owner,child.getUUID());child.discard();}
            return false;
        }
        if(a!=null)System.arraycopy(structure,0,a.structure,0,structure.length);
        if(b!=null)System.arraycopy(structure,0,b.structure,0,structure.length);
        Vec3 severed=poses.get(index).center();
        NagaSeverEffects.burst(level,severed);
        NagaLoot.dropForPart(level,severed,first+index,source);
        NagaRemnantLedger.get(level).remove(owner,getUUID());reported=true;discard();return true;
    }
    @Override public void die(DamageSource source){
        if(!reported&&level() instanceof ServerLevel level&&owner!=null){
            reported=true;var ledger=NagaRemnantLedger.get(level);
            if(source.getEntity() instanceof ServerPlayer p)ledger.credit(owner,p.getUUID());
            int looting=NagaLoot.looting(source);
            for(int i=0;i<poses.size();i++){
                var pose=poses.get(i);
                NagaSeverEffects.burst(level,pose.center());
                NagaLoot.dropForPart(level,pose.center(),first+i,looting);
            }
            ledger.remove(owner,getUUID());
        }
        super.die(source);if(!level().isClientSide)discard();
    }
    void inheritBodyDamage(float[] body) {
        for (int i = Math.max(1, first); i <= last; i++) structure[i] = body[i - 1];
    }

    @Override public void addAdditionalSaveData(CompoundTag tag){
        super.addAdditionalSaveData(tag);if(owner!=null)tag.putUUID("Encounter",owner);
        tag.put("RemnantShape",shapeTag());
        ListTag durability=new ListTag();for(float f:structure)durability.add(FloatTag.valueOf(f));tag.put("StructureFractions",durability);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag){
        super.readAdditionalSaveData(tag);if(tag.hasUUID("Encounter"))owner=tag.getUUID("Encounter");
        readShape(tag.getCompound("RemnantShape"));entityData.set(SHAPE,tag.getCompound("RemnantShape"));
        boolean normalized=tag.contains("StructureFractions",Tag.TAG_LIST);
        float scale=normalized?1:tag.contains("SeverThreshold")?Math.max(80,tag.getFloat("SeverThreshold")):150;
        var values=tag.getList(normalized?"StructureFractions":"Structure",Tag.TAG_FLOAT);
        Arrays.fill(structure,0);
        for(int i=0;i<Math.min(structure.length,values.size());i++){
            float wear=values.getFloat(i)/scale;
            if(Float.isFinite(wear))structure[i]=Math.max(0,Math.min(1,wear));
        }
        setNoAi(true);setNoGravity(true);setPersistenceRequired();
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache(){return cache;}
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers){}
}
