package dev.twilightwonderland.client.naga;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.NagaCombat;
import dev.twilightwonderland.combat.naga.NagaDimensions;
import dev.twilightwonderland.combat.naga.NagaRig;
import dev.twilightwonderland.combat.naga.NagaTailFan;
import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.List;

public final class NagaGeoModel extends GeoModel<WonderlandNaga> {
    private static ResourceLocation resource(String path) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, path);
    }

    @Override public ResourceLocation getModelResource(WonderlandNaga naga) { return resource("geo/naga.geo.json"); }
    @Override public ResourceLocation getTextureResource(WonderlandNaga naga) { return resource("textures/entity/naga.png"); }
    @Override public ResourceLocation getAnimationResource(WonderlandNaga naga) { return resource("animations/naga.animation.json"); }

    @Override
    public void setCustomAnimations(WonderlandNaga naga, long id, AnimationState<WonderlandNaga> state) {
        var c = naga.twilightWonderland$combat();
        Vec3 root = naga.getPosition(state.getPartialTick());
        List<NagaCombat.PartPose> poses = c.renderPoses(state.getPartialTick());
        if (poses.isEmpty()) {
            poses = NagaRig.spawn(root, naga.getYRot(), c.count(), 1, (x, z) -> root.y);
        }
        for (int i = 0; i <= 12; i++) {
            GeoBone bone = getBone(i == 0 ? "head" : "segment_%02d".formatted(i)).orElseThrow();
            bone.setHidden(i >= poses.size());
            if (i >= poses.size()) continue;
            var pose = poses.get(i);
            Vec3 p = pose.center().subtract(root);
            double death = Math.min(1, naga.deathTime / 24.0);
            bone.setPosX((float) (-p.x * 16 + bone.getPivotX()));
            bone.setPosY((float) ((p.y * (1 - death) + NagaDimensions.height(i) * death) * 16 - bone.getPivotY()));
            bone.setPosZ((float) (p.z * 16 - bone.getPivotZ()));
            bone.setRotX((float) Math.toRadians(pose.pitch() * (1 - death)));
            bone.setRotY((float) Math.toRadians(-pose.yaw()));
            bone.setRotZ((float) (death * .45));
        }
        double jaw = c.renderJaw(state.getPartialTick());
        getBone("jaw").ifPresent(b -> b.setRotX((float) Math.toRadians(jaw)));
        double open = c.renderFan(state.getPartialTick());
        double shake = NagaTailFan.rattle(c.action(), c.renderAge(state.getPartialTick()), open);
        getBone("tail_fan").ifPresent(b -> {
            b.setRotX((float) (Math.toRadians(13) + shake));
            b.setRotZ((float) (shake * .5));
        });
        for (int i = 0; i < 7; i++) {
            double angle = NagaTailFan.RAYS[i] * (1 - open);
            getBone("fan_ray_joint_" + i).ifPresent(b -> b.setRotY((float) Math.toRadians(angle)));
        }
        for (int i = 0; i < 6; i++) {
            double angle = (NagaTailFan.RAYS[i] + NagaTailFan.RAYS[i + 1]) * .5 * open;
            getBone("fan_web_joint_" + i).ifPresent(b -> {
                b.setRotY((float) Math.toRadians(-angle));
                b.setScaleX((float) (.2 + .8 * open));
            });
        }
    }
}
