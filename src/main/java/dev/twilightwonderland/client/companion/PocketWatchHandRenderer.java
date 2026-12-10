package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.client.event.RenderHandEvent;

import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.part;
import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.wrist;

final class PocketWatchHandRenderer {
    static boolean render(RenderHandEvent event, LocalPlayer player, PocketWatchMotion.Pose watch) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)
                || !PocketWatchModels.available(mc.getModelManager(), watch.signal())) return false;

        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float lift = watch.lift();
        float swing = Mth.sin(Mth.sqrt(event.getSwingProgress()) * Mth.PI);
        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        float fit = Mth.clamp(aspect * 9.0F / 16.0F, 0.55F, 1.0F);
        // The lid opens to the left for either arm, so a left-hand grip needs more room from the edge.
        float gripX = arm == HumanoidArm.RIGHT ? 0.47F : 0.36F;
        float depth = -0.80F - (arm == HumanoidArm.LEFT ? 0.10F * lift : 0.0F);
        PoseStack pose = event.getPoseStack();
        var stack = event.getItemStack();

        pose.pushPose();
        try {
            pose.translate(side * (Mth.lerp(lift, 0.51F, gripX) - swing * 0.09F) * fit,
                    Mth.lerp(lift, -0.34F, -0.17F) - event.getEquipProgress() * 0.52F + swing * 0.06F, depth);
            pose.mulPose(Axis.YP.rotationDegrees(side * Mth.lerp(lift, -28.0F, -10.0F)));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(lift, 19.0F, 7.0F) + watch.rock()));
            pose.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(lift, 12.0F, 4.0F)));

            pose.pushPose();
            pose.translate(side * 0.038F * fit, -0.14F * fit, -0.015F);
            pose.mulPose(Axis.ZP.rotationDegrees(-side * 22.0F));
            pose.mulPose(Axis.XP.rotationDegrees(-20.0F));
            wrist(pose, event, player, arm);
            pose.popPose();

            float scale = Mth.lerp(lift, 0.38F, 0.39F) * fit;
            pose.scale(scale, scale, scale);
            part(pose, event, stack, PocketWatchModels.BODY);
            part(pose, event, stack, PocketWatchModels.jewel(watch.signal()));

            pose.pushPose();
            // Blockbench pivot (8, 8, 10); ItemRenderer centers the baked part at (8, 8, 8).
            pose.translate(0.0F, 0.0F, 2.0F / 16);
            pose.mulPose(Axis.ZN.rotationDegrees(watch.needle()));
            pose.translate(0.0F, 0.0F, -2.0F / 16);
            part(pose, event, stack, PocketWatchModels.NEEDLE);
            pose.popPose();

            pose.pushPose();
            // Keep the vertical hinge fixed as the lid swings toward the viewer and to the left.
            pose.translate(-5.75F / 16, 0.0F, 2.5F / 16);
            pose.mulPose(Axis.YN.rotationDegrees(watch.lid()));
            pose.translate(5.75F / 16, 0.0F, -2.5F / 16);
            part(pose, event, stack, PocketWatchModels.LID);
            pose.popPose();
        } finally {
            pose.popPose();
        }
        return true;
    }

    private PocketWatchHandRenderer() {}
}
