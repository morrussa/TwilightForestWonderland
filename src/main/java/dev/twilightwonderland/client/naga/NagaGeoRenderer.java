package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaCombat;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import twilightforest.entity.boss.Naga;
import java.util.List;

public final class NagaGeoRenderer extends GeoReplacedEntityRenderer<Naga, NagaVisual> {
    private Level lastLevel;
    public NagaGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new NagaGeoModel(), new NagaVisual());
        shadowRadius = 0;
    }

    @Override public void render(Naga naga, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        if (lastLevel != naga.level()) {
            animatable.clearInstances();
            lastLevel = naga.level();
        }
        if (naga.deathTime < 24) super.render(naga, yaw, partial, stack, buffers, light);
    }

    @Override protected void applyRotations(NagaVisual visual, PoseStack stack, float age, float yaw, float partial) {
        // Root bone poses already carry world yaw. Rotating the whole coiled model again
        // would detach the rendered body from its server-side attack and selection geometry.
    }

    @Override public boolean shouldRender(Naga naga, Frustum camera, double x, double y, double z) {
        if (naga.deathTime >= 24 || !naga.shouldRender(x, y, z)) return false;
        AABB bounds = naga.getBoundingBox();
        for (var part : ((NagaAccess) naga).twilightWonderland$combat().poses())
            bounds = bounds.minmax(new AABB(part.center(), part.center()).inflate(6));
        for (var tail : ((NagaAccess) naga).twilightWonderland$combat().detachedTails())
            for (var part : tail.poses())
                bounds = bounds.minmax(new AABB(part.center(), part.center()).inflate(6));
        var combat = ((NagaAccess) naga).twilightWonderland$combat();
        if (combat.action().burrow()) {
            bounds = bounds.minmax(new AABB(combat.burrowOrigin(), combat.burrowLanding()).inflate(5));
        }
        return camera.isVisible(bounds.inflate(1));
    }

    @Override public void renderFinal(PoseStack stack, NagaVisual visual, BakedGeoModel baked,
                                      MultiBufferSource buffers, VertexConsumer buffer, float partial,
                                      int light, int overlay, float r, float g, float b, float a) {
        Naga naga = getCurrentEntity();
        NagaGeoModel model = (NagaGeoModel) getGeoModel();
        var pieces = naga.isInvisibleTo(Minecraft.getInstance().player) ? List.<NagaCombat.DetachedTail>of()
                : ((NagaAccess) naga).twilightWonderland$combat().detachedTails();
        for (var piece : pieces) {
            model.poseDetached(naga, piece, partial);
            var type = getRenderType(visual, getTextureLocation(naga), buffers, partial);
            reRender(baked, stack, buffers, visual, type, buffers.getBuffer(type), partial,
                    light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        }
        model.poseLive(naga, partial);
        NagaBurrowEffects.render(naga, stack, buffers, partial, light);
        super.renderFinal(stack, visual, baked, buffers, buffer, partial, light, overlay, r, g, b, a);
    }

    @Override public void renderRecursively(PoseStack stack, NagaVisual visual, GeoBone bone, RenderType type,
                                           MultiBufferSource buffers, VertexConsumer buffer, boolean reRender,
                                           float partial, int light, int overlay, float r, float g, float b, float a) {
        super.renderRecursively(stack, visual, bone, type, buffers, buffer, reRender, partial,
                bone.getName().equals("eyes") ? LightTexture.FULL_BRIGHT : light, overlay, r, g, b, a);
    }
}
