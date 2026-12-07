package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.item.SedativeItem;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Owns both hands only during our medicine use; idle items use the normal Forge renderer. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MedicineHandRenderer {
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void render(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled() || player == null
                || !player.isAlive() || player.isSpectator() || !player.isUsingItem()
                || !(player.getUseItem().getItem() instanceof SedativeItem medicine)) return;
        event.setCanceled(true);
        if (event.getHand() != player.getUsedItemHand()) return;
        HumanoidArm arm = player.getUsedItemHand() == InteractionHand.MAIN_HAND
                ? player.getMainArm() : player.getMainArm().getOpposite();
        float elapsed = player.getUseItem().getUseDuration() - player.getUseItemRemainingTicks() + event.getPartialTick();
        float progress = Mth.clamp(elapsed / player.getUseItem().getUseDuration(), 0, 1);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            if (medicine.isInjection()) injection(event, player, arm, progress, elapsed);
            else tablets(event, player, arm, progress);
        } finally {
            pose.popPose();
        }
    }

    private static void injection(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, float t, float elapsed) {
        var phase = MedicinePoses.injection(t);
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float visible = phase.raise() * (1 - phase.withdraw());
        float jab = phase.jab() * (1 - phase.withdraw());
        float tremor = t > .36F && t < .80F ? Mth.sin(elapsed * 2.8F) * .004F : 0;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-side * .38F, -.82F + visible * .40F, -.76F);
        pose.mulPose(Axis.ZP.rotationDegrees(-side * 65));
        wrist(pose, event, player, arm.getOpposite());
        pose.popPose();

        pose.translate(side * (.48F - phase.raise() * .36F - jab * .20F + phase.withdraw() * .24F),
                -.70F + visible * .40F - jab * .05F + tremor, -.72F);
        pose.mulPose(Axis.ZP.rotationDegrees(side * (12 + phase.raise() * 86 - phase.withdraw() * 45)));
        pose.mulPose(Axis.XP.rotationDegrees(-10));
        pose.mulPose(Axis.YP.rotationDegrees(-side * 10));
        pose.scale(.82F, .82F, .82F);
        // Render opaque plunger and inner red liquid BEFORE the outer clear glass barrel so depth testing never hides the fluid.
        pose.pushPose();
        pose.translate(0, phase.push() * .2375F, 0);
        part(pose, event, player.getUseItem(), MedicineModels.PLUNGER);
        pose.popPose();
        pose.pushPose();
        pose.translate(0, .125, 0);
        pose.scale(1, Math.max(.035F, 1 - phase.push()), 1);
        pose.translate(0, -.125, 0);
        part(pose, event, player.getUseItem(), MedicineModels.FLUID);
        pose.popPose();
        part(pose, event, player.getUseItem(), MedicineModels.BODY);
        pose.translate(0, -.24F + phase.push() * .03F, .09F);
        wrist(pose, event, player, arm);
    }

    private static void tablets(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, float t) {
        var phase = MedicinePoses.tablets(t);
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float visible = phase.raise() * (1 - phase.lower());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(side * (.42F - visible * .12F), -.75F + visible * .43F, -.78F);
        pose.mulPose(Axis.ZP.rotationDegrees(side * (phase.pour() * 110 - phase.swallow() * 100)));
        pose.scale(.65F, .65F, .65F);
        part(pose, event, player.getUseItem(), MedicineModels.BOTTLE);
        if (t < .34F) {
            pose.pushPose();
            pose.translate(0, phase.open() * .16F, 0);
            pose.mulPose(Axis.YP.rotationDegrees(phase.open() * 130));
            part(pose, event, player.getUseItem(), MedicineModels.CAP);
            pose.popPose();
        }
        pose.translate(0, -.12F, .13F);
        pose.mulPose(Axis.ZP.rotationDegrees(-side * 55));
        wrist(pose, event, player, arm);
        pose.popPose();

        pose.translate(-side * (.36F - phase.swallow() * .28F),
                -.85F + visible * .42F + phase.swallow() * .48F * (1 - phase.lower()),
                -.70F + phase.swallow() * .40F);
        pose.mulPose(Axis.ZP.rotationDegrees(-side * (65 - phase.swallow() * 30)));
        wrist(pose, event, player, arm.getOpposite());
        if (t >= .34F) {
            pose.pushPose();
            pose.translate(-side * .13F, -.22F, -.04F);
            pose.scale(.65F, .65F, .65F);
            part(pose, event, player.getUseItem(), MedicineModels.CAP);
            pose.popPose();
        }
        if (t >= .43F && t < .69F) {
            pose.translate(0, .03F, -.10F);
            part(pose, event, player.getUseItem(), MedicineModels.TABLET);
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
