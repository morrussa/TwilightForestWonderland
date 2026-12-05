package dev.twilightwonderland.combat.naga;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.network.NetworkHooks;

/** Temporary ground decal. Stores support heights, not particles or modified world blocks. */
public final class NagaBloodStain extends Entity {
    public static final int GRID=12,LIFETIME=1200;
    public static final double STEP=.5,RADIUS=GRID*STEP*.5;
    private static final EntityDataAccessor<CompoundTag> PATCH=SynchedEntityData.defineId(NagaBloodStain.class,EntityDataSerializers.COMPOUND_TAG);
    private double[] heights=new double[GRID*GRID];
    private long born;
    private int variant;
    public NagaBloodStain(EntityType<? extends NagaBloodStain> type,Level level){super(type,level);noPhysics=true;}
    @Override protected void defineSynchedData(){entityData.define(PATCH,new CompoundTag());}
    public int variant(){return variant;}
    public double height(int index){return heights[index];}
    public double opacity(float partial){
        double age=level().getGameTime()-born+partial;
        return Math.max(0,Math.min(1,age/5))*Math.max(0,Math.min(1,(LIFETIME-age)/160));
    }
    public static void spawn(ServerLevel level,Vec3 at){
        var hit=level.clip(new ClipContext(at.add(0,2,0),at.add(0,-96,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null));
        if(hit.getType()==HitResult.Type.MISS)return;
        Vec3 ground=hit.getLocation();
        var nearby=level.getEntitiesOfClass(NagaBloodStain.class,new AABB(ground,ground).inflate(1.25));
        if(!nearby.isEmpty()){nearby.get(0).born=level.getGameTime();nearby.get(0).publish();return;}
        var stain=NagaEntities.BLOOD_STAIN.get().create(level);if(stain==null)return;
        stain.setPos(ground);stain.born=level.getGameTime();stain.variant=level.random.nextInt(4);
        for(int z=0;z<GRID;z++)for(int x=0;x<GRID;x++){
            double px=ground.x-RADIUS+(x+.5)*STEP,pz=ground.z-RADIUS+(z+.5)*STEP;
            Vec3 top=new Vec3(px,Math.max(ground.y+2,at.y+1),pz);
            if(!level.hasChunkAt(BlockPos.containing(top))){stain.heights[x+z*GRID]=Double.NaN;continue;}
            var floor=level.clip(new ClipContext(top,top.add(0,-12,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,stain));
            stain.heights[x+z*GRID]=floor.getType()==HitResult.Type.MISS||Math.abs(floor.getLocation().y-ground.y)>3
                    ?Double.NaN:floor.getLocation().y-ground.y+.018;
        }
        stain.publish();level.addFreshEntity(stain);
    }
    private void publish(){
        CompoundTag tag=new CompoundTag();tag.putLong("Born",born);tag.putInt("Variant",variant);
        int[] encoded=new int[heights.length];
        for(int i=0;i<encoded.length;i++)encoded[i]=Double.isFinite(heights[i])?(int)Math.round(heights[i]*1000):Integer.MIN_VALUE;
        tag.putIntArray("Heights",encoded);entityData.set(PATCH,tag);
    }
    private void readPatch(CompoundTag tag){
        born=tag.getLong("Born");variant=Math.floorMod(tag.getInt("Variant"),4);
        int[] data=tag.getIntArray("Heights");
        for(int i=0;i<heights.length;i++)heights[i]=i>=data.length||data[i]==Integer.MIN_VALUE?Double.NaN:data[i]/1000.0;
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(PATCH.equals(key))readPatch(entityData.get(PATCH));}
    @Override public void tick(){super.tick();if(!level().isClientSide&&level().getGameTime()-born>=LIFETIME)discard();}
    @Override public boolean isPickable(){return false;}
    @Override protected void addAdditionalSaveData(CompoundTag tag){tag.put("Patch",entityData.get(PATCH));}
    @Override protected void readAdditionalSaveData(CompoundTag tag){entityData.set(PATCH,tag.getCompound("Patch"));readPatch(tag.getCompound("Patch"));}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
}
