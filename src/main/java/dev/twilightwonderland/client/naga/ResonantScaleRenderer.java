package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.ResonantScale;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Solid sculpted attack shard; breaking it drops Twilight Forest's existing Naga Scale item. */
public final class ResonantScaleRenderer extends GeoEntityRenderer<ResonantScale> {
    public ResonantScaleRenderer(EntityRendererProvider.Context context){
        super(context,new GeoModel<>(){
            private ResourceLocation resource(String name){return new ResourceLocation(TwilightWonderland.MOD_ID,name);}
            @Override public ResourceLocation getModelResource(ResonantScale scale){return resource("geo/resonant_scale.geo.json");}
            @Override public ResourceLocation getTextureResource(ResonantScale scale){return resource("textures/item/resonant_scale.png");}
            @Override public ResourceLocation getAnimationResource(ResonantScale scale){return resource("animations/resonant_scale.animation.json");}
        });
        shadowRadius=.4F;
    }
    @Override protected void applyRotations(ResonantScale scale,PoseStack stack,float age,float yaw,float partial){
        stack.mulPose(Axis.YP.rotationDegrees(scale.getId()*137.5F));
        float tilt=scale.getDeltaMovement().lengthSqr()>.01?(scale.tickCount+partial)*18:12;
        if(scale.fuse()>=0)tilt+=(float)Math.sin((scale.tickCount+partial)*2)*4;
        stack.mulPose(Axis.XP.rotationDegrees(tilt));
        stack.scale(1.35F,1.35F,1.35F);
    }
}
