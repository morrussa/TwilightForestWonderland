package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.lake.PastWatchItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;

import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.part;
import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.wrist;

public final class PocketWatchHandRenderer {
    public static boolean renderProp(RenderHandEvent event, LocalPlayer player, ItemStack prop,
                                     float lift, float lid, float needle, float project, float glow,
                                     float pitchKick, float rollKick) {
        var pose = new PocketWatchMotion.Pose(lift, lid, needle, pitchKick, rollKick, project, glow,
                PocketWatchMotion.Signal.READY);
        return render(event, player, prop, pose, PocketWatchLocomotion.Pose.REST);
    }

    static boolean render(RenderHandEvent event, LocalPlayer player, PocketWatchMotion.Pose watch,
                          PocketWatchLocomotion.Pose sway) {
        return render(event, player, event.getItemStack(), watch, sway);
    }

    private static boolean render(RenderHandEvent event, LocalPlayer player, ItemStack stack,
                                  PocketWatchMotion.Pose watch, PocketWatchLocomotion.Pose sway) {
        Minecraft mc = Minecraft.getInstance();
        boolean past = stack.getItem() instanceof PastWatchItem;
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)
                || !(past ? PocketWatchModels.pastAvailable(mc.getModelManager())
                : PocketWatchModels.available(mc.getModelManager(), watch.signal()))) return false;

        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float lift = watch.lift();
        float project = watch.project();
        float swing = Mth.sin(Mth.sqrt(event.getSwingProgress()) * Mth.PI);
        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        float fit = Mth.clamp(aspect * 9.0F / 16.0F, 0.55F, 1.0F);

        // The lid opens to the left for either arm; angle the left hand slightly inward so it stays readable without shrinking far back.
        float gripX = arm == HumanoidArm.RIGHT ? 0.47F : 0.39F;
        float openYaw = arm == HumanoidArm.RIGHT ? -10.0F : -15.0F;
        float depth = Mth.lerp(lift, -0.82F, arm == HumanoidArm.RIGHT ? -0.77F : -0.84F)
                - project * 0.055F + sway.z();
        PoseStack pose = event.getPoseStack();

        pose.pushPose();
        try {
            float posX = side * (Mth.lerp(lift, 0.51F, gripX) + project * 0.032F - swing * 0.09F) * fit + sway.x() * fit;
            float posY = Mth.lerp(lift, -0.34F, -0.17F) - project * 0.032F
                    - event.getEquipProgress() * 0.52F + swing * 0.06F + sway.y();
            pose.translate(posX, posY, depth);

            float yaw = side * (Mth.lerp(lift, -28.0F, openYaw) - project * 6.5F + swing * 14.0F)
                    + watch.rollKick() * 0.35F + sway.yaw();
            float pitch = Mth.lerp(lift, 19.0F, 7.0F) - project * 9.5F
                    + watch.pitchKick() - swing * 22.0F + sway.pitch();
            float roll = side * (Mth.lerp(lift, 12.0F, 4.0F) - swing * 16.0F)
                    + watch.rollKick() + sway.roll();
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));

            pose.pushPose();
            // Scale the wrist consistently with fit so narrow viewports never clip the forearm into the shrunken watch.
            pose.translate(side * 0.038F * fit, -0.14F * fit, -0.015F * fit);
            pose.mulPose(Axis.ZP.rotationDegrees(-side * Mth.lerp(lift, 22.0F, 17.0F)));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(lift, -20.0F, -14.0F)));
            pose.scale(fit, fit, fit);
            wrist(pose, event, player, arm);
            pose.popPose();

            float scale = Mth.lerp(lift, 0.38F, 0.40F) * fit;
            pose.scale(scale, scale, scale);
            if (past) {
                renderPast(pose, event, stack, watch, sway);
                return true;
            }
            part(pose, event, stack, PocketWatchModels.BODY);
            part(pose, event, stack, PocketWatchModels.jewel(watch.signal()),
                    jewelLight(event.getPackedLight(), watch.glow()));

            pose.pushPose();
            // Needle pivots at model center (8, 8); ItemRenderer centers baked parts at (8, 8, 8).
            pose.mulPose(Axis.ZN.rotationDegrees(watch.needle()));
            part(pose, event, stack, PocketWatchModels.NEEDLE);
            pose.popPose();

            pose.pushPose();
            // Keep the vertical hinge fixed as the lid swings toward the viewer and to the left.
            float flutterWeight = Mth.clamp((watch.lid() - 6.0F) / 30.0F, 0.0F, 1.0F);
            float lidAngle = Mth.clamp(watch.lid() + sway.lidFlutter() * flutterWeight, 0.0F, 162.0F);
            pose.translate(-5.75F / 16, 0.0F, 2.5F / 16);
            pose.mulPose(Axis.YN.rotationDegrees(lidAngle));
            pose.translate(5.75F / 16, 0.0F, -2.5F / 16);
            part(pose, event, stack, PocketWatchModels.LID);
            pose.popPose();
        } finally {
            pose.popPose();
        }
        return true;
    }

    private static void renderPast(PoseStack pose, RenderHandEvent event, ItemStack stack,
                                   PocketWatchMotion.Pose watch, PocketWatchLocomotion.Pose sway) {
        part(pose, event, stack, PocketWatchModels.PAST_BODY);
        int light = jewelLight(event.getPackedLight(), watch.glow());
        pose.pushPose();
        // Both strands hang from the key, not the centre of the dial.
        pose.translate(0, 6.48F / 16, 0.72F / 16);
        float angle = watch.rollKick() - sway.roll() + 0.55F * sway.lidFlutter();
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.clamp(angle, -2.7F, 2.7F)));
        pose.translate(0, -6.48F / 16, -0.72F / 16);
        part(pose, event, stack, PocketWatchModels.PAST_CHAIN, light);
        pose.popPose();
        pose.mulPose(Axis.ZN.rotationDegrees(watch.needle()));
        part(pose, event, stack, PocketWatchModels.PAST_NEEDLE, light);
    }

    private static int jewelLight(int worldLight, float glow) {
        if (glow <= 0.01F) return worldLight;
        float t = Mth.clamp(glow, 0.0F, 1.0F);
        int block = Math.round(Mth.lerp(t, LightTexture.block(worldLight), 15.0F));
        int sky = Math.round(Mth.lerp(t, LightTexture.sky(worldLight), 15.0F));
        return LightTexture.pack(block, sky);
    }

    private PocketWatchHandRenderer() {}
}
