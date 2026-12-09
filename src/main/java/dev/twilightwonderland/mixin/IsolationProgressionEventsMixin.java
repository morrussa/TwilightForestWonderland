package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationNetwork;
import dev.twilightwonderland.isolation.IsolationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.network.NetworkDirection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.events.ProgressionEvents;
import twilightforest.network.AreaProtectionPacket;
import twilightforest.network.TFPacketHandler;

import java.util.List;

/** TF's dimension-keyed NEAR distributor cannot distinguish Wonderland forks. */
@Mixin(value = ProgressionEvents.class, remap = false)
public abstract class IsolationProgressionEventsMixin {
    @Inject(method = "sendAreaProtectionPacket", at = @At("HEAD"), cancellable = true)
    private static void isolation$localProtection(Level level, BlockPos pos, List<BoundingBox> boxes, CallbackInfo ci) {
        if (!(level instanceof ServerLevel scene) || !IsolationService.managedDimension(scene)) return;
        var packet = TFPacketHandler.CHANNEL.toVanillaPacket(new AreaProtectionPacket(boxes, pos), NetworkDirection.PLAY_TO_CLIENT);
        IsolationNetwork.broadcastNearby(scene, null, pos.getX(), pos.getY(), pos.getZ(), 64, packet);
        ci.cancel();
    }
}
