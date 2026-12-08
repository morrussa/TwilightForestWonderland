package dev.twilightwonderland.client.armor;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.AliceArmorItem;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class AliceArmorModel extends GeoModel<AliceArmorItem> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/alice_armor.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/armor/alice_armor.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/alice_armor.animation.json");

    @Override
    public ResourceLocation getModelResource(AliceArmorItem animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(AliceArmorItem animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(AliceArmorItem animatable) {
        return ANIMATION;
    }
}
