package dev.twilightwonderland.mixin;

import dev.twilightwonderland.client.companion.RabbitHugCinematicClient;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.hatter.MadHatterTeaCinematicClient;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceCinematicClient;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import dev.twilightwonderland.client.item.DealerScene;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * World eye overrides for first-person cinematics, in scene priority order.
 */
@Mixin(Camera.class)
public abstract class GuillotineCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void twilightWonderland$guillotineCameraPos(
            BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse,
            float partialTick, CallbackInfo ci) {
        if (!detached) {
            if (GuillotineCinematicClient.isControllingCamera()) {
                this.setPosition(GuillotineCinematicClient.computeCameraWorldPos(partialTick));
            } else if (RabbitHugCinematicClient.isControllingCamera()) {
                this.setPosition(RabbitHugCinematicClient.computeCameraWorldPos(partialTick));
            } else if (PastRabbitStrangleCinematicClient.isControllingCamera()) {
                this.setPosition(PastRabbitStrangleCinematicClient.computeCameraWorldPos(partialTick));
            } else if (MadHatterTeaCinematicClient.isControllingCamera()) {
                this.setPosition(MadHatterTeaCinematicClient.computeCameraWorldPos(partialTick));
            } else if (PastRabbitEmbraceCinematicClient.isControllingCamera()) {
                this.setPosition(PastRabbitEmbraceCinematicClient.computeCameraWorldPos(partialTick));
            } else if (LichGrabCinematicClient.isControllingCamera()) {
                this.setPosition(LichGrabCinematicClient.computeCameraWorldPos(partialTick));
            } else if (DealerScene.atTable()) {
                this.setPosition(DealerScene.eye(partialTick));
            }
        }
    }
}
