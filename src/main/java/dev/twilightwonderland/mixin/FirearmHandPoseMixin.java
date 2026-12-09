package dev.twilightwonderland.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.client.item.FirearmPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class FirearmHandPoseMixin {
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void twilightWonderland$poseFirearm(AbstractClientPlayer player, float partialTick, float pitch,
                                                InteractionHand hand, float swing, ItemStack stack, float equip,
                                                PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        FirearmPose.apply(pose, player, hand, stack, partialTick);
    }
}
