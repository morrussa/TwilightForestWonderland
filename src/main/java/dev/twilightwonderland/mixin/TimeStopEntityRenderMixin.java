package dev.twilightwonderland.mixin;

import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Pins partialTick to 0.0F when rendering frozen entities inside a spherical Time Stop domain
 * so GeckoLib & vanilla interpolation stay dead still between frames.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class TimeStopEntityRenderMixin {

    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float twilightWonderland$freezePartialTick(float partialTick, Entity entity) {
        return ClientTimeStopState.isEntityFrozen(entity) ? 0.0F : partialTick;
    }
}
