package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.combat.naga.NagaAction;
import dev.twilightwonderland.combat.naga.NagaRoar;
import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class NagaGeoRenderer extends GeoEntityRenderer<WonderlandNaga> {
    public NagaGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new NagaGeoModel());
        this.shadowRadius = 0.0F;
    }

    @Override
    protected void applyRotations(WonderlandNaga animatable, PoseStack poseStack, float ageInTicks, float rotationYaw, float partialTick) {
    }

    @Override
    public void render(WonderlandNaga naga, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        var combat = naga.twilightWonderland$combat();
        if (combat.dismembered() || combat.hidden()) return;
        if (naga.deathTime < 24) super.render(naga, yaw, partial, stack, buffers, light);
        if (naga.isAlive()) NagaRoarRenderer.render(naga, combat, partial, stack, buffers);
        var poses = combat.renderPoses(partial);
        if (naga.isAlive() && combat.count() < 12 && !poses.isEmpty()) {
            NagaWoundRenderer.render(poses.get(poses.size() - 1), combat.count(), false, naga.getPosition(partial), stack, buffers, light);
        }
    }

    @Override
    public boolean shouldRender(WonderlandNaga naga, Frustum camera, double x, double y, double z) {
        if (naga.deathTime >= 24) return false;
        AABB box = naga.getBoundingBox();
        var combat = naga.twilightWonderland$combat();
        if (combat.dismembered() || combat.hidden()) return false;
        if (combat.action() == NagaAction.ROAR && combat.age() >= NagaAction.ROAR.eventTick()) {
            box = box.minmax(new AABB(combat.roarOrigin(), combat.roarOrigin()).inflate(NagaRoar.RANGE));
        }
        for (var pose : combat.poses()) {
            box = box.minmax(new AABB(pose.center(), pose.center()).inflate(5));
        }
        return camera.isVisible(box);
    }
}
