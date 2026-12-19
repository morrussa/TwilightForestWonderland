package dev.twilightwonderland.client.lich;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.lich.LichAction;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public final class LichGeoModel extends GeoModel<WonderlandLich> {
    private static ResourceLocation resource(String path) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(WonderlandLich lich) {
        return resource("geo/wonderland_lich.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(WonderlandLich lich) {
        return resource("textures/entity/wonderland_lich.png");
    }

    @Override
    public ResourceLocation getAnimationResource(WonderlandLich lich) {
        return resource("animations/wonderland_lich.animation.json");
    }

    @Override
    public void setCustomAnimations(WonderlandLich lich, long instanceId, AnimationState<WonderlandLich> state) {
        super.setCustomAnimations(lich, instanceId, state);
        boolean clone = lich.isShadowClone();
        // Observant players distinguish real Lich from Shadow Clones by the real Lich's Golden Crown.
        getBone("crown").ifPresent(b -> b.setHidden(clone));
        var combat = lich.twilightWonderland$combat();
        // Before the draw, the sword is still a separate prop against the studio wall.
        boolean swordOnWall = combat.isStudioIntro() && combat.action() != LichAction.AWAKEN_DRAW_SWORD;
        getBone("weapon_root").ifPresent(b -> b.setChildrenHidden(swordOnWall));
        boolean clipped = combat.action() == LichAction.EXCALIBUR_BEAM && combat.beamLength() < 16.49;
        getBone("excalibur_beam_core").ifPresent(b -> b.setHidden(clipped));
        getBone("excalibur_beam_outer").ifPresent(b -> b.setHidden(clipped));
    }
}
