package dev.twilightwonderland.client.firstperson;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtils;

/** World-pass contact helpers for the two 0.76-scale rigs. No persistent changes to shared GeoBones. */
public final class BondSceneRig {
    public static final float SCALE = 0.76F;
    public static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    /** Evaluate the current animated pivot plus a local offset, before the renderer restores its look bones. */
    public static Vec3 point(GeoBone bone, float y, float z) {
        PoseStack stack = new PoseStack();
        stack.translate(0, 0.01F, 0); // GeoEntityRenderer's model origin
        transform(stack, bone);
        Vector3f p = stack.last().pose().transformPosition(bone.getPivotX() / 16,
                (bone.getPivotY() + y) / 16, (bone.getPivotZ() + z) / 16, new Vector3f());
        // Gecko faces -Z at rest; the scene basis faces +Z.
        return new Vec3(-p.x * SCALE, p.y * SCALE, -p.z * SCALE);
    }

    private static void transform(PoseStack stack, GeoBone bone) {
        if (bone.getParent() != null) transform(stack, bone.getParent());
        RenderUtils.prepMatrixForBone(stack, bone);
    }

    /** The wrist is the distal end of the skin arm; its local -Y runs back toward the elbow. */
    public static void wrist(PoseStack pose, MultiBufferSource buffers, int light, Vec3 wrist, float twist) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        pose.pushPose();
        try {
            pose.translate(wrist.x, wrist.y, wrist.z);
            pose.mulPose(new Quaternionf().rotationTo(0, -1, 0, 0.35F, -0.52F, 0.81F).rotateY(twist));
            pose.scale(0.43F, 0.96F, 0.43F);
            FirstPersonItemRenderer.wrist(pose, buffers, light, player, HumanoidArm.RIGHT);
        } finally {
            pose.popPose();
        }
    }

    public record Surface(PoseStack.Pose pose, VertexConsumer buffer, int light) {
        public void quad(int argb, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
            Vec3 normal = b.subtract(a).cross(c.subtract(a)).normalize();
            vertex(a, argb, normal);
            vertex(b, argb, normal);
            vertex(c, argb, normal);
            vertex(d, argb, normal);
        }

        private void vertex(Vec3 p, int argb, Vec3 normal) {
            buffer.vertex(pose.pose(), (float) p.x, (float) p.y, (float) p.z)
                    .color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                    .uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(pose.normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
        }
    }

    private BondSceneRig() {}
}
