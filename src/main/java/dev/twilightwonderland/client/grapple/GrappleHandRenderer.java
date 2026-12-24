package dev.twilightwonderland.client.grapple;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.grapple.GrappleManager;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;

import java.util.Set;

import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.part;
import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.wrist;

/**
 * Custom animated first-person gauntlet renderer for Mad Hatter's Seat-Pin Grappling Hook (留座针).
 * Renders the sleek dual-strap vambrace chassis, spinning gilded clockwork winch, spinning ivory
 * seat-spool + VI card, and retracting/recoiling 4-petal hatpin blossom claw on the player's forearm!
 */
public final class GrappleHandRenderer implements FirstPersonLayer {
    public static final GrappleHandRenderer INSTANCE = new GrappleHandRenderer();
    private static final Set<FirstPersonChannel> HANDS = Set.of(FirstPersonChannel.HANDS);

    private boolean holdingHook;

    @Override
    public void prepare(FirstPersonFrame frame) {
        if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
            holdingHook = false;
            return;
        }
        holdingHook = HatterGrappleHookItem.heldHand(frame.player()) != null;
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return frame.firstPerson() && holdingHook ? HANDS : Set.of();
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (!frame.firstPerson() || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return false;
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof HatterGrappleHookItem)) return false;

        Minecraft mc = frame.minecraft();
        LocalPlayer player = frame.player();
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)
                || !GrappleModels.available(mc.getModelManager())) {
            return false;
        }

        float pt = event.getPartialTick();
        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;

        GrappleClientState.Entry state = GrappleClientState.localEntry();
        boolean clawDeployed = state != null && state.phase != GrappleManager.Phase.IDLE;
        float tension = state != null ? state.tension : 0.0F;
        float modeTilt = GrappleClientState.modeTilt(pt);
        float recoil = GrappleClientState.clawRecoil(pt);
        float winchDeg = GrappleClientState.winchAngle(pt);
        float spoolDeg = GrappleClientState.spoolAngle(pt);

        float swing = Mth.sin(Mth.sqrt(event.getSwingProgress()) * Mth.PI);
        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        float fit = Mth.clamp(aspect * 9.0F / 16.0F, 0.58F, 1.0F);

        // Subtle tension vibration while swinging or reeling back
        float vibX = clawDeployed ? Mth.sin((player.tickCount + pt) * 2.4F) * 0.005F * tension : 0.0F;
        float vibY = clawDeployed ? Mth.cos((player.tickCount + pt) * 2.9F) * 0.004F * tension : 0.0F;

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            float posX = side * (0.48F - modeTilt * 0.04F - swing * 0.07F) * fit + vibX;
            float posY = -0.32F - event.getEquipProgress() * 0.50F + (clawDeployed ? 0.04F : 0.0F)
                    + modeTilt * 0.025F + swing * 0.05F + vibY;
            float posZ = -0.78F + recoil * 0.055F - (clawDeployed ? 0.03F : 0.0F);
            pose.translate(posX, posY, posZ);

            // In Seat-Anchor mode, rotate gently inward so the ivory seat-spool & VI card catch the light!
            float yaw = side * (-14.0F + modeTilt * 11.0F + swing * 12.0F);
            float pitch = 8.0F + (clawDeployed ? -5.0F : 0.0F) + recoil * 6.0F - swing * 18.0F;
            float roll = side * (-6.0F + modeTilt * 14.0F - swing * 10.0F);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));

            // Render player's skin forearm tucked neatly through the dual leather vambrace straps
            pose.pushPose();
            pose.translate(side * 0.02F * fit, -0.15F * fit, 0.14F * fit);
            pose.mulPose(Axis.XP.rotationDegrees(-74.0F));
            pose.mulPose(Axis.ZP.rotationDegrees(-side * 8.0F));
            pose.scale(0.86F * fit, 0.86F * fit, 0.86F * fit);
            wrist(pose, event, player, arm);
            pose.popPose();

            float scale = 0.72F * fit;
            pose.scale(scale, scale, scale);

            // 1. Chassis + slim dual-strap leather vambrace
            part(pose, event, stack, GrappleModels.CHASSIS);

            // 2. Top gilded clockwork winch wheel — pivot [8.0, 9.94, 11.45] relative to model center [8, 8, 8]
            pose.pushPose();
            pose.translate(0.0F, 1.94F / 16.0F, 3.45F / 16.0F);
            pose.mulPose(Axis.YP.rotationDegrees(winchDeg));
            part(pose, event, stack, GrappleModels.REEL);
            pose.popPose();

            // 3. Left-flank ivory seat-spool + wine-crimson thread + VI tag — pivot [5.98, 9.52, 9.68]
            pose.pushPose();
            pose.translate(-2.02F / 16.0F, 1.52F / 16.0F, 1.68F / 16.0F);
            pose.mulPose(Axis.XP.rotationDegrees(spoolDeg));
            part(pose, event, stack, GrappleModels.SPOOL);
            pose.popPose();

            // 4. Blooming 4-petal silver-crimson hatpin claw — hidden while anchored out in the world!
            if (!clawDeployed) {
                pose.pushPose();
                pose.translate(0.0F, 1.53F / 16.0F, (-2.80F + recoil * 1.15F) / 16.0F);
                // Slight flourish twist when toggling mode
                pose.mulPose(Axis.ZP.rotationDegrees(modeTilt * 45.0F));
                part(pose, event, stack, GrappleModels.CLAW);
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }
        return true;
    }

    @Override
    public void reset() {
        holdingHook = false;
    }

    private GrappleHandRenderer() {}
}
