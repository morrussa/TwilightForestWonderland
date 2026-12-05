package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class NagaRemnantRenderer extends GeoEntityRenderer<NagaRemnant> {
    public NagaRemnantRenderer(EntityRendererProvider.Context context){
        super(context,new GeoModel<>(){
            private ResourceLocation resource(String p){return new ResourceLocation(TwilightWonderland.MOD_ID,p);}
            @Override public ResourceLocation getModelResource(NagaRemnant e){return resource("geo/naga.geo.json");}
            @Override public ResourceLocation getTextureResource(NagaRemnant e){return resource("textures/entity/naga.png");}
            @Override public ResourceLocation getAnimationResource(NagaRemnant e){return resource("animations/naga.animation.json");}
            @Override public void setCustomAnimations(NagaRemnant e,long id,AnimationState<NagaRemnant> state){
                var poses=e.renderPoses(state.getPartialTick());var root=e.getPosition(state.getPartialTick());
                for(int i=0;i<=12;i++){
                    var bone=getBone(i==0?"head":"segment_%02d".formatted(i)).orElseThrow();
                    int index=i-e.first();bone.setHidden(index<0||index>=poses.size());if(index<0||index>=poses.size())continue;
                    var pose=poses.get(index);var p=pose.center().subtract(root);
                    bone.setPosX((float)(-p.x*16+bone.getPivotX()));bone.setPosY((float)(p.y*16-bone.getPivotY()));bone.setPosZ((float)(p.z*16-bone.getPivotZ()));
                    bone.setRotX((float)Math.toRadians(pose.pitch()));bone.setRotY((float)Math.toRadians(-pose.yaw()));bone.setRotZ(0);
                }
                getBone("jaw").ifPresent(b->b.setRotX((float)Math.toRadians(12+4*Math.sin((e.tickCount+state.getPartialTick())*.4))));
                getBone("tail_fan").ifPresent(b->b.setRotX((float)Math.toRadians(13)));
            }
        });shadowRadius=0;
    }
    @Override protected void applyRotations(NagaRemnant e,PoseStack stack,float age,float yaw,float partial){}
    @Override public void render(NagaRemnant e,float yaw,float partial,PoseStack stack,MultiBufferSource buffers,int light){
        super.render(e,yaw,partial,stack,buffers,light);
        var poses=e.renderPoses(partial);if(poses.isEmpty())return;
        if(e.frontCut())NagaWoundRenderer.render(poses.get(0),e.first(),true,e.getPosition(partial),stack,buffers,light);
        if(e.backCut())NagaWoundRenderer.render(poses.get(poses.size()-1),e.last(),false,e.getPosition(partial),stack,buffers,light);
    }
    @Override public boolean shouldRender(NagaRemnant e,Frustum camera,double x,double y,double z){return camera.isVisible(e.getBoundingBox().inflate(6));}
}
