package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;

/** Owns both hands only during our medicine use; idle items use the normal Forge renderer. */
public final class MedicineHandRenderer {
    // Matches generate_medicine_assets.py: 4.0px stroke (0.25 blocks), fluid top at y=10.2px (+0.1375).
    private static final float SYRINGE_STROKE = 0.250F;
    private static final float SYRINGE_FLUID_TOP = 0.1375F;
    private static final float BOTTLE_SCALE = 0.62F;
    private static final float CAP_CENTER_Y = 0.300F; // screw_cap spans 12.0..13.6px -> center 12.8px (+0.30)

    public static boolean available(LocalPlayer player, MedicineUse use) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)) return false;
        ResourceLocation[] parts = use.injection()
                ? new ResourceLocation[]{MedicineModels.BODY, MedicineModels.PLUNGER, MedicineModels.FLUID}
                : new ResourceLocation[]{MedicineModels.BOTTLE, MedicineModels.CAP, MedicineModels.TABLET};
        for (ResourceLocation id : parts) {
            if (mc.getModelManager().getModel(id) == mc.getModelManager().getMissingModel()) return false;
        }
        return true;
    }

    /** Called only by the owning first-person layer; never subscribes or cancels events itself. */
    public static boolean render(RenderHandEvent event, LocalPlayer player, MedicineUse use) {
        if (!available(player, use)) return false;
        if (event.getHand() != use.hand()) return true;
        HumanoidArm arm = use.hand() == InteractionHand.MAIN_HAND
                ? player.getMainArm() : player.getMainArm().getOpposite();
        float elapsed = use.elapsed(event.getPartialTick());
        float progress = use.progress(event.getPartialTick());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            if (use.injection()) injection(event, player, arm, progress, elapsed);
            else tablets(event, player, arm, progress);
        } finally {
            pose.popPose();
        }
        return true;
    }

    private static void injection(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, float t, float elapsed) {
        var phase = MedicinePoses.injection(t);
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float pullOut = MedicinePoses.injectionPullOut(t);
        float ret = MedicinePoses.injectionReturn(t);
        float anticipation = MedicinePoses.injectionAnticipation(t);
        float flinch = MedicinePoses.injectionArmFlinch(t);

        float leftVis = phase.raise() * (1.0F - ret);
        float stage = phase.raise() * (1.0F - ret);
        float jabDepth = phase.jab() * (1.0F - pullOut);
        float pushTension = t > 0.36F && t < 0.80F ? Mth.sin(elapsed * 3.1F) * 0.0028F : 0.0F;
        float pushMicroRoll = t > 0.36F && t < 0.80F ? Mth.cos(elapsed * 2.4F) * 0.55F : 0.0F;

        PoseStack pose = event.getPoseStack();

        // 1) Receiving forearm (opposite arm): sweeps diagonally up from lower-left into clear foreground,
        // presenting the inner forearm skin directly under the needle path and reacting with a brief flinch on entry.
        pose.pushPose();
        float leftX = -side * Mth.lerp(leftVis, 0.46F, 0.03F) - side * flinch * 0.012F;
        float leftY = Mth.lerp(leftVis, -0.78F, -0.16F) - flinch * 0.018F;
        float leftZ = Mth.lerp(leftVis, -0.76F, -0.66F);
        pose.translate(leftX, leftY, leftZ);
        pose.mulPose(Axis.ZP.rotationDegrees(-side * (56.0F + flinch * 2.6F)));
        pose.mulPose(Axis.XP.rotationDegrees(16.0F));
        pose.mulPose(Axis.YP.rotationDegrees(side * 14.0F));
        wrist(pose, event, player, arm.getOpposite());
        pose.popPose();

        // 2) Syringe + active hand: smoothly starts from and returns to the idle right-hand silhouette,
        // aiming at ~24 deg downward into the inner forearm and driving strictly colinearly along the needle shaft.
        float syrX = side * Mth.lerp(stage, 0.54F, 0.21F);
        float syrY = Mth.lerp(stage, -0.44F, -0.06F) + pushTension;
        float syrZ = Mth.lerp(stage, -0.72F, -0.64F);
        float syrRotZ = side * Mth.lerp(stage, 10.0F, 114.0F) + pushMicroRoll;
        float syrRotX = Mth.lerp(stage, -16.0F, -10.0F);
        float syrRotY = side * Mth.lerp(stage, 12.0F, -12.0F);

        pose.pushPose();
        pose.translate(syrX, syrY, syrZ);
        pose.mulPose(Axis.ZP.rotationDegrees(syrRotZ));
        pose.mulPose(Axis.XP.rotationDegrees(syrRotX));
        pose.mulPose(Axis.YP.rotationDegrees(syrRotY));
        // Colinear needle-axis motion: anticipation pullback -> crisp penetration -> slight pressure -> clean extraction.
        float axialTravel = -anticipation * 0.024F + jabDepth * 0.125F + phase.push() * (1.0F - pullOut) * 0.012F;
        pose.translate(0.0F, axialTravel, 0.0F);
        pose.scale(0.86F, 0.86F, 0.86F);

        ItemStack stack = player.getUseItem();
        // Render opaque plunger and inner crimson liquid BEFORE clear glass barrel so depth never occludes fluid.
        pose.pushPose();
        pose.translate(0.0F, phase.push() * SYRINGE_STROKE, 0.0F);
        part(pose, event, stack, MedicineModels.PLUNGER);
        pose.popPose();

        if (phase.push() < 0.992F) {
            pose.pushPose();
            pose.translate(0.0F, SYRINGE_FLUID_TOP, 0.0F);
            pose.scale(1.0F, Math.max(0.005F, 1.0F - phase.push()), 1.0F);
            pose.translate(0.0F, -SYRINGE_FLUID_TOP, 0.0F);
            part(pose, event, stack, MedicineModels.FLUID);
            pose.popPose();
        }

        part(pose, event, stack, MedicineModels.BODY);

        // Active hand tracking the plunger thumb pad cleanly from lower-right without covering the glass barrel.
        pose.pushPose();
        pose.translate(side * 0.04F, -0.39F + phase.push() * 0.165F, 0.09F);
        pose.mulPose(Axis.ZP.rotationDegrees(-side * Mth.lerp(stage, 10.0F, 48.0F)));
        pose.mulPose(Axis.XP.rotationDegrees(-14.0F));
        wrist(pose, event, player, arm);
        pose.popPose();

        pose.popPose();
    }

    private static void tablets(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, float t) {
        var phase = MedicinePoses.tablets(t);
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        ItemStack stack = player.getUseItem();
        PoseStack pose = event.getPoseStack();

        float capTwist = MedicinePoses.tabletCapTwist(t);
        float capLift = MedicinePoses.tabletCapLift(t);
        float pourHold = MedicinePoses.tabletPourHold(t);
        float pourShake = MedicinePoses.tabletPourShake(t);
        float recap = MedicinePoses.tabletRecap(t);
        float recapPress = MedicinePoses.tabletRecapPress(t);
        float lower = phase.lower();

        // Continuous weights for bottle poses: idle -> hold/unscrew -> pour -> aside -> recap -> idle.
        float raised = phase.raise() * (1.0F - lower);
        float aside = MedicinePoses.ease(t, 0.54F, 0.64F) * (1.0F - MedicinePoses.ease(t, 0.74F, 0.84F));

        // 1) Bottle world pose (smooth from idle, no teleport at start or end)
        float botX = side * Mth.lerp(raised, 0.52F, 0.18F);
        float botY = Mth.lerp(raised, -0.42F, -0.22F);
        float botZ = Mth.lerp(raised, -0.72F, -0.66F);
        float botRotZ = side * Mth.lerp(raised, 10.0F, 6.0F);
        float botRotY = -side * Mth.lerp(raised, 14.0F, 16.0F);
        float botRotX = Mth.lerp(raised, -12.0F, -8.0F);

        // Blend toward tilted pour pose directly over the cupped left palm
        botX = Mth.lerp(pourHold, botX, side * 0.07F) - side * pourShake * 0.022F;
        botY = Mth.lerp(pourHold, botY, -0.04F) - pourShake * 0.018F;
        botRotZ = Mth.lerp(pourHold, botRotZ, side * 118.0F) + side * pourShake * 7.0F;
        botRotY = Mth.lerp(pourHold, botRotY, -side * 10.0F);

        // Pull bottle politely aside while left hand brings pills to mouth
        botX = Mth.lerp(aside, botX, side * 0.34F);
        botY = Mth.lerp(aside, botY, -0.30F);
        botZ = Mth.lerp(aside, botZ, -0.70F);

        // Subtle tactile dip when cap clicks back onto the neck
        botY -= recapPress * 0.014F;

        pose.pushPose();
        pose.translate(botX, botY, botZ);
        pose.mulPose(Axis.ZP.rotationDegrees(botRotZ));
        pose.mulPose(Axis.XP.rotationDegrees(botRotX));
        pose.mulPose(Axis.YP.rotationDegrees(botRotY));
        pose.scale(BOTTLE_SCALE, BOTTLE_SCALE, BOTTLE_SCALE);
        part(pose, event, stack, MedicineModels.BOTTLE);

        // Cap renders directly in bottle space while still seated/unscrewing (t < 0.24) and after re-capping (t >= 0.85).
        boolean capOnBottle = t < 0.24F || t >= 0.85F;
        if (capOnBottle) {
            pose.pushPose();
            if (t < 0.24F) {
                pose.translate(0.0F, capTwist * 0.055F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(-side * capTwist * 195.0F));
            } else {
                pose.translate(0.0F, (1.0F - MedicinePoses.ease(t, 0.85F, 0.88F)) * 0.035F, 0.0F);
            }
            part(pose, event, stack, MedicineModels.CAP);
            pose.popPose();
        }

        // Right hand holding the lower body of the bottle so the "115" label stays clearly legible
        pose.pushPose();
        pose.translate(side * 0.06F, -0.26F, 0.14F);
        pose.mulPose(Axis.ZP.rotationDegrees(-side * 42.0F));
        pose.mulPose(Axis.XP.rotationDegrees(-12.0F));
        wrist(pose, event, player, arm);
        pose.popPose();
        pose.popPose();

        // 2) Left hand (opposite arm): continuous path through:
        //    off-screen -> grip & unscrew cap -> cupped palm beneath bottle mouth -> lift to mouth -> recap -> exit.
        float wGrip = MedicinePoses.ease(t, 0.02F, 0.15F);
        float wCatch = MedicinePoses.ease(t, 0.24F, 0.34F);
        float wSwallow = MedicinePoses.ease(t, 0.54F, 0.68F);
        float wRecap = recap;
        float wExit = MedicinePoses.ease(t, 0.87F, 1.0F);

        // Base waypoint progression (smooth chained lerps = zero discontinuities!)
        float lx = -side * 0.52F;
        float ly = -0.78F;
        float lz = -0.68F;
        float lrz = -side * 58.0F;
        float lrx = 10.0F;
        float lry = side * 8.0F;

        // Waypoint A: Reaching directly onto the screw cap to twist it counterclockwise off the neck
        lx = Mth.lerp(wGrip, lx, side * 0.15F);
        ly = Mth.lerp(wGrip, ly, 0.025F + capTwist * 0.035F);
        lz = Mth.lerp(wGrip, lz, -0.655F);
        lrz = Mth.lerp(wGrip, lrz, -side * (38.0F + capTwist * 20.0F));
        lrx = Mth.lerp(wGrip, lrx, 14.0F);
        lry = Mth.lerp(wGrip, lry, side * (16.0F - capTwist * 24.0F));

        // Waypoint B: Pull cap off and cup open left palm directly below bottle mouth
        lx = Mth.lerp(wCatch, lx, -side * 0.10F);
        ly = Mth.lerp(wCatch, ly, -0.24F);
        lz = Mth.lerp(wCatch, lz, -0.65F);
        lrz = Mth.lerp(wCatch, lrz, -side * 46.0F);
        lrx = Mth.lerp(wCatch, lrx, 24.0F);
        lry = Mth.lerp(wCatch, lry, side * 12.0F);

        // Waypoint C: Smooth lift toward mouth (stays at z=-0.54 so it never clips or obscures screen!)
        float tossFlick = MedicinePoses.bump(t, 0.63F, 0.69F, 0.76F);
        lx = Mth.lerp(wSwallow, lx, -side * 0.05F);
        ly = Mth.lerp(wSwallow, ly, -0.10F + tossFlick * 0.045F);
        lz = Mth.lerp(wSwallow, lz, -0.54F);
        lrz = Mth.lerp(wSwallow, lrz, -side * (24.0F - tossFlick * 10.0F));
        lrx = Mth.lerp(wSwallow, lrx, 34.0F + tossFlick * 14.0F);
        lry = Mth.lerp(wSwallow, lry, side * 6.0F);

        // Waypoint D: Swing smoothly across to seat cap squarely back onto the bottle neck
        lx = Mth.lerp(wRecap, lx, side * 0.16F);
        ly = Mth.lerp(wRecap, ly, 0.025F - recapPress * 0.028F);
        lz = Mth.lerp(wRecap, lz, -0.655F);
        lrz = Mth.lerp(wRecap, lrz, -side * 40.0F);
        lrx = Mth.lerp(wRecap, lrx, 14.0F);
        lry = Mth.lerp(wRecap, lry, side * 12.0F);

        // Waypoint E: Exit smoothly down-left off screen
        lx = Mth.lerp(wExit, lx, -side * 0.52F);
        ly = Mth.lerp(wExit, ly, -0.78F);
        lz = Mth.lerp(wExit, lz, -0.68F);
        lrz = Mth.lerp(wExit, lrz, -side * 58.0F);
        lrx = Mth.lerp(wExit, lrx, 10.0F);

        pose.pushPose();
        pose.translate(lx, ly, lz);
        pose.mulPose(Axis.ZP.rotationDegrees(lrz));
        pose.mulPose(Axis.XP.rotationDegrees(lrx));
        pose.mulPose(Axis.YP.rotationDegrees(lry));
        wrist(pose, event, player, arm.getOpposite());

        // Cap tucked discreetly at the outer-lower side of the left wrist so the palm spotlight belongs to the tablets.
        if (!capOnBottle) {
            float carried = capLift * (1.0F - MedicinePoses.ease(t, 0.78F, 0.85F));
            pose.pushPose();
            pose.translate(Mth.lerp(carried, side * 0.015F, -side * 0.115F),
                    Mth.lerp(carried, -0.02F, -0.175F),
                    Mth.lerp(carried, -0.02F, 0.035F));
            pose.mulPose(Axis.ZP.rotationDegrees(side * carried * 52.0F));
            pose.mulPose(Axis.XP.rotationDegrees(carried * 22.0F));
            float capScale = Mth.lerp(carried, 0.58F, 0.44F);
            pose.scale(capScale, capScale, capScale);
            // Center the cap around its own mesh midpoint (12.8px -> +0.30) so it never floats offset!
            pose.translate(0.0F, -CAP_CENTER_Y, 0.0F);
            part(pose, event, stack, MedicineModels.CAP);
            pose.popPose();
        }
        pose.popPose();

        // 3) Two crisp scored white tablets: visibly tumble out of the tilted bottle mouth along a gravity arc,
        //    seat solidly onto the cupped left hand, ride up with the palm, and toss cleanly into the mouth!
        float mouthX = botX - side * 0.135F;
        float mouthY = botY - 0.075F;
        float mouthZ = botZ;
        float toss = MedicinePoses.tabletToss(t);

        if (toss < 0.99F) {
            for (int i = 0; i < 2; i++) {
                float drop = MedicinePoses.tabletDrop(t, i);
                if (drop <= 0.0F) continue;

                // Palm resting spot seated directly on the left hand surface (no hover gap during lift)
                float palmX = lx - side * 0.028F + (i == 0 ? side * 0.020F : -side * 0.022F);
                float palmY = ly + (i == 0 ? 0.024F : 0.015F);
                float palmZ = lz + (i == 0 ? -0.012F : 0.008F);

                float px, py, pz;
                float rx, ry, rz;
                float tabScale = 0.54F;

                if (drop < 1.0F) {
                    // Gravity-accelerated tumble from bottle mouth onto cupped palm
                    px = Mth.lerp(drop, mouthX, palmX);
                    py = Mth.lerp(drop * drop, mouthY, palmY) + Mth.sin(drop * Mth.PI) * 0.018F;
                    pz = Mth.lerp(drop, mouthZ, palmZ);
                    rx = drop * (i == 0 ? 185.0F : 230.0F);
                    ry = (i == 0 ? 18.0F : -32.0F) + drop * 95.0F;
                    rz = drop * (i == 0 ? 110.0F : -140.0F);
                } else {
                    // Resting solidly on palm, then arcing smoothly into mouth during toss
                    float tossArc = toss * (1.0F - toss);
                    px = Mth.lerp(toss, palmX, (i == 0 ? side * 0.015F : -side * 0.015F));
                    py = Mth.lerp(toss, palmY, 0.025F) + tossArc * 0.115F;
                    pz = Mth.lerp(toss, palmZ, -0.32F);
                    rx = 16.0F + toss * (i == 0 ? 210.0F : -180.0F);
                    ry = (i == 0 ? 22.0F : -36.0F) + toss * 90.0F;
                    rz = (i == 0 ? 8.0F : -14.0F) + toss * 130.0F;
                    tabScale *= (1.0F - toss * 0.35F);
                }

                pose.pushPose();
                pose.translate(px, py, pz);
                pose.mulPose(Axis.XP.rotationDegrees(rx));
                pose.mulPose(Axis.YP.rotationDegrees(ry));
                pose.mulPose(Axis.ZP.rotationDegrees(rz));
                pose.scale(tabScale, tabScale, tabScale);
                part(pose, event, stack, MedicineModels.TABLET);
                pose.popPose();
            }
        }
    }

    private static void wrist(PoseStack pose, RenderHandEvent event, LocalPlayer player, HumanoidArm arm) {
        if (player.isInvisible()) return;
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if (!(renderer instanceof PlayerRenderer skin)) return;
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        boolean slim = player.getModelName().equals("slim");
        pose.pushPose();
        // Anchor the existing skin's wrist, including sleeves and slim/classic arm widths.
        pose.translate(side * (slim ? 5.5F : 6) / 16, -(slim ? 12.5F : 12) / 16, 0);
        if (arm == HumanoidArm.RIGHT) skin.renderRightHand(pose, event.getMultiBufferSource(), event.getPackedLight(), player);
        else skin.renderLeftHand(pose, event.getMultiBufferSource(), event.getPackedLight(), player);
        pose.popPose();
    }

    private static void part(PoseStack pose, RenderHandEvent event, ItemStack stack, ResourceLocation id) {
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource buffers = event.getMultiBufferSource();
        mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, pose, buffers,
                event.getPackedLight(), OverlayTexture.NO_OVERLAY, mc.getModelManager().getModel(id));
    }

    private MedicineHandRenderer() {}
}
