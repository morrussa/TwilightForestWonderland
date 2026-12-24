package dev.twilightwonderland.client.hatter;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.client.firstperson.BondSceneRig;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The keepsake is empty. Only the tea surface belongs to the performance. */
final class MadHatterTeaCup {
    private static final float SCALE = .25F;
    private static final double INSIDE = 4.01 * SCALE / 16;
    private static final ItemStack CUP = new ItemStack(WonderlandItems.HATTER_TEACUP.get());

    static void render(PoseStack pose, MultiBufferSource buffers, int light, Vec3 base, MadHatterTeaTimeline.Pose motion) {
        pose.pushPose();
        try {
            pose.translate(base.x, base.y, base.z);
            pose.mulPose(Axis.XP.rotationDegrees(motion.tilt()));
            pose.mulPose(Axis.YP.rotationDegrees(motion.turn()));
            pose.pushPose();
            pose.translate(0, MadHatterTeaTimeline.HEIGHT * .5, 0);
            pose.scale(SCALE, SCALE, SCALE);
            var mc = Minecraft.getInstance();
            mc.getItemRenderer().renderStatic(CUP, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                    pose, buffers, mc.level, 0);
            pose.popPose();

            // The cup has finished its half-turn by the time it tilts. Keep the meniscus level in world space.
            var surface = new BondSceneRig.Surface(pose.last(),
                    buffers.getBuffer(RenderType.entityCutoutNoCull(BondSceneRig.WHITE)), light);
            double rise = -INSIDE * Math.tan(Math.toRadians(motion.tilt()));
            double near = motion.teaLevel() + rise, far = motion.teaLevel() - rise;
            surface.quad(motion.chill() > .4F ? 0xff611e31 : 0xffab4c22,
                    new Vec3(-INSIDE, near, INSIDE), new Vec3(INSIDE, near, INSIDE),
                    new Vec3(INSIDE, far, -INSIDE), new Vec3(-INSIDE, far, -INSIDE));
        } finally {
            pose.popPose();
        }
    }

    private MadHatterTeaCup() {}
}
