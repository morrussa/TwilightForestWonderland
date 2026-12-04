package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import twilightforest.entity.boss.Naga;

/** Ground-bound warning marks complement material-matched server block particles. */
public final class NagaBurrowEffects {
    private static final ResourceLocation CRACK = new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/naga_burrow.png");
    private NagaBurrowEffects() {}

    public static void render(Naga naga, PoseStack stack, MultiBufferSource buffers, float partial, int light) {
        var c = ((NagaAccess) naga).twilightWonderland$combat();
        if (!c.action().burrow() || naga.isInvisible() || !naga.isAlive()) return;
        float age = (float)c.renderAge(partial);
        Vec3 root = naga.getPosition(partial);
        if (age < NagaBurrow.LAUNCH+16) {
            float charge = Mth.clamp((age - NagaBurrow.LOCK+12) / 32, 0, 1);
            float alpha = Math.min(1, age / 8) * Mth.clamp((NagaBurrow.LAUNCH+16 - age) / 16, 0, 1);
            float pulse = 0.7F + 0.3F * Mth.sin(age * (0.2F + charge * 0.4F));
            decal(stack, buffers, c.burrowOrigin().subtract(root), 2.5F + charge * 1.2F, 0, alpha,
                    0.42F + charge * 0.4F * pulse, 0.32F + charge * 0.3F * pulse, 0.16F, light);
            // A directional earth streak reveals the locked horizontal launch direction.
            if (age >= NagaBurrow.LOCK) {
                Vec3 direction = c.burrowTarget().subtract(c.burrowOrigin()).multiply(1, 0, 1).normalize();
                if (direction.lengthSqr() > 0.01)
                    decal(stack, buffers, c.burrowOrigin().add(direction.scale(3.8)).subtract(root),
                            0.8F, 0.01F, alpha * charge, 0.8F, 0.58F, 0.2F, LightTexture.FULL_BRIGHT);
            }
        }
        if (age >= NagaBurrow.LAND - 22 && age < NagaBurrow.LAND + 24) {
            float warning = Mth.clamp((age - NagaBurrow.LAND + 22) / 16, 0, 1)
                    * Mth.clamp((NagaBurrow.LAND + 24 - age) / 16, 0, 1);
            decal(stack, buffers, c.burrowLanding().subtract(root), 3.6F, 0, warning,
                    0.55F, 0.4F, 0.18F, light);
        }
    }

    private static void decal(PoseStack stack, MultiBufferSource buffers, Vec3 offset, float size,
                              float lift, float alpha, float r, float g, float b, int light) {
        stack.pushPose();
        stack.translate(offset.x, offset.y + 0.04 + lift, offset.z);
        stack.mulPose(Axis.YP.rotationDegrees(13));
        Matrix4f matrix = stack.last().pose();
        VertexConsumer v = buffers.getBuffer(RenderType.entityTranslucent(CRACK));
        vertex(v, matrix, -size, -size, 0, 0, r, g, b, alpha, light);
        vertex(v, matrix, -size, size, 0, 1, r, g, b, alpha, light);
        vertex(v, matrix, size, size, 1, 1, r, g, b, alpha, light);
        vertex(v, matrix, size, -size, 1, 0, r, g, b, alpha, light);
        stack.popPose();
    }

    private static void vertex(VertexConsumer v, Matrix4f matrix, float x, float z, float u, float textureV,
                               float r, float g, float b, float a, int light) {
        v.vertex(matrix, x, 0, z).color(r, g, b, a).uv(u, textureV).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(0, 1, 0).endVertex();
    }
}
