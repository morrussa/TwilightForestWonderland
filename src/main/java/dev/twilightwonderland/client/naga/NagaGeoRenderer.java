package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import twilightforest.entity.boss.Naga;

public final class NagaGeoRenderer extends GeoReplacedEntityRenderer<Naga, NagaVisual> {
    public NagaGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new NagaGeoModel(), new NagaVisual());
        shadowRadius = 0;
    }
    @Override protected void applyRotations(NagaVisual visual, PoseStack stack, float age, float yaw, float partial) {}
    @Override public void render(Naga naga, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        if (naga.deathTime < 24) super.render(naga, yaw, partial, stack, buffers, light);
        if (naga.isAlive()) NagaRoarRenderer.render(naga, ((NagaAccess) naga).twilightWonderland$combat(), partial, stack, buffers);
    }
    @Override public boolean shouldRender(Naga naga, Frustum camera, double x, double y, double z) {
        if (naga.deathTime >= 24) return false;
        AABB box = naga.getBoundingBox();
        var combat = ((NagaAccess) naga).twilightWonderland$combat();
        if (combat.action() == NagaAction.ROAR && combat.age() >= NagaAction.ROAR.eventTick())
            box = box.minmax(new AABB(combat.roarOrigin(), combat.roarOrigin()).inflate(NagaRoar.RANGE));
        for (var pose : combat.poses())
            box = box.minmax(new AABB(pose.center(), pose.center()).inflate(5));
        return camera.isVisible(box);
    }
}
