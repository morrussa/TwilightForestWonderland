package dev.twilightwonderland.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.client.item.RevolverReloadPresentation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class FirearmHandPoseMixin {
    @Shadow private ItemStack mainHandItem;
    @Shadow private ItemStack offHandItem;

    // Forge dispatches one hand at a time. Decide ownership from both displayed stacks before either event.
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"))
    private void twilightWonderland$sampleHands(float partialTick, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                                LocalPlayer player, int light, CallbackInfo ci) {
        RevolverReloadPresentation.INSTANCE.begin(player, mainHandItem, offHandItem, partialTick);
    }

    @Inject(method = "renderHandsWithItems", at = @At("RETURN"))
    private void twilightWonderland$clearHands(float partialTick, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                               LocalPlayer player, int light, CallbackInfo ci) {
        RevolverReloadPresentation.INSTANCE.end();
    }
}
