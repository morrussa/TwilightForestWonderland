package dev.twilightwonderland.client.firstperson;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;

public final class FirstPersonItemRenderer {
    public static void wrist(PoseStack pose, RenderHandEvent event, LocalPlayer player, HumanoidArm arm) {
        wrist(pose, event.getMultiBufferSource(), event.getPackedLight(), player, arm);
    }

    public static void wrist(PoseStack pose, MultiBufferSource buffers, int light, LocalPlayer player, HumanoidArm arm) {
        if (player.isInvisible()) return;
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if (!(renderer instanceof PlayerRenderer skin)) return;
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        boolean slim = player.getModelName().equals("slim");
        pose.pushPose();
        // Anchor the existing skin's wrist, including sleeves and slim/classic arm widths.
        pose.translate(side * (slim ? 5.5F : 6) / 16, -(slim ? 12.5F : 12) / 16, 0);
        if (arm == HumanoidArm.RIGHT) skin.renderRightHand(pose, buffers, light, player);
        else skin.renderLeftHand(pose, buffers, light, player);
        pose.popPose();
    }

    public static void part(PoseStack pose, RenderHandEvent event, ItemStack stack, ResourceLocation id) {
        part(pose, event, stack, id, event.getPackedLight());
    }

    public static void part(PoseStack pose, RenderHandEvent event, ItemStack stack, ResourceLocation id, int light) {
        Minecraft mc = Minecraft.getInstance();
        mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, pose, event.getMultiBufferSource(),
                light, OverlayTexture.NO_OVERLAY, mc.getModelManager().getModel(id));
    }

    private FirstPersonItemRenderer() {}
}
