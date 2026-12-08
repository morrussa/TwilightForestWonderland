package dev.twilightwonderland.client.guillotine;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.guillotine.GuillotineBlockEntity;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

public final class GuillotineRenderer extends GeoBlockRenderer<GuillotineBlockEntity> {
    public GuillotineRenderer() {
        super(new GeoModel<>() {
            private ResourceLocation resource(String path) {
                return new ResourceLocation(TwilightWonderland.MOD_ID, path);
            }
            @Override public ResourceLocation getModelResource(GuillotineBlockEntity frame) {
                return resource("geo/guillotine.geo.json");
            }
            @Override public ResourceLocation getTextureResource(GuillotineBlockEntity frame) {
                return resource("textures/guillotine.png");
            }
            @Override public ResourceLocation getAnimationResource(GuillotineBlockEntity frame) {
                return resource("animations/guillotine.animation.json");
            }
            @Override public void setCustomAnimations(GuillotineBlockEntity frame, long id,
                                                      AnimationState<GuillotineBlockEntity> state) {
                super.setCustomAnimations(frame, id, state);
                // Baked models are shared: reset visibility on EVERY render, including another unarmed frame.
                getBone("blade").ifPresent(bone -> {
                    bone.setHidden(!frame.hasBlade());
                    bone.setChildrenHidden(!frame.hasBlade());
                });
            }
        });
    }

    @Override protected Direction getFacing(GuillotineBlockEntity frame) {
        return frame.getBlockState().getValue(GuillotineStructure.FACING);
    }

    @Override protected void rotateBlock(Direction facing, PoseStack pose) {
        // Model origin is block centre in X/Z. Its front is -Z (north), as are structure offsets.
        float degrees = switch (facing) {
            case EAST -> -90;
            case SOUTH -> 180;
            case WEST -> 90;
            default -> 0;
        };
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
    }
}
