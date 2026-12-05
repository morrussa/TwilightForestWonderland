package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.*;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.NagaBloodStain;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;

public final class NagaBloodRenderer extends EntityRenderer<NagaBloodStain> {
    public NagaBloodRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(NagaBloodStain stain){
        return new ResourceLocation(TwilightWonderland.MOD_ID,"textures/entity/naga_blood_"+stain.variant()+".png");
    }
    @Override public boolean shouldRender(NagaBloodStain stain,Frustum camera,double x,double y,double z){
        return camera.isVisible(stain.getBoundingBox().inflate(0,3,0));
    }
    @Override public void render(NagaBloodStain stain,float yaw,float partial,PoseStack stack,MultiBufferSource buffers,int light){
        var v=buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(stain)));
        var m=stack.last().pose();float alpha=(float)stain.opacity(partial);
        int n=NagaBloodStain.GRID;double step=NagaBloodStain.STEP,r=NagaBloodStain.RADIUS;
        for(int z=0;z<n;z++)for(int x=0;x<n;x++){
            double y=stain.height(x+z*n);if(!Double.isFinite(y))continue;
            double x0=x*step-r,x1=x0+step,z0=z*step-r,z1=z0+step;
            vertex(v,m,x0,y,z0,x/(float)n,z/(float)n,alpha,light);
            vertex(v,m,x0,y,z1,x/(float)n,(z+1)/(float)n,alpha,light);
            vertex(v,m,x1,y,z1,(x+1)/(float)n,(z+1)/(float)n,alpha,light);
            vertex(v,m,x1,y,z0,(x+1)/(float)n,z/(float)n,alpha,light);
        }
    }
    private static void vertex(VertexConsumer v,Matrix4f m,double x,double y,double z,float u,float w,float alpha,int light){
        v.vertex(m,(float)x,(float)y,(float)z).color(1,1,1,alpha).uv(u,w).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(0,1,0).endVertex();
    }
}
