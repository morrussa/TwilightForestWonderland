package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.dealer.Dealer;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

final class DealerRenderer extends GeoEntityRenderer<Dealer> {
    private static final ResourceLocation MODEL = id("geo/dealer.geo.json");
    private static final ResourceLocation MOTION = id("animations/dealer.animation.json");
    private static final ResourceLocation NORMAL = id("textures/entity/dealer.png");
    private static final ResourceLocation WARD = id("textures/entity/dealer_ward.png");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path);
    }

    DealerRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override public ResourceLocation getModelResource(Dealer entity) { return MODEL; }
            @Override public ResourceLocation getAnimationResource(Dealer entity) { return MOTION; }
            @Override public ResourceLocation getTextureResource(Dealer entity) {
                return ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get() ? WARD : NORMAL;
            }
            @Override public void setCustomAnimations(Dealer entity, long id, AnimationState<Dealer> state) {
                // Keep the animation clock running behind the blackout until the sixth candle.
                boolean hidden = entity.scene() == Scene.ARRIVE && entity.tickCount < 18;
                getBone("root").ifPresent(root -> root.setHidden(hidden));
                boolean hideTablePistol = DealerScene.isPlayerHoldingGun(entity.getId());
                getBone("pistol").ifPresent(pistol -> pistol.setHidden(hideTablePistol));
            }
        });
        shadowRadius = .45f;
    }

    @Override protected void applyRotations(Dealer dealer, PoseStack pose, float age, float yaw, float partial) {
        pose.mulPose(Axis.YP.rotationDegrees(180 - dealer.getYRot()));
    }
}
