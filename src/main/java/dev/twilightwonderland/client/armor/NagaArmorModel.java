package dev.twilightwonderland.client.armor;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.NagaArmorItem;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class NagaArmorModel extends GeoModel<NagaArmorItem> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/naga_armor.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/armor/naga_armor.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/naga_armor.animation.json");

    @Override
    public ResourceLocation getModelResource(NagaArmorItem animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(NagaArmorItem animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(NagaArmorItem animatable) {
        return ANIMATION;
    }
}
