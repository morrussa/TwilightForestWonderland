package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** One shared octagonal muscle section with a raised vertebra and exposed marrow. */
final class NagaWoundRenderer {
    private static final ResourceLocation TEXTURE=new ResourceLocation(TwilightWonderland.MOD_ID,"textures/entity/naga_section.png");
    static void render(NagaCombat.PartPose pose,int part,boolean front,Vec3 origin,PoseStack stack,MultiBufferSource buffers,int light){
        stack.pushPose();Vec3 p=pose.center().subtract(origin);stack.translate(p.x,p.y,p.z);
        stack.mulPose(Axis.YP.rotationDegrees(-pose.yaw()));stack.mulPose(Axis.XP.rotationDegrees(pose.pitch()));
        double sign=front?1:-1,s=NagaDimensions.taper(part);
        stack.translate(0,0,sign*2.51);
        var vertices=buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));var matrix=stack.last().pose();
        for(int i=0;i<8;i++){
            double a=(i+.5)*Math.PI/4,b=(i+1.5)*Math.PI/4;
            double x1=Math.cos(a)*1.34*s,y1=Math.sin(a)*1.29*s,x2=Math.cos(b)*1.34*s,y2=Math.sin(b)*1.29*s;
            vertex(vertices,matrix,0,0,0,.5F,.5F,sign,light);
            vertex(vertices,matrix,x1,y1,0,(float)(.5+x1/(2.8*s)),(float)(.5-y1/(2.8*s)),sign,light);
            vertex(vertices,matrix,x2,y2,0,(float)(.5+x2/(2.8*s)),(float)(.5-y2/(2.8*s)),sign,light);
            vertex(vertices,matrix,0,0,0,.5F,.5F,sign,light);
        }
        // Vertebral cross protrudes from the cut face; its center retains a marrow opening.
        box(vertices,matrix,-.32*s,-.15*s,.32*s,.15*s,sign*.12,light);
        box(vertices,matrix,-.16*s,-.36*s,.16*s,.36*s,sign*.14,light);
        vertex(vertices,matrix,-.09*s,-.1*s,sign*.145,.48F,.48F,sign,light);
        vertex(vertices,matrix,.09*s,-.1*s,sign*.145,.52F,.48F,sign,light);
        vertex(vertices,matrix,.09*s,.1*s,sign*.145,.52F,.52F,sign,light);
        vertex(vertices,matrix,-.09*s,.1*s,sign*.145,.48F,.52F,sign,light);
        stack.popPose();
    }
    private static void box(VertexConsumer v,Matrix4f m,double x1,double y1,double x2,double y2,double z,int light){
        double sign=Math.signum(z);
        vertex(v,m,x1,y1,z,.40F,.40F,sign,light);vertex(v,m,x2,y1,z,.42F,.40F,sign,light);
        vertex(v,m,x2,y2,z,.42F,.42F,sign,light);vertex(v,m,x1,y2,z,.40F,.42F,sign,light);
        for(int i=0;i<4;i++){
            double[] x={x1,x2,x2,x1},y={y1,y1,y2,y2};int next=(i+1)%4;
            vertex(v,m,x[i],y[i],0,.40F,.40F,sign,light);vertex(v,m,x[next],y[next],0,.42F,.40F,sign,light);
            vertex(v,m,x[next],y[next],z,.42F,.42F,sign,light);vertex(v,m,x[i],y[i],z,.40F,.42F,sign,light);
        }
    }
    private static void vertex(VertexConsumer v,Matrix4f m,double x,double y,double z,float u,float w,double sign,int light){
        v.vertex(m,(float)x,(float)y,(float)z).color(255,255,255,255).uv(u,w).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(0,0,(float)sign).endVertex();
    }
    private NagaWoundRenderer(){}
}
