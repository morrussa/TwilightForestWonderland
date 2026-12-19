package dev.twilightwonderland.client.lich;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * GeckoLib model binding for the Lich's human Painter form ({@code wonderland_lich_painter}).
 * Shares the exact Golden Crown silhouette & palette as {@link LichGeoModel}.
 */
public final class LichPainterModel extends GeoModel<LichPainterAnimatable> {
    private static final ResourceLocation GEO =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/wonderland_lich_painter.geo.json");
    private static final ResourceLocation TEX =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/wonderland_lich_painter.png");
    private static final ResourceLocation ANIM =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/wonderland_lich_painter.animation.json");

    @Override
    public ResourceLocation getModelResource(LichPainterAnimatable animatable) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(LichPainterAnimatable animatable) {
        return TEX;
    }

    @Override
    public ResourceLocation getAnimationResource(LichPainterAnimatable animatable) {
        return ANIM;
    }

    @Override
    public void setCustomAnimations(LichPainterAnimatable animatable, long instanceId,
                                    AnimationState<LichPainterAnimatable> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        boolean hideTools = animatable.hideBrush();
        getBone("paintbrush").ifPresent(b -> b.setHidden(hideTools));
        getBone("palette").ifPresent(b -> b.setHidden(hideTools));
    }
}
